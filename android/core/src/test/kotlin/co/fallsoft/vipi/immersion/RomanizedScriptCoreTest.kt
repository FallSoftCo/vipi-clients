package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.readings.IndoAryanReadings
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class RomanizedScriptCoreTest {
    @Test
    fun shieldDetectsTier1AndVetoWithoutFalsePositives() {
        val explicit = RomanizedScriptShield.assess("aap kal aana", listOf("hi-Latn" to 0.91f))
        assertEquals("hi", explicit?.language)
        assertEquals(RomanizedTier.TIER1_INDIC, explicit?.tier)
        assertEquals(true, explicit?.fromExplicitTag)

        assertEquals(
            "hi",
            RomanizedScriptShield.assess("main to us par bharosa karta hoon")?.language,
        )
        assertEquals(
            "hi",
            RomanizedScriptShield.assess("kal office meeting cancel ho gayi")?.language,
        )
        assertEquals("ur", RomanizedScriptShield.assess("salam aap kaise hain")?.language)
        assertEquals("ru", RomanizedScriptShield.assess("privet, ty zavtra pridesh?")?.language)
        assertEquals("el", RomanizedScriptShield.assess("kalimera, 8a er8eis avrio?")?.language)

        assertEquals(
            RomanizedTier.VETO_ONLY,
            RomanizedScriptShield.assess("mar7aba 7abibi kifak")?.tier,
        )
        assertEquals(
            RomanizedTier.VETO_ONLY,
            RomanizedScriptShield.assess("konnichiwa genki desuka")?.tier,
        )
        assertEquals(
            RomanizedTier.VETO_ONLY,
            RomanizedScriptShield.assess("nihao mingtian zenme")?.tier,
        )
        assertEquals(
            RomanizedTier.VETO_ONLY,
            RomanizedScriptShield.assess("annyeonghaseyo gamsahamnida")?.tier,
        )

        for (clean in
            listOf(
                "saya mau makan nasi goreng di rumah",
                "terima kasih banyak ya selamat pagi",
                "we can meet at the office tomorrow",
                "hola amigo como estas hoy",
                "bonjour comment allez vous demain",
                "habari za asubuhi rafiki yangu",
                "hallo guten morgen danke bitte",
                "आप कल आना",
                "Привет, ты завтра придёшь?",
            )) {
            assertNull("Unexpected Romanized hit on: $clean", RomanizedScriptShield.assess(clean))
        }
    }

    @Test
    fun indoAryanSchwaDeletionRemovesZombieSchwas() {
        val hi1 = IndoAryanReadings.resolve("आप कल आना", "hi")
        assertEquals("āp kal ānā", hi1.reading)
        assertEquals("आप कल आना", hi1.pieces.joinToString("") { it.source })

        val hi2 = IndoAryanReadings.resolve("मित्र पुस्तक नमस्ते धन्यवाद", "hi")
        assertEquals("mitra pustak namaste dhanyavād", hi2.reading)

        val gu = IndoAryanReadings.resolve("નમસ્તે તમે કેમ છો", "gu")
        assertEquals("namaste tame kem cho", gu.reading)
    }

    @Test
    fun arabicVocalizationGuardRejectsConsonantSoup() {
        assertTrue(RomanizedScriptShield.isArabicVocalized("غدًا"))
        assertTrue(RomanizedScriptShield.isArabicVocalized("عَرَبِيّ"))
        assertTrue(
            RomanizedScriptShield.isArabicVocalized("أَيْنَ مَحَطَّةُ الْقِطَارِ الْجَدِيدَةُ؟")
        )
        assertFalse(RomanizedScriptShield.isArabicVocalized("عربي"))
        assertFalse(RomanizedScriptShield.isArabicVocalized("مرحبا كيف حالك"))
        assertFalse(RomanizedScriptShield.isArabicVocalized("أين محطة القطار الجديدة؟"))
    }

    @Test
    fun slavicAndGreeklishNormalizerRestoresNativeScripts() {
        val lexFile =
            listOf(
                    File("data/scriptcore/slavic-greek-lexicon.tsv.gz"),
                    File("../data/scriptcore/slavic-greek-lexicon.tsv.gz"),
                    File("../../data/scriptcore/slavic-greek-lexicon.tsv.gz"),
                )
                .first { it.isFile }
        val normalizer = lexFile.inputStream().use { SlavicGreekNormalizer.loadFromGzip(it) }

        val ru = normalizer.normalizeSentence("privet, ty zavtra pridesh?", "ru")
        assertTrue(
            "Unexpected ru: ${ru?.normalizedText}",
            ru?.normalizedText in setOf("привет, ты завтра придешь?", "привет, ты завтра придёшь?"),
        )

        val el = normalizer.normalizeSentence("kalimera, 8a er8eis avrio?", "el")
        assertEquals("καλημέρα, θα έρθεις αύριο?", el?.normalizedText)

        val uk = normalizer.normalizeSentence("pryvit, yak spravy?", "uk")
        assertEquals("привіт, як справи?", uk?.normalizedText)

        val bg = normalizer.normalizeSentence("zdravei, kak si dnes?", "bg")
        assertEquals("здравей, как си днес?", bg?.normalizedText)

        assertNull(normalizer.normalizeSentence("privet xyzqwerty", "ru"))
    }

    @Test
    fun translationIntegrityGuardsEnforceGates3And4() {
        assertTrue(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                "aap kal aana",
                "आप कल आना",
                "Come tomorrow",
                "hi",
                "en",
            )
        )
        assertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                "aap kal aana",
                "आप कल आना",
                "aap kal aana",
                "hi",
                "en",
            )
        )
        assertFalse(
            TranslationIntegrityGuard.isValidRomanizedTranslation(
                "aap kal aana",
                "आप कल आना",
                "aap kal aana",
                "hi",
                "ja",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested("come", "You come tomorrow", "en")
        )
        assertFalse(
            TranslationIntegrityGuard.isContextuallyAttested("yesterday", "Come tomorrow", "en")
        )
        // Native shallow-mode Gate 3 polysemy & echo-guard checks
        assertFalse(TranslationIntegrityGuard.shouldEnforceContextAttestation("Hello world", null))
        assertFalse(TranslationIntegrityGuard.shouldEnforceContextAttestation("Hello world", "   "))
        assertFalse(
            TranslationIntegrityGuard.shouldEnforceContextAttestation("Hello world", "hello world")
        )
        assertTrue(
            TranslationIntegrityGuard.shouldEnforceContextAttestation(
                "I need to make the prompt more obvious",
                "Je dois rendre l'invite plus évidente",
            )
        )
        assertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                "rapide",
                "Je dois rendre l'invite plus évidente",
                "fr",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                "invite",
                "Je dois rendre l'invite plus évidente",
                "fr",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                "évident",
                "Je dois rendre l'invite plus évidente",
                "fr",
            )
        )
        assertFalse(
            TranslationIntegrityGuard.isContextuallyAttested(
                "banco",
                "Caminamos por la orilla del río",
                "es",
            )
        )
        assertTrue(
            TranslationIntegrityGuard.isContextuallyAttested(
                "orilla",
                "Caminamos por la orilla del río",
                "es",
            )
        )
    }
}
