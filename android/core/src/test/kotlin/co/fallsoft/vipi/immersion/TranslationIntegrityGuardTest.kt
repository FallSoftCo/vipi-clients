package co.fallsoft.vipi.immersion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationIntegrityGuardTest {
    @Test
    fun enforcesWordBoundariesForShortWordsInSpacedScripts() {
        assertFalse(TranslationIntegrityGuard.isContextuallyAttested("in", "I am going home", "en"))
        assertFalse(
            TranslationIntegrityGuard.isContextuallyAttested("car", "He was scared yesterday", "en")
        )
        assertFalse(
            TranslationIntegrityGuard.isContextuallyAttested("son", "The person arrived", "en")
        )
        assertFalse(
            TranslationIntegrityGuard.isContextuallyAttested("at", "The cat slept peacefully", "en")
        )

        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested("in", "We met in the park", "en")
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                "car",
                "My car is parked outside.",
                "en",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                "l'invite",
                "Je dois rendre l'invite plus évidente",
                "fr",
            )
        )
    }

    @Test
    fun fixesFourCharStemEdgeCaseWithoutOverMatchingThreeCharPrefixes() {
        // 4-char word must keep a full 4-char stem: matches inflections, rejects 3-char prefix
        // hits.
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested("work", "She is working today", "en")
        )
        assertFalse(
            TranslationIntegrityGuard.isContextuallyAttested("work", "Hello world today", "en")
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested("book", "Read those books", "en")
        )
        assertFalse(
            TranslationIntegrityGuard.isContextuallyAttested("book", "Wear warm boots", "en")
        )
        assertTrue(TranslationIntegrityGuard.isContextuallyAttested("come", "He comes early", "en"))
        assertFalse(
            TranslationIntegrityGuard.isContextuallyAttested("come", "The company grew", "en")
        )
    }

    @Test
    fun handlesNoSpaceScriptsKoreanParticlesAndBergamotScriptRanges() {
        // CJK / Thai no-space containment still works.
        assertTrue(TranslationIntegrityGuard.isContextuallyAttested("コーヒー", "明日コーヒーを飲みましょう", "ja"))
        assertTrue(TranslationIntegrityGuard.isContextuallyAttested("咖啡", "明天我们去喝咖啡吧", "zh"))

        // Korean left-aligned particle attachment works while rejecting mid-word substring
        // collisions.
        assertTrue(TranslationIntegrityGuard.isContextuallyAttested("커피", "오늘 커피를 마셔요", "ko"))
        assertFalse(TranslationIntegrityGuard.isContextuallyAttested("물", "친구의 선물을 샀어요", "ko"))

        // Serbian (Cyrillic), Malayalam, Uyghur (Arabic) script gates & context attestation.
        assertTrue(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                "dobro jutro",
                "добро јутро",
                "Добро јутро",
                "ru",
                "sr",
            )
        )
        assertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                "dobro jutro",
                "добро јутро",
                "dobro jutro",
                "ru",
                "sr",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                "kal aana",
                "कल आना",
                "നാളെ വരൂ",
                "hi",
                "ml",
            )
        )
        assertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                "kal aana",
                "कल आना",
                "kal aana",
                "hi",
                "ml",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                "kal aana",
                "कल आना",
                "ئەتە كېلىڭ",
                "hi",
                "ug",
            )
        )
        assertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                "kal aana",
                "कल आना",
                "kal aana",
                "hi",
                "ug",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                "മലയാളം",
                "ഞാൻ മലയാളം പഠിക്കുന്നു",
                "ml",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                "قەھۋە",
                "ئەتە قەھۋە ئىچەمدۇق؟",
                "ug",
            )
        )
        // Non-English 4-char inflected nouns (e.g. Serbian `кафа -> кафу`) now attest cleanly
        // via 3-scalar stem tolerance while English `work` vs `world` remains strict.
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                "кафа",
                "Пијемо кафу сутра",
                "sr",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                "сутра",
                "Пијемо кафу сутра",
                "sr",
            )
        )
    }
}
