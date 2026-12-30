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
        let chromeSource = try String(
            contentsOf: repoRoot.appendingPathComponent("ios/Vipi/App/MyPhoneAiSheetsAndChrome.swift"),
            encoding: .utf8
        )
        let mediaViewsSource = try String(
            contentsOf: repoRoot.appendingPathComponent("ios/Vipi/App/MyPhoneAiMediaViews.swift"),
            encoding: .utf8
        )
        XCTAssertFalse(viewsSource.contains(#"Image(systemName: "iphone")"#))
        XCTAssertFalse(chromeSource.contains(#"Image(systemName: "iphone")"#))
        XCTAssertFalse(mediaViewsSource.contains(#"Image(systemName: "iphone")"#))
        XCTAssertTrue(viewsSource.contains("ParticipantChatHorizonHeaderView("))
        XCTAssertTrue(viewsSource.contains("ConversationWallpaperBackdropView("))
        XCTAssertTrue(viewsSource.contains("MyPhoneAiHorizonTrailingControls("))
        XCTAssertTrue(chromeSource.contains("my-phone-immersion-mode"))
        XCTAssertTrue(viewsSource.contains("MyPhoneAiPlatformCharacter.ios"))
        XCTAssertTrue(chromeSource.contains("MyPhoneAiPlatformCharacter.ios"))
        XCTAssertTrue(viewsSource.contains("ConversationImmersionText("))
        XCTAssertTrue(viewsSource.contains("ConversationTranslationTask("))
        XCTAssertTrue(viewsSource.contains("GrammarZoomInlineView("))
        XCTAssertTrue(viewsSource.contains("LiveComposerLensInput("))
        XCTAssertTrue(viewsSource.contains("MyPhoneAiComposerAttachMenu("))
        XCTAssertTrue(viewsSource.contains("MyPhoneAiComposerTrailingButton("))
        XCTAssertTrue(viewsSource.contains(".photosPicker("))
        XCTAssertTrue(mediaViewsSource.contains("ConversationPhotoButton("))
        XCTAssertTrue(mediaViewsSource.contains("InlineVoiceNote("))
        XCTAssertTrue(mediaViewsSource.contains("InlineVideoCirclePlayer("))
        XCTAssertTrue(mediaViewsSource.contains("InlineRegularVideoPlayer("))
        XCTAssertTrue(mediaViewsSource.contains("VoiceMessageRecorder()"))
    }

    @MainActor
    func testEncryptedMediaStoreRoundTripPermissionsTraversalAndWipes() throws {
        let dir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: dir) }
        let keyProvider = InMemoryMyPhoneAiKeyProvider()
        let store = MyPhoneAiStore(
            baseDirectory: dir,
            keyProvider: keyProvider,
            engine: MyPhoneAiEngine(backend: ScriptedMyPhoneAiBackend())
        )

        let secretBytes = Data("PRIVATE-LOCAL-MENU-BYTES-123456".utf8)
        try store.writeEncryptedMediaBlob(data: secretBytes, relativePath: "photo_secret.jpg")

        let blobURL = store.mediaDirectoryURL.appendingPathComponent("photo_secret.jpg")
        let diskBytes = try Data(contentsOf: blobURL)
        XCTAssertNotEqual(diskBytes, secretBytes)
        XCTAssertFalse(String(decoding: diskBytes, as: UTF8.self).contains("PRIVATE-LOCAL-MENU"))

        let attrs = try FileManager.default.attributesOfItem(atPath: blobURL.path)
        let posix = (attrs[.posixPermissions] as? NSNumber)?.intValue
        XCTAssertEqual(posix, 0o600)
        let resourceValues = try blobURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
        XCTAssertEqual(resourceValues.isExcludedFromBackup, true)

        let decrypted = try store.readEncryptedMediaBlob(relativePath: "photo_secret.jpg")
        XCTAssertEqual(decrypted, secretBytes)

        let wrongStore = MyPhoneAiStore(
            baseDirectory: dir,
            keyProvider: InMemoryMyPhoneAiKeyProvider(),
            engine: MyPhoneAiEngine(backend: ScriptedMyPhoneAiBackend())
        )
        XCTAssertThrowsError(try wrongStore.readEncryptedMediaBlob(relativePath: "photo_secret.jpg"))

        for badPath in ["../escape.jpg", "sub/nested.jpg", "", ".dotfile.jpg", "a\\b.jpg", "bad\0.jpg"] {
            XCTAssertThrowsError(
                try store.writeEncryptedMediaBlob(data: secretBytes, relativePath: badPath),
                "Expected traversal rejection on write for \(badPath)"
            )
            XCTAssertThrowsError(
                try store.readEncryptedMediaBlob(relativePath: badPath),
                "Expected traversal rejection on read for \(badPath)"
            )
        }

        // clearChat() wipes all media blobs while keeping thread store valid.
        store.clearChat()
        let remainingAfterClear =
            (try? FileManager.default.contentsOfDirectory(atPath: store.mediaDirectoryURL.path)) ?? []
        XCTAssertTrue(remainingAfterClear.isEmpty)
        XCTAssertFalse(FileManager.default.fileExists(atPath: blobURL.path))

        // Re-write and verify full wipeAllLocalData() removes entire MyPhoneLocalAI directory + key.
        try store.writeEncryptedMediaBlob(data: secretBytes, relativePath: "voice_01.m4a")
        XCTAssertTrue(FileManager.default.fileExists(atPath: store.mediaDirectoryURL.path))
        MyPhoneAiStore.wipeAllLocalData(baseDirectory: dir, keyProvider: keyProvider)
        XCTAssertFalse(FileManager.default.fileExists(atPath: store.storageDirectoryURL.path))
        XCTAssertNil(keyProvider.loadKey())
    }

    func testRealVisionOcrExtractsReadableTextFromRenderedSignImage() throws {
        let size = CGSize(width: 640, height: 220)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let image = UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(origin: .zero, size: size))
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.boldSystemFont(ofSize: 58),
                .foregroundColor: UIColor.black
            ]
            NSString(string: "CAFE MENU 250").draw(at: CGPoint(x: 42, y: 74), withAttributes: attrs)
        }
        let cgImage = try XCTUnwrap(image.cgImage)
        let context = DefaultMyPhoneAiMediaAnalyzer.analyzeCGImage(cgImage, preferredLanguages: ["en"])
        let extracted = try XCTUnwrap(context, "Expected Vision OCR to extract text from rendered sign")
        let upper = extracted.uppercased()
        XCTAssertTrue(
            upper.contains("CAFE") || upper.contains("MENU") || upper.contains("250"),
            "Unexpected Vision OCR context: \(extracted)"
        )
    }

    @MainActor
    func testMultimodalPhotoVoiceAndVideoCircleFlowsAndClearRaceSafety() async throws {
        let dir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: dir) }
        let keyProvider = InMemoryMyPhoneAiKeyProvider()

        actor PromptRecorder {
            var prompts: [String] = []
            func record(_ p: String) { prompts.append(p) }
            func all() -> [String] { prompts }
        }
        struct StubAnalyzer: MyPhoneAiMediaAnalyzing {
            let delayNs: UInt64
            func analyzePhoto(
                data: Data,
                mimeType: String,
                preferredLanguages: [String]
            ) async -> MyPhoneAiMediaAnalysis {
                if delayNs > 0 { try? await Task.sleep(nanoseconds: delayNs) }
                return MyPhoneAiMediaAnalysis(extractedContext: "Text: Tostada €3.00")
            }
            func analyzeVoiceNote(
                url: URL,
                durationMs: Int64?,
                preferredLanguages: [String]
            ) async -> MyPhoneAiMediaAnalysis {
                if delayNs > 0 { try? await Task.sleep(nanoseconds: delayNs) }
                return MyPhoneAiMediaAnalysis(
                    extractedContext: "¿Cómo pido la cuenta?",
                    durationMs: 4_200
                )
            }
            func analyzeVideo(
                url: URL,
                isVideoCircle: Bool,
                durationMs: Int64?,
                preferredLanguages: [String]
            ) async -> MyPhoneAiMediaAnalysis {
                if delayNs > 0 { try? await Task.sleep(nanoseconds: delayNs) }
                return MyPhoneAiMediaAnalysis(
                    extractedContext: "Audio: Nos vemos pronto. Visual: plaza",
                    durationMs: 6_000
                )
            }
        }

        let recorder = PromptRecorder()
        let backend = ScriptedMyPhoneAiBackend { _, _, prompt, onPartial in
            await recorder.record(prompt)
            await onPartial("Listo")
            return "Listo"
        }
        let store = MyPhoneAiStore(
            baseDirectory: dir,
            keyProvider: keyProvider,
            engine: MyPhoneAiEngine(backend: backend),
            mediaAnalyzer: StubAnalyzer(delayNs: 0),
            clockMs: { 1_735_489_470_000 }
        )

        // 1. Photo message with caption
        let photoBytes = try XCTUnwrap(
            UIGraphicsImageRenderer(size: CGSize(width: 16, height: 16)).image { ctx in
                UIColor.orange.setFill()
                ctx.fill(CGRect(x: 0, y: 0, width: 16, height: 16))
            }.jpegData(compressionQuality: 0.8)
        )
        XCTAssertTrue(
            store.sendPhotoMessage(
                data: photoBytes,
                caption: "What is on this menu?",
                knownLanguage: "en",
                defaultTargetLanguage: "es",
                immersionEnabled: true
            )
        )
        await store.waitForGenerationForTests()

        // 2. Voice note with empty caption
        let voiceFile = dir.appendingPathComponent("sample.m4a")
        try Data("fake-m4a-bytes".utf8).write(to: voiceFile)
        XCTAssertTrue(
            store.sendVoiceNoteMessage(
                audioURL: voiceFile,
                durationMs: 4_200,
                knownLanguage: "en",
                defaultTargetLanguage: "es",
                immersionEnabled: true,
                deleteSourceOnFinish: true
            )
        )
        await store.waitForGenerationForTests()
        XCTAssertFalse(FileManager.default.fileExists(atPath: voiceFile.path))

        // 3. Video circle message
        let circleFile = dir.appendingPathComponent("sample-circle.mp4")
        try Data("fake-mp4-bytes".utf8).write(to: circleFile)
        XCTAssertTrue(
            store.sendVideoMessage(
                videoURL: circleFile,
                isVideoCircle: true,
                durationMs: 6_000,
                caption: "Translate this",
                knownLanguage: "en",
                defaultTargetLanguage: "es",
                immersionEnabled: true,
                deleteSourceOnFinish: true
            )
        )
        await store.waitForGenerationForTests()
        XCTAssertFalse(FileManager.default.fileExists(atPath: circleFile.path))

        // Verify exact prompts & multi-turn context retention
        let prompts = await recorder.all()
        XCTAssertEqual(prompts.count, 3)
        XCTAssertTrue(prompts[0].contains("[Photo]"))
        XCTAssertTrue(prompts[0].contains("Tostada €3.00"))
        XCTAssertTrue(prompts[0].contains("What is on this menu?"))
        XCTAssertTrue(prompts[1].contains("[Voice note"))
        XCTAssertTrue(prompts[1].contains("¿Cómo pido la cuenta?"))
        XCTAssertTrue(prompts[2].contains("[Video circle"))
        XCTAssertTrue(prompts[2].contains("Nos vemos pronto"))
        XCTAssertTrue(prompts[2].contains("¿Cómo pido la cuenta?"))

        // Verify persistence across reload + UI hosting for every bubble kind
        let reloaded = MyPhoneAiStore(
            baseDirectory: dir,
            keyProvider: keyProvider,
            engine: MyPhoneAiEngine(backend: backend),
            mediaAnalyzer: StubAnalyzer(delayNs: 0)
        )
        XCTAssertEqual(reloaded.messages.count, 6)
        let suiteName = "co.fallsoft.vipi.myphone.mediaui.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }
        let appState = AppState(defaults: defaults, myPhoneAi: reloaded)
        let host = UIHostingController(rootView: MyPhoneAiConversationView(store: reloaded).environment(appState))
        host.view.frame = CGRect(x: 0, y: 0, width: 390, height: 844)
        host.view.layoutIfNeeded()
        XCTAssertGreaterThan(host.sizeThatFits(in: CGSize(width: 390, height: 844)).height, 0)

        // Verify clearChat() removes all persisted media files and prevents mid-flight resurrection
        let slowStore = MyPhoneAiStore(
            baseDirectory: dir,
            keyProvider: keyProvider,
            engine: MyPhoneAiEngine(backend: backend),
            mediaAnalyzer: StubAnalyzer(delayNs: 200_000_000)
        )
        XCTAssertTrue(
            slowStore.sendPhotoMessage(
                data: photoBytes,
                caption: "Should vanish",
                knownLanguage: "en",
                defaultTargetLanguage: "es",
                immersionEnabled: true
            )
        )
        slowStore.clearChat()
        try await Task.sleep(nanoseconds: 250_000_000)
        XCTAssertTrue(slowStore.messages.isEmpty)
        let leftovers = (try? FileManager.default.contentsOfDirectory(atPath: slowStore.mediaDirectoryURL.path)) ?? []
        XCTAssertTrue(leftovers.isEmpty, "Expected no orphaned blobs after clearChat, got \(leftovers)")
    }

    func testCanonicalDirectoryPathNormalizesPrivateVarAndTmpAliases() {
        let varURL = URL(fileURLWithPath: "/var/mobile/Containers/Data/Application/ABC/my_phone_media")
        let privateVarURL = URL(fileURLWithPath: "/private/var/mobile/Containers/Data/Application/ABC/my_phone_media")
        XCTAssertEqual(
            MyPhoneAiEncryptedStorage.canonicalDirectoryPath(varURL),
            MyPhoneAiEncryptedStorage.canonicalDirectoryPath(privateVarURL)
        )
        let tmpURL = URL(fileURLWithPath: "/tmp/vipi_media_test")
        let privateTmpURL = URL(fileURLWithPath: "/private/tmp/vipi_media_test")
        XCTAssertEqual(
            MyPhoneAiEncryptedStorage.canonicalDirectoryPath(tmpURL),
            MyPhoneAiEncryptedStorage.canonicalDirectoryPath(privateTmpURL)
        )
    }
}
