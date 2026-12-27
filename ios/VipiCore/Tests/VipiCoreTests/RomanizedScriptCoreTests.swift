import Foundation
import XCTest
@testable import VipiCore

final class RomanizedScriptCoreTests: XCTestCase {
    func testShieldDetectsTier1AndVetoLanguagesWithoutFalsePositives() {
        // Explicit ML Kit -Latn tags preserved without stripping
        let explicit = RomanizedScriptShield.assess("aap kal aana", rawHypotheses: [("hi-Latn", 0.91)])
        XCTAssertEqual(explicit?.language, "hi")
        XCTAssertEqual(explicit?.tier, .tier1Indic)
        XCTAssertTrue(explicit?.fromExplicitTag == true)

        // Pure offline shield (catches iOS NLLanguageRecognizer 'id' misroutes!)
        let hinglish1 = RomanizedScriptShield.assess("main to us par bharosa karta hoon")
        XCTAssertEqual(hinglish1?.language, "hi")
        XCTAssertEqual(hinglish1?.tier, .tier1Indic)

        let hinglish2 = RomanizedScriptShield.assess("kal office meeting cancel ho gayi")
        XCTAssertEqual(hinglish2?.language, "hi")
        XCTAssertEqual(hinglish2?.tier, .tier1Indic)

        let urdu = RomanizedScriptShield.assess("salam aap kaise hain")
        XCTAssertEqual(urdu?.language, "ur")
        XCTAssertEqual(urdu?.tier, .tier1Indic)

        let russian = RomanizedScriptShield.assess("privet, ty zavtra pridesh?")
        XCTAssertEqual(russian?.language, "ru")
        XCTAssertEqual(russian?.tier, .tier1Slavic)

        let greeklish = RomanizedScriptShield.assess("kalimera, 8a er8eis avrio?")
        XCTAssertEqual(greeklish?.language, "el")
        XCTAssertEqual(greeklish?.tier, .tier1Greek)

        // Tier 2/3/4 Veto-Only
        XCTAssertEqual(RomanizedScriptShield.assess("mar7aba 7abibi kifak")?.tier, .vetoOnly)
        XCTAssertEqual(RomanizedScriptShield.assess("konnichiwa genki desuka")?.tier, .vetoOnly)
        XCTAssertEqual(RomanizedScriptShield.assess("nihao mingtian zenme")?.tier, .vetoOnly)
        XCTAssertEqual(RomanizedScriptShield.assess("annyeonghaseyo gamsahamnida")?.tier, .vetoOnly)

        // 0% False positives on real Latin-script languages (especially Indonesian!)
        let cleanLatin = [
            "saya mau makan nasi goreng di rumah",
            "terima kasih banyak ya selamat pagi",
            "we can meet at the office tomorrow",
            "hola amigo como estas hoy",
            "bonjour comment allez vous demain",
            "habari za asubuhi rafiki yangu",
            "hallo guten morgen danke bitte",
            "आप कल आना",
            "Привет, ты завтра придёшь?"
        ]
        for sentence in cleanLatin {
            XCTAssertNil(RomanizedScriptShield.assess(sentence), "False positive on: \(sentence)")
        }
    }

    func testIndoAryanSchwaDeletionRemovesZombieSchwasWithExactAlignment() {
        let hi1 = IndoAryanReadings.resolve("आप कल आना", language: "hi")
        XCTAssertEqual(hi1.reading, "āp kal ānā")
        XCTAssertEqual(hi1.pieces.map(\.source).joined(), "आप कल आना")

        let hi2 = IndoAryanReadings.resolve("कल ऑफिस मीटिंग कैंसल हो गई", language: "hi")
        XCTAssertTrue(hi2.reading.hasPrefix("kal "), hi2.reading)
        XCTAssertFalse(hi2.reading.contains("kala"), hi2.reading)

        let hi3 = IndoAryanReadings.resolve("मित्र पुस्तक नमस्ते धन्यवाद", language: "hi")
        XCTAssertEqual(hi3.reading, "mitra pustak namaste dhanyavād")

        let gu = IndoAryanReadings.resolve("નમસ્તે તમે કેમ છો", language: "gu")
        XCTAssertEqual(gu.reading, "namaste tame kem cho")
    }

    func testArabicVocalizationGuardPreventsConsonantSoup() {
        XCTAssertTrue(RomanizedScriptShield.isArabicVocalized("غدًا"))
        XCTAssertTrue(RomanizedScriptShield.isArabicVocalized("عَرَبِيّ"))
        XCTAssertTrue(RomanizedScriptShield.isArabicVocalized("أَيْنَ مَحَطَّةُ الْقِطَارِ الْجَدِيدَةُ؟"))
        XCTAssertFalse(RomanizedScriptShield.isArabicVocalized("عربي"))
        XCTAssertFalse(RomanizedScriptShield.isArabicVocalized("مرحبا كيف حالك"))
        XCTAssertFalse(RomanizedScriptShield.isArabicVocalized("أين محطة القطار الجديدة؟"))
        XCTAssertTrue(RomanizedScriptShield.isArabicVocalized("hello 123"))
    }

    func testSlavicAndGreeklishNormalizerWithRealBundledLexicon() throws {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let lexURL = repoRoot.appendingPathComponent("data/scriptcore/slavic-greek-lexicon.tsv.gz")
        let data = try Data(contentsOf: lexURL)
        let normalizer = try XCTUnwrap(SlavicGreekNormalizer.load(gzipData: data))

        let ru = try XCTUnwrap(normalizer.normalizeSentence("privet, ty zavtra pridesh?", language: "ru"))
        XCTAssertTrue(
            ["привет, ты завтра придешь?", "привет, ты завтра придёшь?"].contains(ru.normalizedText), ru.normalizedText)

        let el = try XCTUnwrap(normalizer.normalizeSentence("kalimera, 8a er8eis avrio?", language: "el"))
        XCTAssertEqual(el.normalizedText, "καλημέρα, θα έρθεις αύριο?")

        let uk = try XCTUnwrap(normalizer.normalizeSentence("pryvit, yak spravy?", language: "uk"))
        XCTAssertEqual(uk.normalizedText, "привіт, як справи?")

        let bg = try XCTUnwrap(normalizer.normalizeSentence("zdravei, kak si dnes?", language: "bg"))
        XCTAssertEqual(bg.normalizedText, "здравей, как си днес?")

        // OOV abstention
        XCTAssertNil(normalizer.normalizeSentence("privet xyzqwerty", language: "ru"))
    }

    func testTranslationIntegrityGuards() {
        XCTAssertTrue(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "Come tomorrow",
                inputLanguage: "hi",
                targetLanguage: "en"))
        // Copy-through rejected
        XCTAssertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "aap kal aana",
                inputLanguage: "hi",
                targetLanguage: "en"))
        // Latin copy-through into non-Latin target rejected
        XCTAssertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "aap kal aana",
                inputLanguage: "hi",
                targetLanguage: "ja"))
        // Gate 3 contextual attestation
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "come",
                fullSentenceTranslation: "You come tomorrow",
                targetLanguage: "en"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "yesterday",
                fullSentenceTranslation: "Come tomorrow",
                targetLanguage: "en"))
        // Native shallow-mode Gate 3 echo-guard and polysemy rejection
        XCTAssertFalse(
            TranslationIntegrityGuard.shouldEnforceContextAttestation(
                sourceSentence: "Hello world",
                fullSentenceTranslation: nil))
        XCTAssertFalse(
            TranslationIntegrityGuard.shouldEnforceContextAttestation(
                sourceSentence: "Hello world",
                fullSentenceTranslation: "   "))
        XCTAssertFalse(
            TranslationIntegrityGuard.shouldEnforceContextAttestation(
                sourceSentence: "Hello world",
                fullSentenceTranslation: "hello world"))
        XCTAssertTrue(
            TranslationIntegrityGuard.shouldEnforceContextAttestation(
                sourceSentence: "I need to make the prompt more obvious",
                fullSentenceTranslation: "Je dois rendre l'invite plus évidente"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "rapide",
                fullSentenceTranslation: "Je dois rendre l'invite plus évidente",
                targetLanguage: "fr"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "invite",
                fullSentenceTranslation: "Je dois rendre l'invite plus évidente",
                targetLanguage: "fr"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "évident",
                fullSentenceTranslation: "Je dois rendre l'invite plus évidente",
                targetLanguage: "fr"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "banco",
                fullSentenceTranslation: "Caminamos por la orilla del río",
                targetLanguage: "es"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "orilla",
                fullSentenceTranslation: "Caminamos por la orilla del río",
                targetLanguage: "es"))
    }

    func testAssessStripsProtectedTokensInLinearTimeOnLongInputs() {
        let longPlain = String(repeating: "a", count: 32_768)
        let start = ContinuousClock.now
        XCTAssertNil(RomanizedScriptShield.assess(longPlain))
        XCTAssertNil(RomanizedScriptShield.assess(longPlain + "@"))
        XCTAssertNil(RomanizedScriptShield.assess(longPlain + "@example.com"))
        let elapsed = ContinuousClock.now - start
        XCTAssertLessThan(elapsed, .seconds(1), "Protected-token stripping must remain linear on 32KB inputs")
        XCTAssertNil(RomanizedScriptShield.assess("namaste@example.com"))
        XCTAssertNil(RomanizedScriptShield.assess("@namaste #shukran https://example.com/privet `spasibo`"))
    }
}
