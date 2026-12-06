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

    func testUnvocalizedArabicDoesNotFailIncrementalIntroduction() async throws {
        let owner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in text == "hello" ? "مرحبا" : text })
        await owner.configure(pair: TranslationPair(source: "en", target: "ar"), mode: .incremental)
        let id = owner.identity(messageID: UUID().uuidString, text: "hello")
        let rawResult = await owner.translatedMessage(for: id)
        let result = try XCTUnwrap(rawResult)
        XCTAssertEqual(result.practiceText, "مرحبا")
        XCTAssertNil(result.practiceReading)
        XCTAssertEqual(result.words?.first?.target, "مرحبا")
        XCTAssertNil(result.words?.first?.reading)
    }
}
