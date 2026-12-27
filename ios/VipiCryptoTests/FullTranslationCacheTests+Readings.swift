import Foundation
import VipiCore
import XCTest
@testable import Vipi

extension FullTranslationCacheTests {
    func testUnavailableGuidePersistsAndExplicitRetryNeverRetranslates() async throws {
        let vault = try store(),
            probe = ReadingStatusProbe([nil, .init(text: "míngtiān", provenance: .localTransliteration)])
        func make() async -> ConversationImmersion {
            let current = ConversationImmersion(
                modelStatus: { _ in .installed }, identify: { _ in nil },
                fullReadingProducer: { text, language in await probe.read(text, language) })
            await current.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
            current.attachCache(vault)
            return current
        }
        let first = await make()
        let value = try await complete(first, id: "guide-retry", text: "Tomorrow", target: "明天")
        XCTAssertEqual(value.readingState?.status, .unavailable)
        XCTAssertEqual(value.practiceText, "明天")
        XCTAssertEqual(first.phase(for: first.identity(messageID: "guide-retry", text: "Tomorrow")), .ready)
        first.close()
        let second = await make(), identity = second.identity(messageID: "guide-retry", text: "Tomorrow")
        let saved = await second.translatedMessage(for: identity)
        XCTAssertEqual(saved, value)
        XCTAssertNil(second.request)
        let callsBefore = await probe.count
        XCTAssertEqual(callsBefore, 1)
        let retry = try XCTUnwrap(second.retryReading(identity))
        XCTAssertNil(second.retryReading(identity))  // repeated tap shares the same pending work
        await retry.value
        await second.flushPendingCacheWrites()
        XCTAssertFalse(second.readingRetryPending(for: identity))
        let updated = try XCTUnwrap(second.translation(for: identity))
        XCTAssertEqual(updated.readingState?.status, .available)
        XCTAssertEqual(updated.practiceReading, "míngtiān")
        XCTAssertEqual(updated.practiceText, value.practiceText)
        XCTAssertEqual(updated.original, value.original)
        XCTAssertEqual(updated.meaningText, value.meaningText)
        XCTAssertNil(second.request)
        let callsAfter = await probe.count
        XCTAssertEqual(callsAfter, 2)
        second.close()
        let third = await make()
        defer { third.close() }
        let reopened = await third.translatedMessage(for: third.identity(messageID: "guide-retry", text: "Tomorrow"))
        XCTAssertEqual(reopened, updated)
        XCTAssertNil(third.request)
        let callsReopened = await probe.count
        XCTAssertEqual(callsReopened, 2)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation").count }, 1)
    }

    func testLegacyReadingRefreshKeepsExactTranslationCacheKeyAndOriginal() async throws {
        XCTAssertEqual(
            MessageTranslationCache.translationCacheCompatibilitySuffix,
            "live-full-text-2-byte-contract:pinyin-pro-3.29.5-marked-native-2:ec2f31077ea4aa2f531e0711366bb3d07af495c8ab53f144f32a5b231ed3f35c:cf-hangul-orthographic-guard-1:cf-japanese-guard-sokuon-1:cf-arabic-latin"
        )
        XCTAssertNotEqual(
            MessageTranslationCache.translationCacheCompatibilitySuffix, FullSentenceReadings.policy,
            "Reading expansion must not invalidate stored full translations")
        let vault = try store(), first = await owner(vault, target: "zh")
        _ = try await complete(first, id: "old-guide", text: "Tomorrow", target: "明天")
        first.close()
        let key = try XCTUnwrap(vault.transaction { try vault.ids("full-message-translation").first })
        let bytes = try XCTUnwrap(vault.transaction { try vault.get("full-message-translation", key) })
        var record = try XCTUnwrap(JSONSerialization.jsonObject(with: bytes) as? [String: Any])
        var value = try XCTUnwrap(record["value"] as? [String: Any])
        value.removeValue(forKey: "readingState")
        value["practiceReading"] = "stale guide"
        record["value"] = value
        try vault.transaction {
            try vault.put("full-message-translation", key, JSONSerialization.data(withJSONObject: record))
        }
        let probe = ReadingStatusProbe([.init(text: "míngtiān", provenance: .localTransliteration)])
        let current = ConversationImmersion(
            modelStatus: { _ in .installed }, identify: { _ in nil },
            fullReadingProducer: { text, language in await probe.read(text, language) })
        await current.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
        current.attachCache(vault)
        defer { current.close() }
        let updated = await current.translatedMessage(for: current.identity(messageID: "old-guide", text: "Tomorrow"))
        XCTAssertEqual(updated?.practiceReading, "míngtiān")
        XCTAssertEqual(updated?.readingState?.status, .available)
        XCTAssertEqual(updated?.original, "Tomorrow")
        XCTAssertEqual(updated?.practiceText, "明天")
        XCTAssertNil(current.request)
        XCTAssertEqual(current.lastOutcome?.localTranslationCalls, 0)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation") }, [key])
        let calls = await probe.count
        XCTAssertEqual(calls, 1)
    }

    func testMalformedReadingMetadataRefreshesWithoutDiscardingTranslation() async throws {
        let vault = try store(), first = await owner(vault, target: "zh")
        _ = try await complete(first, id: "invalid-guide", text: "Tomorrow", target: "明天")
        first.close()
        let key = try XCTUnwrap(vault.transaction { try vault.ids("full-message-translation").first })
        let bytes = try XCTUnwrap(vault.transaction { try vault.get("full-message-translation", key) })
        var record = try XCTUnwrap(JSONSerialization.jsonObject(with: bytes) as? [String: Any])
        var value = try XCTUnwrap(record["value"] as? [String: Any])
        value["readingState"] = [
            "status": "future-unknown-status", "failure": "future-reason", "policy": "future-version"
        ]
        value["practiceReading"] = 42
        record["value"] = value
        try vault.transaction {
            try vault.put("full-message-translation", key, JSONSerialization.data(withJSONObject: record))
        }
        let probe = ReadingStatusProbe([.init(text: "míngtiān", provenance: .localTransliteration)])
        let current = ConversationImmersion(
            modelStatus: { _ in .installed }, identify: { _ in nil },
            fullReadingProducer: { text, language in await probe.read(text, language) })
        await current.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
        current.attachCache(vault)
        defer { current.close() }
        let updated = await current.translatedMessage(
            for: current.identity(messageID: "invalid-guide", text: "Tomorrow"))
        XCTAssertEqual(updated?.practiceReading, "míngtiān")
        XCTAssertEqual(updated?.readingState?.status, .available)
        XCTAssertEqual(updated?.original, "Tomorrow")
        XCTAssertEqual(updated?.practiceText, "明天")
        XCTAssertNil(current.request)
        XCTAssertEqual(current.lastOutcome?.localTranslationCalls, 0)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation") }, [key])
        let calls = await probe.count
        XCTAssertEqual(calls, 1)
    }

    func testLatinAndProtectedLiteralOutputNeedsNoReadingProvider() async throws {
        let vault = try store(), probe = ReadingStatusProbe([])
        let current = ConversationImmersion(
            modelStatus: { _ in .installed }, identify: { _ in nil },
            fullReadingProducer: { text, language in await probe.read(text, language) })
        await current.configure(pair: .init(source: "en", target: "ja"), mode: .fullMessages)
        current.attachCache(vault)
        defer { current.close() }
        let value = try await complete(
            current, id: "literal-guide", text: "Keep the link", target: "cafe\u{301} `日本語` https://example.com/日本 42 👩🏽‍💻"
        )
        XCTAssertEqual(value.readingState?.status, .notNeeded)
        XCTAssertNil(value.practiceReading)
        let calls = await probe.count
        XCTAssertEqual(calls, 0)
    }

    func testPartialNativeReadingDoesNotClaimCompleteLatinGuide() async throws {
        let vault = try store(), probe = ReadingStatusProbe([.init(text: "míng 天", provenance: .localTransliteration)])
        let current = ConversationImmersion(
            modelStatus: { _ in .installed }, identify: { _ in nil },
            fullReadingProducer: { text, language in await probe.read(text, language) })
        await current.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
        current.attachCache(vault)
        defer { current.close() }
        let value = try await complete(current, id: "partial-guide", text: "Tomorrow", target: "明天")
        XCTAssertEqual(value.readingState?.status, .unavailable)
        XCTAssertNil(value.practiceReading)
        XCTAssertEqual(value.readingState?.failure, .unresolved)
        XCTAssertFalse(value.readingState?.canRetry ?? true)
        XCTAssertNil(current.retryReading(current.identity(messageID: "partial-guide", text: "Tomorrow")))
        XCTAssertEqual(value.practiceText, "明天")
        XCTAssertEqual(value.meaningText, "Tomorrow")
        XCTAssertEqual(current.phase(for: current.identity(messageID: "partial-guide", text: "Tomorrow")), .ready)
    }

    func testStaticGuideFailurePersistsWithoutRetryOrTranslationReplay() async throws {
        let cases: [(String, FullReading, FullMessageReadingState.Failure)] = [
            (
                "oversized",
                .init(
                    text: String(repeating: "x", count: FullMessageBudget.recordBytes + 1),
                    provenance: .localTransliteration), .outputLimit
            ),
            (
                "record-overhead",
                .init(
                    text: String(repeating: "x", count: FullMessageBudget.recordBytes - 1),
                    provenance: .localTransliteration), .outputLimit
            ),
            ("empty", .init(text: " \n", provenance: .localTransliteration), .unresolved),
            ("partial", .init(text: "míng 天", provenance: .localTransliteration), .unresolved)
        ]
        for (id, reading, reason) in cases {
            let vault = try store(), probe = ReadingStatusProbe([reading])
            func make() async -> ConversationImmersion {
                let value = ConversationImmersion(
                    modelStatus: { _ in .installed }, identify: { _ in nil },
                    fullReadingProducer: { text, language in await probe.read(text, language) })
                await value.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
                value.attachCache(vault)
                return value
            }
            let first = await make(), identity = first.identity(messageID: id, text: "Tomorrow")
            let value = try await complete(first, id: id, text: "Tomorrow", target: "明天")
            XCTAssertEqual(value.readingState?.failure, reason)
            XCTAssertFalse(value.readingState?.canRetry ?? true)
            XCTAssertNil(value.practiceReading)
            XCTAssertNil(first.reading(for: value))
            XCTAssertNil(first.retryReading(identity))
            XCTAssertEqual(first.phase(for: identity), .ready)
            // Practice text is still the complete immutable native audio payload.
            XCTAssertEqual(value.practiceText, "明天")
            XCTAssertEqual(value.meaningText, "Tomorrow")
            XCTAssertEqual(value.original, "Tomorrow")
            first.close()
            let second = await make(), secondIdentity = second.identity(messageID: id, text: "Tomorrow")
            let saved = await second.translatedMessage(for: secondIdentity)
            XCTAssertEqual(saved, value)
            XCTAssertNil(second.request)
            XCTAssertNil(second.retryReading(secondIdentity))
            XCTAssertEqual(second.lastOutcome?.localTranslationCalls, 0)
            let count = await probe.count
            XCTAssertEqual(count, 1)
            XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation").count }, 1)
            second.close()
        }
    }
    func testCaughtReadingProducerThrowRemainsRetryableAndReady() async throws {
        let probe = ThrowingReadingStatusProbe(), vault = try store()
        let current = ConversationImmersion(
            modelStatus: { _ in .installed }, identify: { _ in nil },
            fullReadingProducer: { _, _ in try? await probe.read() })
        await current.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
        current.attachCache(vault)
        defer { current.close() }
        let value = try await complete(current, id: "throw-guide", text: "Tomorrow", target: "明天")
        let identity = current.identity(messageID: "throw-guide", text: "Tomorrow")
        XCTAssertEqual(value.readingState?.failure, .producerUnavailable)
        XCTAssertTrue(value.readingState?.canRetry == true)
        XCTAssertEqual(current.phase(for: identity), .ready)
        XCTAssertEqual(value.practiceText, "明天")
        let retry = try XCTUnwrap(current.retryReading(identity))
        await retry.value
        XCTAssertEqual(current.translation(for: identity)?.readingState?.failure, .producerUnavailable)
        XCTAssertNil(current.request)
        let count = await probe.count
        XCTAssertEqual(count, 2)
    }
    func testDetailedNativeFailureNeverLeaksIntoCompatibilityReading() {
        // Cyrillic in a Korean reading is explicitly untranscribed by the real
        // adapter before tokenization; this is not a supplied reading success.
        let source = "Ж"
        let detailed = FullSentenceReadings.resolveDetailed(source, language: "ko")
        XCTAssertEqual(detailed?.failure, .unresolved)
        XCTAssertEqual(detailed?.text, "")
        XCTAssertNil(FullSentenceReadings.resolve(source, language: "ko"))
        let missing = FullSentenceReadings(chinese: nil).detailedReading("明天", language: "zh")
        XCTAssertNil(missing)
        XCTAssertTrue(FullSentenceReadings.state(text: "明天", language: "zh", reading: missing).canRetry)
        let literalGuide = FullReading(text: "míngtiān 用户@例子.公司", provenance: .localTransliteration)
        XCTAssertEqual(
            FullSentenceReadings.state(text: "明天 用户@例子.公司", language: "zh", reading: literalGuide).status, .available)
    }
    func testForgetCancelsActualWarmLegacyCacheRefreshWithoutResurrectingDeletedText() async throws {
        let vault = try store()
        let removedID = "bot-68E21F9D-869E-4C46-890F-4E4957BFB472", retainedID = "retained-guide"
        let writer = ConversationImmersion(
            modelStatus: { _ in .installed }, identify: { _ in nil },
            fullReadingProducer: { text, _ in
                .init(text: text == "明天" ? "míngtiān" : "nǐ hǎo", provenance: .localTransliteration)
            })
        await writer.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
        writer.attachCache(vault)
        _ = try await complete(writer, id: removedID, text: "Tomorrow", target: "明天")
        let removedKey = try XCTUnwrap(vault.transaction { try vault.ids("full-message-translation").first })
        let retained = try await complete(writer, id: retainedID, text: "Hello", target: "你好")
        let retainedKey = try XCTUnwrap(
            vault.transaction { try vault.ids("full-message-translation").first { $0 != removedKey } })
        let retainedBytes = try XCTUnwrap(vault.transaction { try vault.get("full-message-translation", retainedKey) })
        writer.close()
        // A genuine encrypted cache hit whose missing metadata forces reading-
        // only migration. No translator response is supplied during the warm run.
        let stored = try XCTUnwrap(vault.transaction { try vault.get("full-message-translation", removedKey) })
        var record = try XCTUnwrap(JSONSerialization.jsonObject(with: stored) as? [String: Any])
        var value = try XCTUnwrap(record["value"] as? [String: Any])
        value.removeValue(forKey: "readingState")
        record["value"] = value
        try vault.transaction {
            try vault.put("full-message-translation", removedKey, JSONSerialization.data(withJSONObject: record))
        }
        let gate = LegacyWarmReadingGate()
        let current = ConversationImmersion(
            modelStatus: { _ in .installed }, identify: { _ in nil }, fullReadingProducer: { _, _ in await gate.read() }
        )
        await current.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
        current.attachCache(vault)
        defer { current.close() }
        let retainedIdentity = current.identity(messageID: retainedID, text: "Hello")
        let restored = await current.translatedMessage(for: retainedIdentity)
        XCTAssertEqual(restored, retained)
        XCTAssertNil(current.request)
        let removedIdentity = current.identity(messageID: removedID, text: "Tomorrow")
        let warm = try XCTUnwrap(current.warm([(id: removedID, text: "Tomorrow")]))
        let deadline = ContinuousClock.now.advanced(by: .seconds(3))
        while !(await gate.waiting) && ContinuousClock.now < deadline { await Task.yield() }
        let waiting = await gate.waiting
        guard waiting else {
            XCTFail("Actual owner.warm cache-hit refresh must enter the explicit reading gate")
            current.close()
            await gate.release()
            await warm.value
            return
        }
        XCTAssertNil(current.request, "Legacy guide migration must not request model translation")
        do { try current.forget(messageIDs: [removedID]) } catch {
            current.close()
            await gate.release()
            await warm.value
            throw error
        }
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation") }, [retainedKey])
        XCTAssertNil(current.translation(for: removedIdentity))
        XCTAssertEqual(current.translation(for: retainedIdentity), retained)
        // Release and await the exact already-started owner feeder. This proves
        // late work is quiescent before checking durable deletion, not just hidden.
        await gate.release()
        await warm.value
        XCTAssertNil(current.translation(for: removedIdentity))
        XCTAssertNil(current.request)
        XCTAssertEqual(current.translation(for: retainedIdentity), retained)
        XCTAssertEqual(current.phase(for: retainedIdentity), .ready)
        XCTAssertEqual(current.memoryCacheCount, 1)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation") }, [retainedKey])
        XCTAssertTrue(try vault.transaction { try vault.ids("full-message-translation-failure").isEmpty })
        let retainedAfter = try XCTUnwrap(vault.transaction { try vault.get("full-message-translation", retainedKey) })
        XCTAssertEqual(retainedAfter, retainedBytes)
        let readCount = await gate.count
        XCTAssertEqual(readCount, 1)
        let stillRetained = await current.translatedMessage(for: retainedIdentity)
        XCTAssertEqual(stillRetained, retained)
        XCTAssertNil(current.request)
        XCTAssertEqual(current.lastOutcome?.localTranslationCalls, 0)
    }

    func testClosingOwnerRejectsLateReadingRetryAndPreservesStoredMessage() async throws {
        let vault = try store(), gate = ReadingStatusGate()
        let current = ConversationImmersion(
            modelStatus: { _ in .installed }, identify: { _ in nil },
            fullReadingProducer: { _, _ in await gate.read() })
        await current.configure(pair: .init(source: "en", target: "zh"), mode: .fullMessages)
        current.attachCache(vault)
        let original = try await complete(current, id: "close-guide", text: "Tomorrow", target: "明天")
        let key = try XCTUnwrap(vault.transaction { try vault.ids("full-message-translation").first })
        let before = try vault.transaction { try vault.get("full-message-translation", key) }
        let identity = current.identity(messageID: "close-guide", text: "Tomorrow")
        let retry = try XCTUnwrap(current.retryReading(identity))
        let deadline = ContinuousClock.now.advanced(by: .seconds(3))
        while !(await gate.waiting) && ContinuousClock.now < deadline { await Task.yield() }
        let waiting = await gate.waiting
        XCTAssertTrue(waiting)
        current.close()
        await gate.release()
        await retry.value
        // A fresh owner must read the durable unavailable state without a model
        // call or a replay of the cancelled old owner's reading attempt.
        let reopened = await owner(vault, target: "zh")
        defer { reopened.close() }
        let value = await reopened.translatedMessage(for: reopened.identity(messageID: "close-guide", text: "Tomorrow"))
        XCTAssertEqual(value, original)
        XCTAssertNil(reopened.request)
        XCTAssertEqual(try vault.transaction { try vault.get("full-message-translation", key) }, before)
        XCTAssertNil(current.translation(for: identity))
    }

    func testBoundedTimeoutAutoRetriesAndNeverPoisonsVault() async throws {
        let vault = try store()
        let current = ConversationImmersion(
            modelStatus: { _ in .installed },
            fullTranslationTimeout: .milliseconds(80),
            identify: { _ in nil },
            isForegroundActive: { true })
        await current.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        current.attachCache(vault)
        defer { current.close() }

        // First timeout triggers automatic retry without failing immediately; second attempt succeeds.
        let recoverable = current.identity(messageID: "recover-1", text: "Good morning!")
        let recoverTask = Task { await current.translatedMessage(for: recoverable) }
        let firstAttempt = try await request(current)  // Let attempt 1 time out at ~80ms
        let clearDeadline = ContinuousClock.now.advanced(by: .seconds(2))
        while current.request?.id == firstAttempt.id && ContinuousClock.now < clearDeadline {
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertNotEqual(current.request?.id, firstAttempt.id, "Attempt 1 must time out before retry")
        let attempt2 = try await complete(
            current, id: recoverable.messageID, text: recoverable.text, target: "¡Buenos días!")
        let recovered = await recoverTask.value
        XCTAssertEqual(recovered?.practiceText, attempt2.practiceText)
        XCTAssertEqual(current.phase(for: recoverable), .ready)

        // Exhausting all 3 attempts sets ephemeral .timedOut (no vault poisoning) and recovers on retry.
        let stalled = current.identity(messageID: "stall-1", text: "Stalled message")
        let stalledTask = Task { await current.translatedMessage(for: stalled) }
        for _ in 0..<3 {
            _ = try await request(current)
            try await Task.sleep(for: .milliseconds(120))
        }
        let exhausted = await stalledTask.value
        XCTAssertNil(exhausted)
        XCTAssertEqual(current.phase(for: stalled), .timedOut)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation-failure").count }, 0)

        current.retryTransientTimeouts()
        let healed = try await complete(
            current, id: stalled.messageID, text: stalled.text, target: "Mensaje recuperado")
        XCTAssertEqual(healed.practiceText, "Mensaje recuperado")
    }

}

private actor ReadingStatusProbe {
    private var results: [FullReading?]
    private(set) var count = 0
    init(_ results: [FullReading?]) { self.results = results }
    func read(_ text: String, _ language: String) -> FullReading? {
        count += 1
        return results.isEmpty ? nil : results.removeFirst()
    }
}
private actor ReadingStatusGate {
    private var count = 0
    private var continuation: CheckedContinuation<FullReading?, Never>?
    var waiting: Bool { continuation != nil }
    func read() async -> FullReading? {
        count += 1
        if count == 1 { return nil }
        return await withCheckedContinuation { continuation = $0 }
    }
    func release() {
        continuation?.resume(returning: .init(text: "míngtiān", provenance: .localTransliteration))
        continuation = nil
    }
}

private actor ThrowingReadingStatusProbe {
    enum Failure: Error { case unavailable }
    private(set) var count = 0
    func read() throws -> FullReading? {
        count += 1
        throw Failure.unavailable
    }
}

private actor LegacyWarmReadingGate {
    private(set) var count = 0
    private var released = false
    private var continuation: CheckedContinuation<FullReading?, Never>?
    var waiting: Bool { continuation != nil }
    func read() async -> FullReading? {
        count += 1
        if released { return .init(text: "míngtiān", provenance: .localTransliteration) }
        return await withCheckedContinuation { continuation = $0 }
    }
    func release() {
        released = true
        continuation?.resume(returning: .init(text: "míngtiān", provenance: .localTransliteration))
        continuation = nil
    }
}
