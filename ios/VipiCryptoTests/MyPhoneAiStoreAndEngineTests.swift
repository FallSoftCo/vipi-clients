import CryptoKit
import Foundation
import SwiftUI
import UIKit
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
        handler: @escaping @Sendable (Int, String, String, @Sendable (String) async -> Void) async throws -> String = {
            _, _, _, onPartial in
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
            MyPhoneAiMessage(id: "4", role: .assistant, text: "turn-4", timestampMs: 4)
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
            .appleIntelligenceDisabled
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

    @MainActor
    func testSnowLeopardCompilesAgainstCorePackV3AndRendersNonEmptyPixels() {
        let catalog = MirrorV3CatalogCodec.corePackV3
        let iosCharacter = MyPhoneAiPlatformCharacter.ios
        XCTAssertEqual(iosCharacter.speciesId, "snow_leopard")
        let identity = iosCharacter.toMirrorIdentityDescriptor()
        let scene = MirrorLayerGraph.compileScene(
            identity: identity,
            catalog: catalog,
            appearance: .light,
            framing: .portrait
        )
        XCTAssertTrue(scene.valid, "Expected valid snow_leopard scene: \(scene.errorReason ?? "")")
        XCTAssertNil(scene.errorReason)
        XCTAssertTrue(scene.degradedSlots.isEmpty)
        XCTAssertTrue(scene.usedFallbackSlots.isEmpty)
        let partIds = Set(scene.layers.map(\.partId))
        for (slot, partId) in iosCharacter.parts {
            XCTAssertTrue(partIds.contains(partId), "Missing part \(partId) for slot \(slot)")
        }

        let renderer = ImageRenderer(
            content: MirrorCompiledSceneCanvasView(scene: scene)
                .frame(width: 96, height: 96)
        )
        renderer.scale = 2
        let cgImage = renderer.cgImage
        XCTAssertNotNil(cgImage)
        if let cgImage {
            XCTAssertEqual(cgImage.width, 192)
            XCTAssertEqual(cgImage.height, 192)
            var pixels = [UInt8](repeating: 0, count: cgImage.width * cgImage.height * 4)
            let colorSpace = CGColorSpaceCreateDeviceRGB()
            let drawn = pixels.withUnsafeMutableBytes { buf -> Bool in
                guard
                    let ctx = CGContext(
                        data: buf.baseAddress,
                        width: cgImage.width,
                        height: cgImage.height,
                        bitsPerComponent: 8,
                        bytesPerRow: cgImage.width * 4,
                        space: colorSpace,
                        bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
                    )
                else { return false }
                ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: cgImage.width, height: cgImage.height))
                return true
            }
            XCTAssertTrue(drawn)
            let nonTransparentPixels = stride(from: 3, to: pixels.count, by: 4).reduce(0) { acc, idx in
                acc + (pixels[idx] > 16 ? 1 : 0)
            }
            XCTAssertGreaterThan(
                nonTransparentPixels,
                1_000,
                "Expected snow_leopard portrait to paint real visible pixels, got \(nonTransparentPixels)"
            )
        }
    }

    @MainActor
    func testMyPhoneViewsHostImmersiveHorizonWallpaperAvatarAndComposer() async throws {
        let dir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: dir) }
        let suiteName = "co.fallsoft.vipi.myphone.ui.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let appState = AppState(defaults: defaults)
        let store = MyPhoneAiStore(
            baseDirectory: dir,
            keyProvider: InMemoryMyPhoneAiKeyProvider(),
            engine: MyPhoneAiEngine(backend: ScriptedMyPhoneAiBackend()),
            clockMs: { 1_735_489_464_000 }
        )
        XCTAssertTrue(
            store.sendMessage(
                rawText: "Hola, ¿qué tal?",
                knownLanguage: "en",
                defaultTargetLanguage: "es",
                immersionEnabled: true
            )
        )
        await store.waitForGenerationForTests()

        for (label, view, size) in [
            (
                "avatar",
                AnyView(MyPhoneAiAvatar(size: 46, surface: .chatList)),
                CGSize(width: 46, height: 46)
            ),
            (
                "inbox-row",
                AnyView(MyPhoneAiInboxRow(store: store, onOpen: {})),
                CGSize(width: 390, height: 78)
            ),
            (
                "conversation",
                AnyView(MyPhoneAiConversationView(store: store).environment(appState)),
                CGSize(width: 390, height: 844)
            )
        ] {
            let host = UIHostingController(rootView: view)
            host.view.frame = CGRect(origin: .zero, size: size)
            host.view.setNeedsLayout()
            host.view.layoutIfNeeded()
            let fitted = host.sizeThatFits(in: size)
            XCTAssertGreaterThan(fitted.width, 0, "\(label) width")
            XCTAssertGreaterThan(fitted.height, 0, "\(label) height")
        }

        // Verify source wiring has zero lifeless "iphone" SF symbol in MyPhoneAiAvatar
        // and reuses the exact friend-chat Horizon header, wallpaper backdrop, and immersion toggle.
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let viewsSource = try String(
            contentsOf: repoRoot.appendingPathComponent("ios/Vipi/App/MyPhoneAiViews.swift"),
            encoding: .utf8
        )
        XCTAssertFalse(viewsSource.contains(#"Image(systemName: "iphone")"#))
        XCTAssertTrue(viewsSource.contains("ParticipantChatHorizonHeaderView("))
        XCTAssertTrue(viewsSource.contains("ConversationWallpaperBackdropView("))
        XCTAssertTrue(viewsSource.contains("my-phone-immersion-mode"))
        XCTAssertTrue(viewsSource.contains("MyPhoneAiPlatformCharacter.ios"))
        XCTAssertTrue(viewsSource.contains("ConversationImmersionText("))
        XCTAssertTrue(viewsSource.contains("ConversationTranslationTask("))
        XCTAssertTrue(viewsSource.contains("GrammarZoomInlineView("))
        XCTAssertTrue(viewsSource.contains("LiveComposerLensInput("))
    }
}
