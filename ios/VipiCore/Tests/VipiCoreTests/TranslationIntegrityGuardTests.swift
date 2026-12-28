import Foundation
import XCTest
@testable import VipiCore

final class TranslationIntegrityGuardTests: XCTestCase {
    func testNonLatinScriptCoverageIncludesSerbianMalayalamAndUyghur() {
        // Serbian (Cyrillic)
        XCTAssertTrue(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "Кафа сутра?",
                inputLanguage: "hi",
                targetLanguage: "sr"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "kafa sutra",
                inputLanguage: "hi",
                targetLanguage: "sr"))

        // Malayalam
        XCTAssertTrue(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "നാളെ കാപ്പി കുടിക്കാമോ?",
                inputLanguage: "hi",
                targetLanguage: "ml"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "naale kaappi",
                inputLanguage: "hi",
                targetLanguage: "ml"))

        // Uyghur (Arabic script)
        XCTAssertTrue(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "ئەتە قەھۋە ئىچەمدۇق؟",
                inputLanguage: "hi",
                targetLanguage: "ug"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "ete qehwe",
                inputLanguage: "hi",
                targetLanguage: "ug"))
    }

    func testCanonicalAsciiRejectsLatinCopyThroughWithoutConflatingNonAscii() {
        // Case/punctuation-only ASCII copy-through must be rejected
        XCTAssertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "aap kal aana",
                normalizedNative: "आप कल आना",
                practiceText: "Aap, kal aana!",
                inputLanguage: "hi",
                targetLanguage: "en"))
        // Distinct accented Latin translation is not falsely equal to ASCII input
        XCTAssertTrue(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "cafe",
                normalizedNative: "कैफ़े",
                practiceText: "café",
                inputLanguage: "hi",
                targetLanguage: "fr"))
        // Output still in source native script is rejected
        XCTAssertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                rawOriginal: "privet",
                normalizedNative: "привет",
                practiceText: "привет",
                inputLanguage: "ru",
                targetLanguage: "en"))
    }

    func testContextAttestationEnforcesWordBoundariesForShortWords() {
        // Short words must never match inside unrelated longer words
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "car",
                fullSentenceTranslation: "I am scared",
                targetLanguage: "en"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "car",
                fullSentenceTranslation: "That is a deep scar",
                targetLanguage: "en"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "car",
                fullSentenceTranslation: "Push the cart",
                targetLanguage: "en"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "or",
                fullSentenceTranslation: "Come tomorrow",
                targetLanguage: "en"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "at",
                fullSentenceTranslation: "The cat sat",
                targetLanguage: "en"))

        // True word-boundary matches succeed, even after a non-boundary decoy earlier in the sentence
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "car",
                fullSentenceTranslation: "My car is red",
                targetLanguage: "en"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "car",
                fullSentenceTranslation: "I am scared of that car.",
                targetLanguage: "en"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "or",
                fullSentenceTranslation: "Tea or coffee?",
                targetLanguage: "en"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "good morning",
                fullSentenceTranslation: "Say good morning!",
                targetLanguage: "en"))
    }

    func testContextAttestationFourCharStemAndInflectionEdgeCases() {
        // 4-char words must require all 4 characters as stem (not 3-char false prefixes)
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "book",
                fullSentenceTranslation: "The boot is black",
                targetLanguage: "en"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "come",
                fullSentenceTranslation: "My company is hiring",
                targetLanguage: "en"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "casa",
                fullSentenceTranslation: "En este caso",
                targetLanguage: "es"))
        // 4-char words still attest genuine suffix inflections within length budget
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "book",
                fullSentenceTranslation: "I read two books",
                targetLanguage: "en"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "book",
                fullSentenceTranslation: "She booked a room",
                targetLanguage: "en"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "casa",
                fullSentenceTranslation: "Las casas son grandes",
                targetLanguage: "es"))
        // Overly long compound (> 4 chars longer) is rejected
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "book",
                fullSentenceTranslation: "The bookkeeper arrived",
                targetLanguage: "en"))

        // 5+ char words continue to allow inflected stems
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "habla",
                fullSentenceTranslation: "Queremos hablar mañana",
                targetLanguage: "es"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "manger",
                fullSentenceTranslation: "Nous mangeons ensemble",
                targetLanguage: "fr"))
    }

    func testContextAttestationHandlesUnspacedScriptsAndKoreanParticles() {
        // Japanese, Chinese, Thai have no inter-word spaces
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "明日",
                fullSentenceTranslation: "明日来てください",
                targetLanguage: "ja"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "明天",
                fullSentenceTranslation: "你明天来吗",
                targetLanguage: "zh"))
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "พรุ่งนี้",
                fullSentenceTranslation: "พรุ่งนี้มาไหม",
                targetLanguage: "th"))

        // Korean nouns attach particles as suffixes, not prefixes
        XCTAssertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "학교",
                fullSentenceTranslation: "학교에 가요",
                targetLanguage: "ko"))
        XCTAssertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                isolatedWordTranslation: "학교",
                fullSentenceTranslation: "대학교에 가요",
                targetLanguage: "ko"))
    }

    func testStripEdgeSentencePunctuationForShallowWords() {
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("טוב."), "טוב")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("  טוב.  "), "טוב")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("nzuri,"), "nzuri")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("kesho!"), "kesho")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("kwenda?"), "kwenda")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("نعم؟"), "نعم")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("صباح،"), "صباح")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("مرحبا؛"), "مرحبا")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("明日。"), "明日")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("你好！"), "你好")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("什么？"), "什么")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation(".Good;"), "Good")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation(":coffee:"), "coffee")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("l'eau"), "l'eau")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("don't"), "don't")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("..."), "...")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation("   "), "")
        XCTAssertEqual(TranslationIntegrityGuard.stripEdgeSentencePunctuation(""), "")
    }

    func testMatchSourceCasingPreservesMidSentenceAndSpecialCases() {
        // Mid-sentence lowercase source converts standalone Title-Cased ML translations to lowercase
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "tomorrow", translation: "Mañana", targetLanguage: "es"),
            "mañana")
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "umbrella", translation: "Paraguas", targetLanguage: "es"),
            "paraguas")
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "live", translation: "En vivo", targetLanguage: "es"),
            "en vivo")
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "test", translation: "Prueba", targetLanguage: "es"),
            "prueba")
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "background", translation: "Fondo", targetLanguage: "es"),
            "fondo")
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "message", translation: "Mensaje", targetLanguage: "es"),
            "mensaje")

        // Single-letter English pronoun "I" never capitalizes mid-sentence non-English equivalents
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "I", translation: "yo", targetLanguage: "es"),
            "yo")
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "I", translation: "je", targetLanguage: "fr"),
            "je")

        // Sentence-start capitalized source capitalizes lowercase translation
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "Tomorrow", translation: "mañana", targetLanguage: "es"),
            "Mañana")

        // ALL-CAPS source uppercases translation
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "TOMORROW", translation: "Mañana", targetLanguage: "es"),
            "MAÑANA")

        // German capitalized nouns stay capitalized when source is lowercase
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "coffee", translation: "Kaffee", targetLanguage: "de"),
            "Kaffee")

        // Acronyms stay uppercase
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "api", translation: "API", targetLanguage: "es"),
            "API")

        // Non-cased scripts stay untouched
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "tomorrow", translation: "غدا", targetLanguage: "ar"),
            "غدا")
        XCTAssertEqual(
            TranslationIntegrityGuard.matchSourceCasing(
                source: "tomorrow", translation: "明日", targetLanguage: "ja"),
            "明日")
    }
}
