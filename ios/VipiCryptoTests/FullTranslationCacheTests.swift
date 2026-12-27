import Foundation
import XCTest
import VipiCore
@testable import Vipi

/// Real encrypted MessageVault storage and production translation orchestration.
/// Controlled SDK completions qualify cache/lifetime behavior, not model quality.
@MainActor final class FullTranslationCacheTests: XCTestCase {
    func store() throws -> MessageVault {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(
            "full-translation-" + UUID().uuidString)
        let value = try MessageVault(account: account, directory: root)
        addTeardownBlock {
            try? value.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        return value
    }
    func owner(_ store: MessageVault, target: String = "es") async -> ConversationImmersion {
        let value = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in nil })
        await value.configure(pair: .init(source: "en", target: target), mode: .fullMessages)
        value.attachCache(store)
        return value
    }
    func request(_ owner: ConversationImmersion) async throws -> ConversationImmersion.Request {
        let deadline = ContinuousClock.now.advanced(by: .seconds(2))
        while owner.request == nil && ContinuousClock.now < deadline { await Task.yield() }
        return try XCTUnwrap(owner.request, "Production owner must request an actual SDK completion")
    }
    func complete(_ owner: ConversationImmersion, id: String, text: String, target: String) async throws
        -> FullMessageTranslation
    {
        let identity = owner.identity(messageID: id, text: text)
        let task = Task { await owner.translatedMessage(for: identity) }
        let pending = try await request(owner)
        XCTAssertEqual(pending.text, text)
        await owner.finish(pending, translation: target)
        let returned = await task.value
        await owner.flushPendingCacheWrites()
        return try XCTUnwrap(returned)
    }
    func testCompleteResultSurvivesOwnerAndVaultReopenWithoutAnotherSDKRequest() async throws {
        let original = "A completely unseen purple bicycle.", store = try store()
        let first = await owner(store)
        let value = try await complete(
            first, id: "durable", text: original, target: "Una bicicleta morada completamente nueva.")
        let url = store.url, account = store.account
        XCTAssertEqual(try store.transaction { try store.ids("full-message-translation").count }, 1)
        first.close()
        try store.close()
        let reopened = try MessageVault(
            account: account, directory: url.deletingLastPathComponent().deletingLastPathComponent())
        defer { try? reopened.close() }
        let second = await owner(reopened)
        defer { second.close() }
        let received = await second.translatedMessage(for: second.identity(messageID: "durable", text: original))
        XCTAssertEqual(received, value)
        XCTAssertNil(second.request)
        XCTAssertTrue(second.lastOutcome?.cacheHit == true)
        // SQLite must not contain the original or derivative cleartext.
        for file in [url, URL(fileURLWithPath: url.path + "-wal")]
        where FileManager.default.fileExists(atPath: file.path) {
            let bytes = try Data(contentsOf: file)
            XCTAssertNil(bytes.range(of: Data(original.utf8)))
            XCTAssertNil(bytes.range(of: Data(value.practiceText.utf8)))
        }
    }
    func testDifferentAccountPairAndExactSourceBytesCannotReuseCompletedResult() async throws {
        let store = try store(), other = try self.store()
        let first = await owner(store)
        _ = try await complete(first, id: "same-id", text: "café", target: "café traducido")
        first.close()
        for (vault, target, text) in [(other, "es", "café"), (store, "fr", "café"), (store, "es", "cafe\u{301}")] {
            let current = await owner(vault, target: target)
            let task = Task { await current.translatedMessage(for: current.identity(messageID: "same-id", text: text)) }
            let pending = try await request(current)
            XCTAssertEqual(pending.pair.target, target)
            XCTAssertTrue(pending.text.utf8.elementsEqual(text.utf8))
            XCTAssertNil(current.translation(for: current.identity(messageID: "same-id", text: text)))
            current.close()
            let result = await task.value
            XCTAssertNil(result)
        }
    }
    func testMalformedEncryptedCacheIsMissAndReplacedOnlyAfterCompleteResult() async throws {
        let store = try store(), first = await owner(store)
        _ = try await complete(first, id: "corrupt", text: "Keep my original.", target: "Conserva mi original.")
        first.close()
        let key = try XCTUnwrap(store.transaction { try store.ids("full-message-translation").first })
        try store.transaction { try store.put("full-message-translation", key, Data("invalid cache payload".utf8)) }
        let second = await owner(store)
        defer { second.close() }
        let task = Task {
            await second.translatedMessage(for: second.identity(messageID: "corrupt", text: "Keep my original."))
        }
        let pending = try await request(second)
        XCTAssertEqual(
            try store.transaction { try store.get("full-message-translation", key) }, Data("invalid cache payload".utf8)
        )
        await second.finish(pending, translation: "Guarda mi mensaje original.")
        let result = await task.value
        await second.flushPendingCacheWrites()
        XCTAssertEqual(result?.practiceText, "Guarda mi mensaje original.")
        XCTAssertNotEqual(
            try store.transaction { try store.get("full-message-translation", key) }, Data("invalid cache payload".utf8)
        )
    }
    func testCloseAndPairReplacementRejectLateCompletionWithoutDurableWrite() async throws {
        for changePair in [false, true] {
            let store = try store(), current = await owner(store)
            let old = current.identity(messageID: "late", text: "Do not save after logout.")
            let task = Task { await current.translatedMessage(for: old) }
            let pending = try await request(current)
            if changePair {
                await current.configure(pair: .init(source: "en", target: "fr"), mode: .fullMessages)
                current.attachCache(store)
            } else {
                current.close()
            }
            await current.finish(pending, translation: "No guardar después de salir.")
            let result = await task.value
            XCTAssertNil(result)
            XCTAssertNil(current.translation(for: old))
            XCTAssertEqual(try store.transaction { try store.ids("full-message-translation") }, [])
            current.close()
        }
    }
    func testForgetRemovesAllPairCachesCancelsPendingAndPreservesOtherMessageAndAccount() async throws {
        let store = try store(), other = try self.store()
        for target in ["es", "fr"] {
            let current = await owner(store, target: target)
            _ = try await complete(
                current, id: "deleted", text: "Delete this message.", target: "A real supplied model output.")
            current.close()
        }
        let preserved = await owner(store)
        _ = try await complete(
            preserved, id: "keep", text: "Keep this friend message.", target: "Conserva este mensaje.")
        let otherOwner = await owner(other)
        _ = try await complete(
            otherOwner, id: "deleted", text: "Other account private message.", target: "Otro mensaje privado.")
        otherOwner.close()
        let pendingTask = Task {
            await preserved.translatedMessage(
                for: preserved.identity(messageID: "pending-delete", text: "Pending private message."))
        }
        let pending = try await request(preserved)
        try preserved.forget(messageIDs: ["deleted", "pending-delete"])
        await preserved.finish(pending, translation: "Must never persist")
        let cancelled = await pendingTask.value
        XCTAssertNil(cancelled)
        XCTAssertEqual(try store.transaction { try store.ids("full-message-translation").count }, 1)
        XCTAssertEqual(try other.transaction { try other.ids("full-message-translation").count }, 1)
        let kept = await preserved.translatedMessage(
            for: preserved.identity(messageID: "keep", text: "Keep this friend message."))
        XCTAssertEqual(kept?.practiceText, "Conserva este mensaje.")
        XCTAssertNil(preserved.request)
        preserved.close()
    }
    func testDisappearingWaiterCannotCancelSharedTranslationOrWarmCompletion() async throws {
        let store = try store(), current = await owner(store)
        defer { current.close() }
        let identity = current.identity(messageID: "offscreen", text: "Translate while my row is offscreen.")
        let row = Task { await current.translatedMessage(for: identity) }
        let pending = try await request(current)
        row.cancel()
        let remaining = Task { await current.translatedMessage(for: identity) }
        await current.finish(pending, translation: "Traduce mientras mi mensaje está fuera de pantalla.")
        let cancelled = await row.value, completed = await remaining.value
        XCTAssertNil(cancelled)
        XCTAssertNotNil(completed)
        XCTAssertEqual(try store.transaction { try store.ids("full-message-translation").count }, 1)
        current.warm([(id: "inactive-chat", text: "A new message in another chat.")])
        let offscreen = try await request(current)
        XCTAssertEqual(offscreen.text, "A new message in another chat.")
        await current.finish(offscreen, translation: "Un mensaje nuevo en otro chat.")
        let deadline = ContinuousClock.now.advanced(by: .seconds(2))
        while current.translation(for: current.identity(messageID: "inactive-chat", text: offscreen.text)) == nil
            && ContinuousClock.now < deadline
        { await Task.yield() }
        XCTAssertNotNil(current.translation(for: current.identity(messageID: "inactive-chat", text: offscreen.text)))
    }
    func testEncryptedHistoryReplayIsBoundedAndKeepsMountedMessageReady() async throws {
        let store = try store(), writer = await owner(store)
        for index in 0..<6 {
            _ = try await complete(
                writer, id: "history-\(index)", text: "Stored source \(index)", target: "Traducción \(index)")
        }
        writer.close()
        let reader = ConversationImmersion(
            modelStatus: { _ in .installed }, memoryCacheLimit: 2, identify: { _ in nil })
        await reader.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        reader.attachCache(store)
        defer { reader.close() }
        let visible = reader.identity(messageID: "history-0", text: "Stored source 0")
        reader.retainVisible(visible)
        let displayed = await reader.translatedMessage(for: visible)
        XCTAssertEqual(displayed?.practiceText, "Traducción 0")
        for index in 1..<6 {
            await reader.prepareStoredMessage(id: "history-\(index)", text: "Stored source \(index)")
            XCTAssertNil(reader.request, "Encrypted replay must reuse complete results")
            XCTAssertLessThanOrEqual(reader.memoryCacheCount, 2)
            XCTAssertEqual(
                reader.translation(for: visible), displayed,
                "Background replay must not replace a mounted row with Preparing")
            XCTAssertEqual(reader.phase(for: visible), .ready)
        }
        reader.releaseVisible(visible)
        await reader.prepareStoredMessage(id: "history-1", text: "Stored source 1")
        XCTAssertLessThanOrEqual(reader.memoryCacheCount, 2)
        XCTAssertNil(reader.translation(for: visible))
        reader.retainVisible(visible)
        let restored = await reader.translatedMessage(for: visible)
        XCTAssertEqual(restored, displayed)
        XCTAssertNil(reader.request)
        reader.releaseVisible(visible)
    }

    func testResidentByteBudgetIncludesDiskHitsAndPreservesVisibleCompletedFace() async throws {
        let vault = try store(), writer = await owner(vault)
        for index in 0..<5 {
            _ = try await complete(
                writer, id: "bytes-\(index)", text: "Source \(index)", target: String(repeating: "á", count: 100))
        }
        writer.close()
        let reader = ConversationImmersion(
            modelStatus: { _ in .installed }, memoryCacheLimit: 128,
            memoryCacheByteLimit: 800, identify: { _ in nil })
        await reader.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        reader.attachCache(vault)
        defer { reader.close() }
        let pinned = reader.identity(messageID: "bytes-0", text: "Source 0")
        reader.retainVisible(pinned)
        let originalFace = await reader.translatedMessage(for: pinned)
        for index in 1..<5 {
            await reader.prepareStoredMessage(id: "bytes-\(index)", text: "Source \(index)")
            XCTAssertLessThanOrEqual(reader.residentMemoryBytes, 800)
            XCTAssertLessThanOrEqual(reader.residentStateCount, 2)
            XCTAssertEqual(reader.translation(for: pinned), originalFace)
            XCTAssertNil(reader.request)
        }
        reader.releaseVisible(pinned)
    }

    func testFailedStatesAreBoundedAndRequireExplicitRetryAfterOwnerReopen() async throws {
        let vault = try store()
        let first = ConversationImmersion(modelStatus: { _ in .installed }, memoryCacheLimit: 2, identify: { _ in nil })
        await first.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        first.attachCache(vault)
        for index in 0..<5 {
            let identity = first.identity(messageID: "failed-\(index)", text: "Private failed source \(index)")
            let work = Task { await first.translatedMessage(for: identity) }
            let pending = try await request(first)
            await first.finish(pending, translation: nil)
            let result = await work.value
            XCTAssertNil(result)
            XCTAssertLessThanOrEqual(first.residentStateCount, 2)
        }
        await first.flushPendingCacheWrites()
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation-failure").count }, 5)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation").count }, 0)
        first.close()
        let second = await owner(vault)
        defer { second.close() }
        let identity = second.identity(messageID: "failed-0", text: "Private failed source 0")
        let unchanged = await second.translatedMessage(for: identity)
        XCTAssertNil(unchanged)
        XCTAssertEqual(second.phase(for: identity), .failed)
        XCTAssertNil(second.request)
        second.retry(identity)
        let retried = try await complete(
            second, id: identity.messageID, text: identity.text, target: "Resultado completo.")
        XCTAssertEqual(retried.practiceText, "Resultado completo.")
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation-failure").count }, 4)
        try second.forget(messageIDs: ["failed-1"])
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation-failure").count }, 3)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation").count }, 1)
    }

    func testCancellationAndPreparationStateAreNotDurableTranslationFailures() async throws {
        for failure in [ConversationImmersion.ProviderError.cancelled, .modelNotReady, .unsupported, .preparation] {
            let vault = try store(), first = await owner(vault)
            let identity = first.identity(messageID: "transient", text: "Retry when the real model becomes ready.")
            let work = Task { await first.translatedMessage(for: identity) }
            let pending = try await request(first)
            await first.finish(pending, translation: nil, failure: failure)
            let result = await work.value
            XCTAssertNil(result)
            XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation-failure").count }, 0)
            first.close()
            let second = await owner(vault)
            _ = try await complete(
                second, id: identity.messageID, text: identity.text, target: "Traducción después de preparar el modelo."
            )
            second.close()
        }
    }

    func testExpandedCompleteFacesAndReadingSurviveEncryptedCacheWithoutTailTruncation() async throws {
        let vault = try store()
        let source = String(repeating: "a", count: 32_768)
        let practice = String(repeating: "汉", count: 23_000) + "👩🏽‍💻END"
        let reading = String(repeating: "hàn ", count: 23_000) + "👩🏽‍💻END"
        let writer = ConversationImmersion(
            modelStatus: { _ in .installed }, identify: { _ in nil },
            fullReadingProducer: { _, _ in
                .init(text: reading, provenance: .localTransliteration)
            })
        await writer.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
        writer.attachCache(vault)
        defer { writer.close() }
        let value = try await complete(writer, id: "expanded", text: source, target: practice)
        XCTAssertTrue(value.original.utf8.elementsEqual(source.utf8))
        XCTAssertEqual(value.practiceText, practice)
        XCTAssertEqual(value.practiceReading, reading)
        writer.close()
        let reader = ConversationImmersion(
            modelStatus: { _ in
                XCTFail("Complete encrypted hit must not reprepare models")
                return .unsupported
            }, identify: { _ in nil })
        await reader.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
        reader.attachCache(vault)
        defer { reader.close() }
        let saved = await reader.translatedMessage(for: reader.identity(messageID: "expanded", text: source))
        XCTAssertEqual(saved, value)
        XCTAssertNil(reader.request)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation").count }, 1)
    }

    func testDurableWarmReferencesLoadOnlyWhenReachedAndForgetRejectsQueuedWork() async throws {
        let current = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in nil })
        await current.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { current.close() }
        var loaded: [String] = []
        current.warmStored(id: "first") {
            loaded.append("first")
            return "First committed source."
        }
        let first = try await request(current)
        current.warmStored(id: "deleted") {
            loaded.append("deleted")
            return "Must never load a deleted message."
        }
        current.warmStored(id: "second") {
            loaded.append("second")
            return "Second committed source."
        }
        XCTAssertEqual(loaded, ["first"], "Pending durable work must retain IDs/loaders, not load every plaintext body")
        try current.forget(messageIDs: ["deleted"])
        await current.finish(first, translation: "Primero.")
        let second = try await request(current)
        XCTAssertEqual(second.text, "Second committed source.")
        XCTAssertEqual(loaded, ["first", "second"])
        current.close()
        await current.finish(second, translation: "Late result rejected.")
        XCTAssertNil(current.translation(for: current.identity(messageID: "second", text: "Second committed source.")))
    }
    func testFullReadingByteEvictionKeepsExpandedUnicodeTail() async throws {
        let cache = FullReadingCache(policy: "owner-byte-regression", byteLimit: 900) { text, _ in
            .init(text: text + " café\u{301} 👩🏽‍💻 tail", provenance: .localTransliteration)
        }
        for index in 0..<8 {
            let original = String(repeating: "字", count: 60) + "\(index)"
            let result = await cache.resolve(text: original, language: "zh")
            XCTAssertEqual(result?.text, original + " café\u{301} 👩🏽‍💻 tail")
            XCTAssertLessThanOrEqual(cache.residentBytes, 900)
        }
    }

}
