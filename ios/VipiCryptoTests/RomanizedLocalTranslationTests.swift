import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class RomanizedLocalTranslationTests: XCTestCase {
    func testCoreMLIndicXlitAndSlavicGreekNormalizersRunOffline() throws {
        let normalizer = RomanizedNormalizer.shared

        let hi1 = try XCTUnwrap(
            normalizer.normalize(
                "aap kal aana", assessment: try XCTUnwrap(RomanizedScriptShield.assess("aap kal aana"))))
        XCTAssertEqual(hi1.normalizedText, "आप कल आना")

        let hi2 = try XCTUnwrap(
            normalizer.normalize(
                "main to us par bharosa karta hoon",
                assessment: try XCTUnwrap(RomanizedScriptShield.assess("main to us par bharosa karta hoon"))))
        XCTAssertEqual(hi2.normalizedText, "मैं तो उस पर भरोसा करता हूँ")

        let hi3 = try XCTUnwrap(
            normalizer.normalize(
                "ghar mein sab theek hai",
                assessment: try XCTUnwrap(RomanizedScriptShield.assess("ghar mein sab theek hai"))))
        XCTAssertEqual(hi3.normalizedText, "घर में सब ठीक है")

        let hi4 = try XCTUnwrap(
            normalizer.normalize(
                "kal office meeting cancel ho gayi",
                assessment: try XCTUnwrap(RomanizedScriptShield.assess("kal office meeting cancel ho gayi"))))
        XCTAssertTrue(hi4.normalizedText.hasPrefix("कल ") && hi4.normalizedText.contains("ऑफिस"), hi4.normalizedText)

        let ur = try XCTUnwrap(
            normalizer.normalize(
                "salam aap kaise hain",
                assessment: try XCTUnwrap(RomanizedScriptShield.assess("salam aap kaise hain"))))
        XCTAssertEqual(ur.normalizedText, "سلام آپ کیسے ہیں")

        let ru = try XCTUnwrap(
            normalizer.normalize(
                "privet, ty zavtra pridesh?",
                assessment: try XCTUnwrap(RomanizedScriptShield.assess("privet, ty zavtra pridesh?"))))
        XCTAssertTrue(
            ["привет, ты завтра придешь?", "привет, ты завтра придёшь?"].contains(ru.normalizedText),
            ru.normalizedText)

        let el = try XCTUnwrap(
            normalizer.normalize(
                "kalimera, 8a er8eis avrio?",
                assessment: try XCTUnwrap(RomanizedScriptShield.assess("kalimera, 8a er8eis avrio?"))))
        XCTAssertEqual(el.normalizedText, "καλημέρα, θα έρθεις αύριο?")

        // OOV & Tier 2-4 Pedagogical Abstention
        let oov = try XCTUnwrap(RomanizedScriptShield.assess("xyzqwerty blorp", rawHypotheses: [("hi-Latn", 0.92)]))
        XCTAssertNil(normalizer.normalize("xyzqwerty blorp", assessment: oov))

        let arabizi = try XCTUnwrap(RomanizedScriptShield.assess("mar7aba 7abibi kifak"))
        XCTAssertEqual(arabizi.tier, .vetoOnly)
        XCTAssertNil(normalizer.normalize("mar7aba 7abibi kifak", assessment: arabizi))
    }

    func testFullAndIncrementalPipelinesTranslateRomanizedWithoutPoisoningVocabulary() async throws {
        let translator: (String, TranslationPair) async throws -> String = { text, pair in
            if pair.source == "hi" && pair.target == "en" {
                switch text {
                case "आप कल आना": return "You come tomorrow"
                case "आप": return "you"
                case "कल": return "yesterday"
                case "आना": return "come"
                default: return text
                }
            }
            return text
        }

        // 1. FULL_MESSAGES: en -> hi normalizes Romanized Hindi to native Devanagari practice face
        let fullHiOwner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { $0 == "aap kal aana" ? "hi-Latn" : nil },
            nativeTranslation: translator)
        await fullHiOwner.configure(pair: TranslationPair(source: "en", target: "hi"), mode: .fullMessages)
        let fullHiId = fullHiOwner.identity(messageID: UUID().uuidString, text: "aap kal aana")
        let fullHiResult = await fullHiOwner.translatedMessage(for: fullHiId)
        let fullHi = try XCTUnwrap(fullHiResult)
        XCTAssertEqual(fullHi.practiceText, "आप कल आना")
        XCTAssertEqual(fullHi.meaningText, "You come tomorrow")
        XCTAssertEqual(fullHi.practiceReading, "āp kal ānā")

        // 2. FULL_MESSAGES: hi -> en translates normalized Devanagari to English & passes Gate 4
        let fullEnOwner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { $0 == "aap kal aana" ? "hi-Latn" : nil },
            nativeTranslation: translator)
        await fullEnOwner.configure(pair: TranslationPair(source: "hi", target: "en"), mode: .fullMessages)
        let fullEnId = fullEnOwner.identity(messageID: UUID().uuidString, text: "aap kal aana")
        let fullEnResult = await fullEnOwner.translatedMessage(for: fullEnId)
        let fullEn = try XCTUnwrap(fullEnResult)
        XCTAssertEqual(fullEn.practiceText, "You come tomorrow")
        XCTAssertEqual(fullEn.original, "aap kal aana")

        // 3. NEW_WORD: hi -> en introduces ONLY native-script keys and skips polysemous 'कल'
        let incOwner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { $0 == "aap kal aana" ? "hi-Latn" : nil },
            nativeTranslation: translator)
        await incOwner.configure(pair: TranslationPair(source: "hi", target: "en"), mode: .incremental)
        let incId = incOwner.identity(messageID: UUID().uuidString, text: "aap kal aana")
        let incResult = await incOwner.translatedMessage(for: incId)
        let inc = try XCTUnwrap(incResult)
        XCTAssertEqual(inc.words?.count, 1)
        XCTAssertNil(try incOwner.introducedWords.word(source: "hi", target: "en", key: "aana"))
        XCTAssertNil(try incOwner.introducedWords.word(source: "hi", target: "en", key: "aap"))
        XCTAssertNil(try incOwner.introducedWords.word(source: "hi", target: "en", key: "kal"))
        XCTAssertNil(try incOwner.introducedWords.word(source: "id", target: "en", key: "aap"))
        XCTAssertNil(try incOwner.introducedWords.word(source: "hi", target: "en", key: "कल"))
        let aap = try incOwner.introducedWords.word(source: "hi", target: "en", key: "आप")
        let aana = try incOwner.introducedWords.word(source: "hi", target: "en", key: "आना")
        XCTAssertTrue(aap != nil || aana != nil)

        // 4. Tier 2-4 Arabizi cleanly abstains (0 words introduced)
        let arId = incOwner.identity(messageID: UUID().uuidString, text: "mar7aba 7abibi kifak")
        let arResult = await incOwner.translatedMessage(for: arId)
        let ar = try XCTUnwrap(arResult)
        XCTAssertEqual(ar.practiceText, "mar7aba 7abibi kifak")
        XCTAssertTrue(ar.words?.isEmpty == true)
    }

    func testUnvocalizedArabicProducesPhoneticGuideInIncrementalIntroduction() async throws {
        let owner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in text == "hello" ? "مرحبا" : text })
        await owner.configure(pair: TranslationPair(source: "en", target: "ar"), mode: .incremental)
        let id = owner.identity(messageID: UUID().uuidString, text: "hello")
        let rawResult = await owner.translatedMessage(for: id)
        let result = try XCTUnwrap(rawResult)
        XCTAssertEqual(result.practiceText, "مرحبا")
        XCTAssertEqual(result.practiceReading, "marḥaban")
        XCTAssertEqual(result.readingState?.status, .available)
        XCTAssertEqual(result.words?.first?.target, "مرحبا")
        XCTAssertEqual(result.words?.first?.reading, "marḥaban")
    }

    private func makeVault() throws -> MessageVault {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(
            "romanized-audit-" + UUID().uuidString)
        let vault = try MessageVault(account: account, directory: root)
        addTeardownBlock {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        return vault
    }

    func testRomanizedIncrementalTransientFailuresDoNotCommitEmptyPlan() async throws {
        let vault = try makeVault()
        var injectedError: Error?
        let owner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { $0 == "aap kal aana" ? "hi-Latn" : nil },
            nativeTranslation: { text, pair in
                if let injectedError { throw injectedError }
                if pair.source == "hi" && pair.target == "en" {
                    switch text {
                    case "आप कल आना": return "You come tomorrow"
                    case "आप": return "you"
                    case "कल": return "yesterday"
                    case "आना": return "come"
                    default: return text
                    }
                }
                return text
            })
        defer { owner.close() }
        await owner.configure(pair: TranslationPair(source: "hi", target: "en"), mode: .incremental)
        owner.attachCache(vault)

        let cases: [(Error, ConversationImmersion.Phase?)] = [
            (ConversationImmersion.ProviderError.timedOut, .timedOut),
            (ConversationImmersion.ProviderError.modelNotReady, .needsDownload),
            (ConversationImmersion.ProviderError.unsupported, .unsupported),
            (CancellationError(), nil)
        ]
        for (index, entry) in cases.enumerated() {
            injectedError = entry.0
            let id = owner.identity(messageID: "transient-\(index)", text: "aap kal aana")
            let result = await owner.translatedMessage(for: id)
            XCTAssertNil(result)
            if let expectedPhase = entry.1 {
                XCTAssertEqual(owner.phase(for: id), expectedPhase)
            }
            XCTAssertNil(try owner.savedPlan(id))
            XCTAssertTrue(try vault.transaction { try vault.ids("message-word-plan") }.isEmpty)
        }

        // Retrying the timed-out message after transient recovery commits a real word plan.
        injectedError = nil
        let timedOutID = owner.identity(messageID: "transient-0", text: "aap kal aana")
        owner.retry(timedOutID)
        let recovered = await owner.translatedMessage(for: timedOutID)
        let value = try XCTUnwrap(recovered)
        XCTAssertEqual(value.words?.count, 1)
        let committedPlan = try XCTUnwrap(owner.savedPlan(timedOutID))
        XCTAssertEqual(committedPlan.spans.count, 1)
    }

    func testForgetClearsInputLanguagesRetryExhaustionAndTranslationsWithoutPhases() async throws {
        let vault = try makeVault()
        let owner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { _, _ in "Hola" })
        defer { owner.close() }
        await owner.configure(pair: TranslationPair(source: "en", target: "es"), mode: .fullMessages)
        owner.attachCache(vault)

        let msgID = "forget-target"
        owner.selectInputLanguage("en", for: msgID)
        let id = owner.identity(messageID: msgID, text: "Hello")
        let translated = await owner.translatedMessage(for: id)
        XCTAssertNotNil(translated)
        owner.foregroundRetryExhausted.insert(id)
        owner.phases.removeValue(forKey: id)
        XCTAssertNotNil(owner.translations[id])
        XCTAssertEqual(owner.inputLanguages[msgID], "en")
        XCTAssertFalse(owner.loadedInputLanguageKeys.isEmpty)

        try owner.forget(messageIDs: [msgID])
        XCTAssertNil(owner.translations[id])
        XCTAssertNil(owner.inputLanguages[msgID])
        XCTAssertTrue(owner.loadedInputLanguageKeys.isEmpty)
        XCTAssertFalse(owner.foregroundRetryExhausted.contains(id))
    }

    func testFullMessagesAndDiskCacheHitBypassProgressionTail() async throws {
        let vault = try makeVault()
        let seeder = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in nil })
        await seeder.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        seeder.attachCache(vault)
        let seedID = seeder.identity(messageID: "cached-msg", text: "Cached sentence")
        let seedTask = Task { await seeder.translatedMessage(for: seedID) }
        let seedDeadline = ContinuousClock.now.advanced(by: .seconds(2))
        while seeder.request == nil && ContinuousClock.now < seedDeadline { await Task.yield() }
        await seeder.finish(try XCTUnwrap(seeder.request), translation: "Frase guardada")
        _ = await seedTask.value
        seeder.close()

        let owner = ConversationImmersion(modelStatus: { _ in .installed }, identify: { _ in nil })
        defer { owner.close() }
        await owner.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        owner.attachCache(vault)

        let slowID = owner.identity(messageID: "slow-1", text: "First message")
        let slowTask = Task { await owner.translatedMessage(for: slowID) }
        let slowDeadline = ContinuousClock.now.advanced(by: .seconds(2))
        while owner.request == nil && ContinuousClock.now < slowDeadline { await Task.yield() }
        let slowReq = try XCTUnwrap(owner.request)
        XCTAssertEqual(slowReq.text, "First message")

        let lowID = owner.identity(messageID: "low-2", text: "Low priority message")
        let lowTask = Task { await owner.translatedMessage(for: lowID) }
        let lowDeadline = ContinuousClock.now.advanced(by: .seconds(2))
        while owner.pending.isEmpty && ContinuousClock.now < lowDeadline { await Task.yield() }
        XCTAssertEqual(owner.pending.first?.text, "Low priority message")

        // Disk cache hit resolves immediately while slow-1 is still in flight.
        let cachedID = owner.identity(messageID: "cached-msg", text: "Cached sentence")
        let cachedValue = await owner.translatedMessage(for: cachedID)
        XCTAssertEqual(cachedValue?.practiceText, "Frase guardada")
        XCTAssertTrue(owner.lastOutcome?.cacheHit == true)

        // Visible high-priority .fullMessages work jumps ahead of low-priority queue items.
        let visibleID = owner.identity(messageID: "vis-3", text: "Visible urgent message")
        owner.retainVisible(visibleID)
        let visibleTask = Task { await owner.translatedMessage(for: visibleID) }
        let visDeadline = ContinuousClock.now.advanced(by: .seconds(2))
        while owner.pending.count < 2 && ContinuousClock.now < visDeadline { await Task.yield() }
        XCTAssertEqual(owner.pending.first?.text, "Visible urgent message")

        await owner.finish(slowReq, translation: "Primer mensaje")
        let nextReq = try XCTUnwrap(owner.request)
        XCTAssertEqual(nextReq.text, "Visible urgent message")
        await owner.finish(nextReq, translation: "Mensaje urgente")
        let lastReq = try XCTUnwrap(owner.request)
        XCTAssertEqual(lastReq.text, "Low priority message")
        await owner.finish(lastReq, translation: "Mensaje lento")

        let slowResult = await slowTask.value
        let visibleResult = await visibleTask.value
        let lowResult = await lowTask.value
        XCTAssertEqual(slowResult?.practiceText, "Primer mensaje")
        XCTAssertEqual(visibleResult?.practiceText, "Mensaje urgente")
        XCTAssertEqual(lowResult?.practiceText, "Mensaje lento")
        owner.releaseVisible(visibleID)
    }

    func testLocalPhotoVisionEvictsPurgedIDsByLRUAndHandlesMemoryWarning() async {
        let store = PhotoVisionStore()
        let vision = LocalPhotoVision(store: store)
        for index in 0..<512 {
            await vision.cancelAndPurge(attachmentIDs: ["att-\(index)"])
        }
        let initialCount = await vision.purgedCount()
        XCTAssertEqual(initialCount, 512)
        let oldestBefore = await vision.isPurged("att-0")
        XCTAssertTrue(oldestBefore)

        // Adding a 513th tombstone evicts only the oldest entry rather than wiping all 512.
        await vision.cancelAndPurge(attachmentIDs: ["att-512"])
        let countAfter = await vision.purgedCount()
        XCTAssertEqual(countAfter, 512)
        let oldestAfter = await vision.isPurged("att-0")
        let secondAfter = await vision.isPurged("att-1")
        let newestAfter = await vision.isPurged("att-512")
        XCTAssertFalse(oldestAfter)
        XCTAssertTrue(secondAfter)
        XCTAssertTrue(newestAfter)

        if store.loadBundledWordPacks() != nil {
            XCTAssertTrue(store.hasCachedWordPacks)
        }
        await vision.handleMemoryWarning()
        XCTAssertFalse(store.hasCachedWordPacks)
    }
}
