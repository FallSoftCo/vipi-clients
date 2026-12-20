package co.fallsoft.vipi

import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.RomanizedNormalizer
import co.fallsoft.vipi.immersion.RomanizedScriptShield
import co.fallsoft.vipi.immersion.RomanizedTier
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import co.fallsoft.vipi.readings.FullMessageReadings
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * Hardware-verified tests for local offline Romanized (`-Latn`) normalization (IndicXlit INT8 ONNX
 * + Slavic/Greeklish WFST), Indo-Aryan schwa deletion, unvocalized Arabic abstention, and
 *   native-script-only `IntroducedWords` progression on real Android arm64 hardware.
 */
class RomanizedLocalTranslationDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun erase(vault: MessageVault, account: UUID) {
        vault.close()
        vault.file.parentFile?.deleteRecursively()
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
            deleteEntry("co.fallsoft.vipi.messages.$account")
        }
    }

    @Test
    fun indicXlitOnnxAndSlavicGreekNormalizersRunOfflineOnHardware() {
        val normalizer = RomanizedNormalizer.shared(context)

        val hi1 =
            normalizer.normalize(
                "aap kal aana",
                requireNotNull(RomanizedScriptShield.assess("aap kal aana")),
            )
        assertEquals("आप कल आना", hi1?.normalizedText)

        val hi2 =
            normalizer.normalize(
                "main to us par bharosa karta hoon",
                requireNotNull(RomanizedScriptShield.assess("main to us par bharosa karta hoon")),
            )
        assertEquals("मैं तो उस पर भरोसा करता हूँ", hi2?.normalizedText)

        val hi3 =
            normalizer.normalize(
                "ghar mein sab theek hai",
                requireNotNull(RomanizedScriptShield.assess("ghar mein sab theek hai")),
            )
        assertEquals("घर में सब ठीक है", hi3?.normalizedText)

        val hi4 =
            normalizer.normalize(
                "kal office meeting cancel ho gayi",
                requireNotNull(RomanizedScriptShield.assess("kal office meeting cancel ho gayi")),
            )
        assertNotNull(hi4)
        assertTrue(hi4!!.normalizedText.startsWith("कल ") && hi4.normalizedText.contains("ऑफिस"))

        val ur =
            normalizer.normalize(
                "salam aap kaise hain",
                requireNotNull(RomanizedScriptShield.assess("salam aap kaise hain")),
            )
        assertEquals("سلام آپ کیسے ہیں", ur?.normalizedText)

        val ru =
            normalizer.normalize(
                "privet, ty zavtra pridesh?",
                requireNotNull(RomanizedScriptShield.assess("privet, ty zavtra pridesh?")),
            )
        assertTrue(
            "Unexpected Russian: ${ru?.normalizedText}",
            ru?.normalizedText in setOf("привет, ты завтра придешь?", "привет, ты завтра придёшь?"),
        )

        val el =
            normalizer.normalize(
                "kalimera, 8a er8eis avrio?",
                requireNotNull(RomanizedScriptShield.assess("kalimera, 8a er8eis avrio?")),
            )
        assertEquals("καλημέρα, θα έρθεις αύριο?", el?.normalizedText)

        // OOV & Tier 2-4 Pedagogical Abstention
        val oovAssessment =
            RomanizedScriptShield.assess("xyzqwerty blorp", listOf("hi-Latn" to 0.9f))
        assertNotNull(oovAssessment)
        assertNull(normalizer.normalize("xyzqwerty blorp", oovAssessment!!))

        val arAssessment = RomanizedScriptShield.assess("mar7aba 7abibi kifak")
        assertEquals(RomanizedTier.VETO_ONLY, arAssessment?.tier)
        assertNull(normalizer.normalize("mar7aba 7abibi kifak", arAssessment!!))
    }

    @Test
    fun indoAryanSchwaDeletionAndArabicHarakatGuardEnforced() {
        val hi = FullMessageReadings.read(context, "आप कल आना", "hi")
        assertEquals(FullMessageReadingStatus.AVAILABLE, hi.status)
        assertEquals("āp kal ānā", hi.text)

        assertTrue(
            "Bundled Arabic lexicon must load on device (>= 20k entries)",
            FullMessageReadings.arabicReadings(context).entryCount >= 20_000,
        )

        val arUnvocalized = FullMessageReadings.read(context, "مرحبا كيف حالك", "ar")
        assertEquals(FullMessageReadingStatus.AVAILABLE, arUnvocalized.status)
        assertEquals("marḥaban kayfa ḥāluk", arUnvocalized.text)

        val arSentence = FullMessageReadings.read(context, "أين محطة القطار الجديدة؟", "ar")
        assertEquals(FullMessageReadingStatus.AVAILABLE, arSentence.status)
        assertEquals("ayna maḥaṭṭa al-qiṭār al-jadīda?", arSentence.text)

        val arVocalized = FullMessageReadings.read(context, "غدًا", "ar")
        assertEquals(FullMessageReadingStatus.AVAILABLE, arVocalized.status)
        assertEquals("ghadan", arVocalized.text)
    }

    @Test
    fun fullAndIncrementalPipelinesTranslateRomanizedWithoutPoisoningVocabulary(): Unit =
        runBlocking {
            val account = UUID.randomUUID()
            val vault = MessageVault(context, account)
            val fakeTranslator =
                object : LanguageTranslation {
                    override suspend fun prepare(
                        source: String,
                        target: String,
                        cellularAllowed: Boolean,
                    ) = Unit

                    override suspend fun isReady(source: String, target: String): Boolean = true

                    override suspend fun translate(
                        text: String,
                        source: String,
                        target: String,
                    ): String =
                        when (source to target) {
                            "hi" to "en" ->
                                when (text) {
                                    "आप कल आना" -> "You come tomorrow"
                                    "आप" -> "you"
                                    "कल" -> "yesterday"
                                    "आना" -> "come"
                                    else -> text
                                }
                            else -> text
                        }

                    override fun close() = Unit
                }
            val fakeLang =
                object : MessageTranslationLanguage {
                    override suspend fun identify(text: String): String? = null

                    override suspend fun identifyPossibleRaw(
                        text: String
                    ): List<Pair<String, Float>> =
                        if (text == "aap kal aana") listOf("hi-Latn" to 0.95f) else emptyList()

                    override fun close() = Unit
                }
            try {
                // 1. FULL_MESSAGES: en -> hi normalizes Romanized Hindi to native Devanagari
                // practice face
                ConversationTranslation(
                        context,
                        "en",
                        "hi",
                        FullMessageTranslationStore(vault),
                        fakeTranslator,
                        fakeLang,
                        mode = ImmersionMode.FULL_MESSAGES,
                    )
                    .use { owner ->
                        val fullHi = owner.resolve(UUID.randomUUID().toString(), "aap kal aana")
                        assertEquals("आप कल आना", fullHi.practiceText)
                        assertEquals("You come tomorrow", fullHi.meaningText)
                        assertEquals("āp kal ānā", fullHi.practiceReading)
                    }

                // 2. FULL_MESSAGES: hi -> en translates normalized Devanagari to English & passes
                // Gate 4
                ConversationTranslation(
                        context,
                        "hi",
                        "en",
                        FullMessageTranslationStore(vault),
                        fakeTranslator,
                        fakeLang,
                        mode = ImmersionMode.FULL_MESSAGES,
                    )
                    .use { owner ->
                        val fullEn = owner.resolve(UUID.randomUUID().toString(), "aap kal aana")
                        assertEquals("You come tomorrow", fullEn.practiceText)
                        assertEquals("aap kal aana", fullEn.original)
                    }

                // 3. NEW_WORD: hi -> en introduces ONLY native-script keys (never 'aana'/'kal') and
                // skips polysemous 'कल'
                val store = FullMessageTranslationStore(vault)
                ConversationTranslation(
                        context,
                        "hi",
                        "en",
                        store,
                        fakeTranslator,
                        fakeLang,
                        mode = ImmersionMode.NEW_WORD,
                    )
                    .use { owner ->
                        val msg = owner.resolve(UUID.randomUUID().toString(), "aap kal aana")
                        val words = requireNotNull(msg.words)
                        assertEquals(1, words.size)
                        val vocab = store.vocabulary()
                        // Never stored under Romanized Latin keys or Indonesian 'id'
                        assertNull(vocab.word("hi", "en", "aana"))
                        assertNull(vocab.word("hi", "en", "aap"))
                        assertNull(vocab.word("hi", "en", "kal"))
                        assertNull(vocab.word("id", "en", "aap"))
                        // Polysemous 'कल' must NOT be introduced (its isolated sense 'yesterday'
                        // fails both blocklist & Gate 3!)
                        assertNull(vocab.word("hi", "en", "कल"))
                        // Must be stored under native Devanagari key ('आप' or 'आना')
                        assertTrue(
                            vocab.word("hi", "en", "आप") != null ||
                                vocab.word("hi", "en", "आना") != null
                        )

                        // Tier 2-4 Arabizi cleanly abstains (0 words introduced)
                        val arMsg =
                            owner.resolve(UUID.randomUUID().toString(), "mar7aba 7abibi kifak")
                        assertEquals("mar7aba 7abibi kifak", arMsg.practiceText)
                        assertTrue(arMsg.words.orEmpty().isEmpty())
                    }
            } finally {
                erase(vault, account)
            }
        }
}
