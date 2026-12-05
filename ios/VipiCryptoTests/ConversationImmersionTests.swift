import XCTest
import VipiCore
@testable import Vipi

/// Exercises production orchestration at the native SDK request boundary.
/// Supplied SDK responses do not qualify Apple/ML Kit execution or language quality.
@MainActor final class ConversationImmersionTests: XCTestCase {
    private func next(_ owner: ConversationImmersion, file: StaticString = #filePath, line: UInt = #line) async throws
        -> ConversationImmersion.Request
    {
        let deadline = ContinuousClock.now.advanced(by: .seconds(2))
        while owner.request == nil && ContinuousClock.now < deadline { await Task.yield() }
        return try XCTUnwrap(owner.request, "Expected actual native SDK request", file: file, line: line)
    }
    func testOnboardingExampleUsesOnlyTheSelectedPairForEverySupportedDirection() async throws {
        let english = VipiLanguage.named("en").exampleGreeting
        for source in VipiLanguage.initial {
            XCTAssertFalse(source.exampleGreeting.isEmpty)
            if source.id != "en" { XCTAssertNotEqual(source.exampleGreeting, english) }
            for target in VipiLanguage.initial where target.id != source.id {
                let pair = TranslationPair(source: source.id, target: target.id)
                var readiness: [TranslationPair] = []
                let owner = ConversationImmersion(
                    modelStatus: { requested in
                        readiness.append(requested)
                        return requested == pair ? .installed : .downloadable
                    },
                    identify: { _ in
                        XCTFail(
                            "An authored example has a known source language; classification must not request a different pair"
                        )
                        return "en"
                    })
                await owner.configure(pair: pair, mode: .fullMessages)
                owner.selectInputLanguage(pair.source, for: "language-preview")
                let identity = owner.identity(messageID: "language-preview", text: source.exampleGreeting)
                let work = Task { await owner.translatedMessage(for: identity) }
                let request = try await next(owner)
                XCTAssertEqual(request.pair, pair)
                XCTAssertEqual(request.text, source.exampleGreeting)
                XCTAssertEqual(readiness, [pair], "The selected pair must be sufficient for this example")
                // Stop at the real SDK request boundary. No supplied target
                // sentence or test response can stand in for model quality.
                await owner.finish(request, translation: nil)
                _ = await work.value
                owner.close()
            }
        }
    }
    func testEveryMessageRequestsFullTranslationIncludingShortAndFormerReferenceHits() async throws {
        let owner = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in nil })
        await owner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { owner.close() }
        for (index, text) in ["yes", "OK", "Coffee tomorrow?", "A completely new sentence about the purple umbrella."]
            .enumerated()
        {
            let id = "message-\(index)", identity = owner.identity(messageID: "message-\(index)", text: text)
            let task = Task { await owner.translatedMessage(for: identity) }
            let request = try await next(owner)
            XCTAssertEqual(request.text, text)
            XCTAssertEqual(request.pair, .init(source: "en", target: "es"))
            let supplied = "Respuesta completa \(index)."
            await owner.finish(request, translation: supplied)
            let received = await task.value
            let result = try XCTUnwrap(received)
            XCTAssertEqual(result.original, text)
            XCTAssertEqual(result.practiceText, supplied)
            XCTAssertEqual(result.meaningText, text)
            XCTAssertEqual(result.practiceLanguage, "es")
            XCTAssertEqual(result.meaningLanguage, "en")
            XCTAssertEqual(owner.lastOutcome?.localTranslationCalls, 1)
            XCTAssertTrue(result.presentation.spans.isEmpty, "No invented word correspondence")
            let cached = await owner.translatedMessage(for: owner.identity(messageID: id, text: text))
            XCTAssertEqual(cached, result)
            XCTAssertNil(owner.request)
            XCTAssertTrue(owner.lastOutcome?.cacheHit == true)
        }
    }
    func testDistinctIdenticalMessagesTranslateSeparatelyAndConcurrentSameMessageCoalesces() async throws {
        let owner = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in nil })
        await owner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { owner.close() }
        let first = owner.identity(messageID: "first", text: "OK")
        let a = Task { await owner.translatedMessage(for: first) },
            b = Task { await owner.translatedMessage(for: first) }
        let request = try await next(owner)
        await owner.finish(request, translation: "Vale")
        let firstValue = await a.value, secondValue = await b.value
        XCTAssertEqual(firstValue, secondValue)
        XCTAssertNil(owner.request)
        let second = owner.identity(messageID: "second", text: "OK")
        let c = Task { await owner.translatedMessage(for: second) }
        let nextRequest = try await next(owner)
        XCTAssertNotEqual(nextRequest.id, request.id)
        await owner.finish(nextRequest, translation: "De acuerdo")
        let other = await c.value
        XCTAssertEqual(other?.practiceText, "De acuerdo")
    }
    func testPracticeInputRemainsExactAndNeedsNoForwardTranslationOrReverseDownload() async throws {
        var checkedPairs: [TranslationPair] = []
        let owner = ConversationImmersion(
            modelStatus: { requested in
                checkedPairs.append(requested)
                if requested == TranslationPair(source: "en", target: "ja") {
                    XCTFail("Already-target text needs no forward translation model")
                }
                return .downloadable
            }, identify: { _ in "ja" },
            nativeTranslation: { _, _ in
                XCTFail("Undownloaded reverse model must fall back without translating")
                throw ConversationImmersion.ProviderError.unavailable
            })
        await owner.configure(pair: .init(source: "en", target: "ja"), mode: .fullMessages)
        defer { owner.close() }
        let original = "はい", identity = owner.identity(messageID: "incoming", text: "はい")
        let returned = await owner.translatedMessage(for: identity)
        let value = try XCTUnwrap(returned)
        XCTAssertEqual(checkedPairs, [TranslationPair(source: "ja", target: "en")])
        XCTAssertEqual(value.original, original)
        XCTAssertEqual(value.practiceText, original)
        XCTAssertEqual(value.meaningText, original)
        XCTAssertEqual(value.presentation.original, original)
        XCTAssertEqual(owner.lastOutcome?.localTranslationCalls, 0)
    }
    func testTargetInputReverseTranslatesMeaningWhenInstalledAndMixedSentencesStayClean() async throws {
        var calls: [String] = []
        let owner = ConversationImmersion(
            modelStatus: { _ in .installed },
            nativeTranslation: { text, pair in
                calls.append("\(pair.source)->\(pair.target):\(text)")
                switch (pair.source, pair.target, text) {
                case ("ja", "en", let s) where s.contains("はい"): return "Yes"
                case ("es", "en", "Hola."): return "Hello."
                case ("en", "es", "Can we meet tomorrow?"): return "¿Podemos vernos mañana?"
                case ("en", "es", "Hola, can we meet?"): return "Hola, ¿podemos vernos?"
                default: return text
                }
            })
        await owner.configure(pair: .init(source: "en", target: "ja"), mode: .fullMessages)
        defer { owner.close() }
        let jaOriginal = "はい"
        let jaReturned = await owner.translatedMessage(for: owner.identity(messageID: "ja-1", text: jaOriginal))
        let jaValue = try XCTUnwrap(jaReturned)
        XCTAssertEqual(jaValue.original, jaOriginal)
        XCTAssertEqual(jaValue.practiceText, jaOriginal)
        XCTAssertEqual(jaValue.meaningText, "Yes")
        XCTAssertEqual(calls, ["ja->en:はい"])

        calls.removeAll()
        await owner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        let mixedMultiReturned = await owner.translatedMessage(
            for: owner.identity(messageID: "mix-multi", text: "Hola. Can we meet tomorrow?"))
        let mixedMulti = try XCTUnwrap(mixedMultiReturned)
        XCTAssertEqual(mixedMulti.practiceText, "Hola. ¿Podemos vernos mañana?")
        XCTAssertEqual(mixedMulti.meaningText, "Hello. Can we meet tomorrow?")
        XCTAssertEqual(calls, ["es->en:Hola.", "en->es:Can we meet tomorrow?"])

        calls.removeAll()
        let singleMixedReturned = await owner.translatedMessage(
            for: owner.identity(messageID: "mix-single", text: "Hola, can we meet?"))
        let singleMixed = try XCTUnwrap(singleMixedReturned)
        XCTAssertEqual(singleMixed.practiceText, "Hola, ¿podemos vernos?")
        XCTAssertEqual(singleMixed.meaningText, "Hola, can we meet?")
        XCTAssertEqual(calls, ["en->es:Hola, can we meet?"])
    }
    func testDoubleTapInputLanguageOverridePersistsInVaultAcrossReload() async throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("vipi-toggle-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let vault = try MessageVault(account: UUID(), directory: root)
        let id = "msg-cognate"
        let text = "No"
        func makeOwner() async -> ConversationImmersion {
            let o = ConversationImmersion(
                modelStatus: { _ in .installed }, identify: { _ in "es" },
                nativeTranslation: { s, pair in "\(pair.source)->\(pair.target):\(s)" })
            o.attachCache(vault)
            await o.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
            return o
        }
        let first = await makeOwner()
        let autoIdentity = first.identity(messageID: id, text: text)
        let autoReturned = await first.translatedMessage(for: autoIdentity)
        let autoValue = try XCTUnwrap(autoReturned)
        XCTAssertEqual(autoValue.inputLanguage, "es")
        XCTAssertEqual(autoValue.practiceText, "No")
        XCTAssertEqual(autoValue.meaningText, "es->en:No")

        first.toggleInputLanguage(for: autoIdentity)
        let toggledIdentity = first.identity(messageID: id, text: text)
        XCTAssertEqual(toggledIdentity.inputLanguage, "en")
        let toggledReturned = await first.translatedMessage(for: toggledIdentity)
        let toggledValue = try XCTUnwrap(toggledReturned)
        XCTAssertEqual(toggledValue.inputLanguage, "en")
        XCTAssertEqual(toggledValue.practiceText, "en->es:No")
        XCTAssertEqual(toggledValue.meaningText, "No")
        first.close()

        let reopened = await makeOwner()
        let persistedIdentity = reopened.identity(messageID: id, text: text)
        XCTAssertEqual(persistedIdentity.inputLanguage, "en")
        let persistedReturned = await reopened.translatedMessage(for: persistedIdentity)
        let persistedValue = try XCTUnwrap(persistedReturned)
        XCTAssertEqual(persistedValue.practiceText, "en->es:No")
        reopened.close()
    }
    func testThirdLanguageGetsPracticeWithOneModelCallAndHoldKeepsExactAuthoredOriginal() async throws {
        let owner = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in "es" })
        await owner.configure(pair: .init(source: "en", target: "ja"), mode: .fullMessages)
        defer { owner.close() }
        let original = "¿Dónde está la estación?",
            identity = owner.identity(messageID: "received", text: "¿Dónde está la estación?")
        let task = Task { await owner.translatedMessage(for: identity) }
        let practice = try await next(owner)
        XCTAssertEqual(practice.pair, .init(source: "es", target: "ja"))
        await owner.finish(practice, translation: "駅はどこですか？")
        let returned = await task.value
        let value = try XCTUnwrap(returned)
        XCTAssertEqual(value.original, original)
        XCTAssertEqual(value.practiceText, "駅はどこですか？")
        XCTAssertEqual(value.meaningText, original)
        XCTAssertEqual(value.presentation.original, original)
        XCTAssertEqual(owner.lastOutcome?.localTranslationCalls, 1)
        XCTAssertNil(owner.request)
    }
    func testMissingModelsAndFailedProviderRemainExplicitAndRetryable() async throws {
        var installed = false
        let owner = ConversationImmersion(
            modelStatus: { _ in installed ? .installed : .downloadable }, identify: { _ in nil })
        await owner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { owner.close() }
        let identity = owner.identity(messageID: "sent", text: "A new message")
        let missing = await owner.translatedMessage(for: identity)
        XCTAssertNil(missing)
        XCTAssertEqual(owner.phase(for: identity), .needsDownload)
        XCTAssertNil(owner.cached(identity.text, messageID: identity.messageID))
        installed = true
        owner.retry(identity)
        let first = Task { await owner.translatedMessage(for: identity) }
        await owner.finish(try await next(owner), translation: nil)
        let failure = await first.value
        XCTAssertNil(failure)
        XCTAssertEqual(owner.phase(for: identity), .failed)
        XCTAssertNil(owner.cached(identity.text, messageID: identity.messageID))
        owner.retry(identity)
        let retry = Task { await owner.translatedMessage(for: identity) }
        await owner.finish(try await next(owner), translation: "Un mensaje nuevo")
        let retried = await retry.value
        XCTAssertEqual(retried?.practiceText, "Un mensaje nuevo")
        XCTAssertEqual(owner.phase(for: identity), .ready)
    }
    func testCloseCancelsPendingAndLateResultCannotPublishOrPlay() async throws {
        let owner = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in nil })
        await owner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        let identity = owner.identity(messageID: "late", text: "Please translate this")
        let task = Task { await owner.translatedMessage(for: identity) }
        let request = try await next(owner)
        owner.close()
        await owner.finish(request, translation: "Una respuesta tardía")
        let cancelled = await task.value
        XCTAssertNil(cancelled)
        XCTAssertNil(owner.translation(for: identity))
        XCTAssertNil(owner.request)
        XCTAssertNil(owner.cached(identity.text, messageID: identity.messageID))
    }
    func testUnchangedModelOutputIsRetainedAfterRealRequestRatherThanHeuristicallyRejected() async throws {
        let owner = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in nil })
        await owner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { owner.close() }
        let original = "Ada 42 🙂", identity = owner.identity(messageID: "literal", text: "Ada 42 🙂")
        let task = Task { await owner.translatedMessage(for: identity) }
        let request = try await next(owner)
        await owner.finish(request, translation: original)
        let unchanged = await task.value
        XCTAssertEqual(unchanged?.practiceText, original)
        XCTAssertEqual(owner.lastOutcome?.localTranslationCalls, 1)
    }
    func testForegroundAndHistoryWaitersDoNotSilentlyRetryFailedMessage() async throws {
        let owner = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in nil })
        await owner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { owner.close() }
        let identity = owner.identity(messageID: "retry-required", text: "Keep this failure actionable.")
        let task = Task { await owner.translatedMessage(for: identity) }
        await owner.finish(try await next(owner), translation: nil)
        let failed = await task.value
        XCTAssertNil(failed)
        XCTAssertEqual(owner.phase(for: identity), .failed)
        let foreground = await owner.translatedMessage(for: identity)
        await owner.prepareStoredMessage(id: identity.messageID, text: identity.text)
        XCTAssertNil(foreground)
        XCTAssertNil(owner.request)
        XCTAssertEqual(owner.phase(for: identity), .failed)
        owner.retry(identity)
        let retry = Task { await owner.translatedMessage(for: identity) }
        await owner.finish(try await next(owner), translation: "Mantén este error recuperable.")
        let received = await retry.value
        XCTAssertNotNil(received)
        XCTAssertEqual(owner.phase(for: identity), .ready)
    }

}
