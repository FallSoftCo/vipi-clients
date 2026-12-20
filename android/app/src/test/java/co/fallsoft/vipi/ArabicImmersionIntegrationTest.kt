package co.fallsoft.vipi

import android.view.View
import androidx.compose.ui.graphics.Color
import co.fallsoft.vipi.chat.buildLensAnnotatedText
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.ImmersionBidiText
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.IntroducedWord
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.LiveComposerLensPreview
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.WordMessagePlan
import co.fallsoft.vipi.immersion.WordReplacement
import co.fallsoft.vipi.immersion.previewLiveDraft
import co.fallsoft.vipi.immersion.refreshWordReading
import co.fallsoft.vipi.readings.ArabicReadings
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.readings.FullMessageReadingFailure
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cross-platform canonical BiDi vector parity + end-to-end Android `en -> ar` Shallow/Deep,
 * stale-policy upgrade, frozen empty-plan healing, and Live Draft Lens regression tests.
 */
class ArabicImmersionIntegrationTest {
    private val arabicReader: ArabicReadings by lazy {
        val file =
            listOf(
                    File("../../data/readings/arabic-vocalized.tsv.gz"),
                    File("../data/readings/arabic-vocalized.tsv.gz"),
                    File("data/readings/arabic-vocalized.tsv.gz"),
                )
                .first { it.isFile }
        ArabicReadings.fromGzipBytes(file.readBytes())
    }

    private fun loadVectors(): JSONObject {
        val file =
            listOf(
                    File("../../qa/protocol/arabic-immersion-vectors-v1.json"),
                    File("../qa/protocol/arabic-immersion-vectors-v1.json"),
                    File("qa/protocol/arabic-immersion-vectors-v1.json"),
                )
                .first { it.isFile }
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested transaction" }
            val snapshot = records.entries.associate { it.key to it.value.copyOf() }
            inTx = true
            return try {
                block()
            } catch (error: Throwable) {
                records.clear()
                records.putAll(snapshot)
                throw error
            } finally {
                inTx = false
            }
        }

        private fun checkTx() {
            check(inTx) { "Vault requires an atomic transaction" }
        }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            records[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            checkTx()
            records.remove(kind to id)
        }

        override fun ids(kind: String): List<String> {
            checkTx()
            return records.keys.filter { it.first == kind }.map { it.second }.sorted()
        }

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> {
            checkTx()
            val upper = prefix + '\uFFFF'
            val bound = before ?: upper
            return records.keys
                .asSequence()
                .filter { it.first == kind }
                .map { it.second }
                .filter { it >= prefix && it < upper && it < bound }
                .sortedDescending()
                .take(limit)
                .toList()
        }
    }

    private fun stubLanguage(code: String = "en"): MessageTranslationLanguage =
        object : MessageTranslationLanguage {
            override suspend fun identify(text: String): String = code

            override suspend fun identifyPossible(text: String): List<Pair<String, Float>> =
                listOf(code to 0.99f)

            override fun close() = Unit
        }

    private fun realArabicReading(): suspend (String, String) -> FullMessageReading =
        { text, lang ->
            if (
                lang == "ar" &&
                    text.any {
                        Character.UnicodeScript.of(it.code) == Character.UnicodeScript.ARABIC
                    }
            ) {
                FullMessageReading.available(arabicReader.resolve(text).reading)
            } else {
                FullMessageReading.notNeeded()
            }
        }

    private fun arabicTranslator(
        map: Map<String, String>,
        callCounter: () -> Unit = {},
    ): LanguageTranslation =
        object : LanguageTranslation {
            override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) =
                Unit

            override suspend fun isReady(source: String, target: String): Boolean = true

            override suspend fun translate(text: String, source: String, target: String): String {
                callCounter()
                return map[text] ?: map[text.lowercase()] ?: text
            }

            override fun close() = Unit
        }

    @Test
    fun allShallowArabicBidiVectorsMatchChatViewAndLiveComposerLens() {
        val vectors = loadVectors().getJSONArray("shallow_arabic_bidi_vectors")
        assertTrue(vectors.length() >= 5)
        for (i in 0 until vectors.length()) {
            val v = vectors.getJSONObject(i)
            val name = v.getString("name")
            val displayText = v.getString("display_text")
            val dominant = v.getString("dominant_language")
            val practice = v.getString("practice_language")
            val expectedText = v.getString("expected_isolated_text")
            val expectedDir =
                if (v.getString("expected_base_direction") == "rtl") View.TEXT_DIRECTION_RTL
                else View.TEXT_DIRECTION_LTR
            val hArr = v.getJSONArray("highlights")
            val highlights =
                (0 until hArr.length()).map { idx ->
                    val h = hArr.getJSONObject(idx)
                    val s = h.getInt("start")
                    s until (s + h.getInt("length"))
                }
            val expHArr = v.getJSONArray("expected_highlights")
            val expectedHighlights =
                (0 until expHArr.length()).map { idx ->
                    val h = expHArr.getJSONObject(idx)
                    val s = h.getInt("start")
                    s until (s + h.getInt("length"))
                }

            val actualDir = ImmersionBidiText.resolveBaseTextDirection(dominant, displayText)
            assertEquals("Base direction mismatch for '$name'", expectedDir, actualDir)

            val isolated =
                ImmersionBidiText.isolateInsertedRanges(
                    text = displayText,
                    highlights = highlights,
                    spoken = null,
                    dominantLanguage = dominant,
                    practiceLanguage = practice,
                )
            assertEquals("Isolated text mismatch for '$name'", expectedText, isolated.text)
            assertEquals(
                "Shifted highlights mismatch for '$name'",
                expectedHighlights,
                isolated.highlights,
            )

            val lensStyled =
                buildLensAnnotatedText(
                    preview =
                        LiveComposerLensPreview(
                            sourceText = displayText,
                            displayText = displayText,
                            spokenText = displayText,
                            spokenLanguage = practice,
                            isReverseMeaning = false,
                            targetHighlights = highlights,
                            dominantLanguage = dominant,
                        ),
                    inkColor = Color.Black,
                    highlightFillColor = Color.Yellow,
                )
            assertEquals(
                "LiveComposerLens text mismatch for '$name'",
                expectedText,
                lensStyled.text,
            )
            assertEquals(
                "LiveComposerLens span ranges mismatch for '$name'",
                expectedHighlights.map { it.first..(it.last + 1) },
                lensStyled.spanStyles.map { it.start..it.end },
            )
        }
    }

    @Test
    fun multiWordEnToArShallowAndDeepResolveReadingsWithGate3AndKaraokeAlignment(): Unit =
        runBlocking {
            val vault = InMemoryVaultStore()
            val store = FullMessageTranslationStore(vault)
            val translations =
                mapOf(
                    "I want coffee tomorrow" to "أنا أريد القهوة غدًا",
                    "I" to "أنا",
                    "want" to "يريد",
                    "coffee" to "قهوة",
                    "tomorrow" to "غدا",
                )

            // 1. Shallow mode introduces >= 1 Arabic word with AVAILABLE phonetic guide
            val shallowOwner =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "ar",
                    store = store,
                    translator = arabicTranslator(translations),
                    language = stubLanguage("en"),
                    reading = realArabicReading(),
                    mode = ImmersionMode.NEW_WORD,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            val shallow = shallowOwner.resolve("ar-shallow-1", "I want coffee tomorrow")
            assertTrue("Expected >= 1 introduced Arabic word", shallow.words.orEmpty().isNotEmpty())
            assertEquals(FullMessageReadingStatus.AVAILABLE, shallow.readingStatus)
            assertNull(shallow.readingFailure)
            assertFalse(shallow.practiceReading.isNullOrBlank())
            assertNotEquals(
                "Double-tap script flip requires distinct reading guide",
                shallow.practiceText,
                shallow.practiceReading,
            )
            val introducedWord = shallow.words!!.first()
            assertFalse(introducedWord.reading.isNullOrBlank())
            assertFalse(introducedWord.reading!!.contains("◌"))
            shallowOwner.close()

            // 2. Deep mode produces full Arabic reading with exact piece alignment
            val deepOwner =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "ar",
                    store = store,
                    translator = arabicTranslator(translations),
                    language = stubLanguage("en"),
                    reading = realArabicReading(),
                    mode = ImmersionMode.FULL_MESSAGES,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            val deep = deepOwner.resolve("ar-deep-1", "I want coffee tomorrow")
            assertEquals("أنا أريد القهوة غدًا", deep.practiceText)
            assertEquals(FullMessageReadingStatus.AVAILABLE, deep.readingStatus)
            assertEquals("anā urīd al-qahwa ghadan", deep.practiceReading)
            val alignment = arabicReader.resolve(deep.practiceText)
            assertEquals(deep.practiceReading, alignment.reading)
            assertEquals(deep.practiceText, alignment.pieces.joinToString("") { it.source })
            deepOwner.close()
        }

    @Test
    fun stalePolicyShallowCacheRefreshesReadingAndFrozenEmptyPlanHealsOnce(): Unit = runBlocking {
        val vault = InMemoryVaultStore()
        val store = FullMessageTranslationStore(vault)
        val translations =
            mapOf(
                "I want coffee tomorrow" to "أنا أريد القهوة غدًا",
                "I" to "أنا",
                "want" to "يريد",
                "coffee" to "قهوة",
                "tomorrow" to "غدا",
            )

        // Seed A: Build-24 Shallow message with stale ar-harakat-1 policy and null reading on
        // "قهوة"
        val staleMsgId = "build24-stale-reading"
        val staleText = "I want coffee"
        val staleKey =
            FullMessageTranslation.key(staleMsgId, staleText, "en", "ar", ImmersionMode.NEW_WORD)
        val vocab = store.vocabulary()
        val stalePlanKey = vocab.planKey(staleMsgId, staleText, "en", "ar", null)
        val staleWord = IntroducedWord("en", "ar", "coffee", "قهوة", null, "ar-harakat-1")
        val staleReplacement = WordReplacement(7, 6, "coffee", "قهوة", null)
        val staleTranslation =
            FullMessageTranslation(
                original = staleText,
                practiceText = "I want قهوة",
                meaningText = staleText,
                inputLanguage = "en",
                practiceLanguage = "ar",
                meaningLanguage = "en",
                practiceReading = null,
                readingPolicy = "ar-harakat-1",
                readingStatus = FullMessageReadingStatus.UNAVAILABLE,
                readingFailure = FullMessageReadingFailure.UNRESOLVED,
                words = listOf(staleReplacement),
                mode = ImmersionMode.NEW_WORD,
            )
        val staleMarker =
            WordMessagePlan(
                WordMessagePlan.hash(staleText),
                "en",
                "ar",
                "en",
                listOf(
                    co.fallsoft.vipi.immersion.WordPlanReference(
                        7,
                        6,
                        vocab.reference("en", "ar", "coffee"),
                    )
                ),
                vocab.reference("en", "ar", "coffee"),
            )
        store.commit(
            staleKey,
            stalePlanKey,
            staleTranslation,
            staleMarker,
            staleWord,
            vocab,
            staleMsgId,
        )

        // Seed B: Build-24 frozen empty Shallow plan (Gate 3 rejected all Arabic candidates)
        val frozenMsgId = "build24-frozen-empty"
        val frozenText = "I want coffee tomorrow"
        val frozenKey =
            FullMessageTranslation.key(frozenMsgId, frozenText, "en", "ar", ImmersionMode.NEW_WORD)
        val frozenPlanKey = vocab.planKey(frozenMsgId, frozenText, "en", "ar", null)
        val frozenTranslation =
            FullMessageTranslation(
                original = frozenText,
                practiceText = frozenText,
                meaningText = frozenText,
                inputLanguage = "en",
                practiceLanguage = "ar",
                meaningLanguage = "en",
                practiceReading = null,
                readingPolicy = "ar-harakat-1",
                readingStatus = FullMessageReadingStatus.NOT_NEEDED,
                readingFailure = null,
                words = emptyList(),
                mode = ImmersionMode.NEW_WORD,
            )
        val frozenMarker =
            WordMessagePlan(
                WordMessagePlan.hash(frozenText),
                "en",
                "ar",
                "en",
                emptyList(),
                null,
            )
        store.commit(
            frozenKey,
            frozenPlanKey,
            frozenTranslation,
            frozenMarker,
            null,
            vocab,
            frozenMsgId,
        )

        var translateCalls = 0
        val owner =
            ConversationTranslation(
                context = null,
                source = "en",
                target = "ar",
                store = store,
                translator = arabicTranslator(translations) { translateCalls++ },
                language = stubLanguage("en"),
                reading = realArabicReading(),
                mode = ImmersionMode.NEW_WORD,
                romanizedNormalizer = null,
                mainDispatcher = Dispatchers.Unconfined,
            )

        // 1. Stale Shallow message refreshes its reading to "I want qahwa" with ZERO translation
        // calls
        val upgraded = owner.resolve(staleMsgId, staleText)
        assertEquals(0, translateCalls)
        assertEquals("I want قهوة", upgraded.practiceText)
        assertEquals("I want qahwa", upgraded.practiceReading)
        assertEquals(FullMessageReadingStatus.AVAILABLE, upgraded.readingStatus)
        assertEquals("qahwa", upgraded.words?.firstOrNull()?.reading)

        // 2. Frozen empty Build-24 Shallow plan heals automatically and introduces an Arabic word!
        val healed = owner.resolve(frozenMsgId, frozenText)
        assertTrue(
            "Healed plan must introduce >= 1 Arabic word",
            healed.words.orEmpty().isNotEmpty(),
        )
        assertEquals(FullMessageReadingStatus.AVAILABLE, healed.readingStatus)
        assertFalse(healed.practiceReading.isNullOrBlank())
        assertTrue(translateCalls > 0)

        // 3. Re-reading the healed message hits cache with ZERO extra translation calls
        val callsAfterHeal = translateCalls
        val owner2 =
            ConversationTranslation(
                context = null,
                source = "en",
                target = "ar",
                store = store,
                translator = arabicTranslator(translations) { translateCalls++ },
                language = stubLanguage("en"),
                reading = realArabicReading(),
                mode = ImmersionMode.NEW_WORD,
                romanizedNormalizer = null,
                mainDispatcher = Dispatchers.Unconfined,
            )
        val reloaded = owner2.resolve(frozenMsgId, frozenText)
        assertEquals(callsAfterHeal, translateCalls)
        assertEquals(healed.practiceText, reloaded.practiceText)
        assertEquals(healed.practiceReading, reloaded.practiceReading)
        owner.close()
        owner2.close()
    }

    @Test
    fun liveDraftLensShallowArabicAndRefreshWordReadingPartialHardening(): Unit = runBlocking {
        val vault = InMemoryVaultStore()
        val store = FullMessageTranslationStore(vault)
        val translations =
            mapOf(
                "coffee tomorrow" to "قهوة غدًا",
                "coffee" to "قهوة",
                "tomorrow" to "غدا",
            )
        val owner =
            ConversationTranslation(
                context = null,
                source = "en",
                target = "ar",
                store = store,
                translator = arabicTranslator(translations),
                language = stubLanguage("en"),
                reading = realArabicReading(),
                mode = ImmersionMode.NEW_WORD,
                romanizedNormalizer = null,
                mainDispatcher = Dispatchers.Unconfined,
            )
        val live = owner.previewLiveDraft("coffee tomorrow")
        assertNotNull(live)
        assertEquals("en", live!!.preview.dominantLanguage)
        assertEquals("ar", live.preview.spokenLanguage)
        assertTrue(live.preview.targetHighlights.isNotEmpty())
        val annotated = buildLensAnnotatedText(live.preview, Color.Black, Color.Yellow)
        assertTrue(
            "Live composer lens must FSI/PDI-isolate inserted Arabic word",
            annotated.text.contains('\u2068') && annotated.text.contains('\u2069'),
        )
        owner.close()

        // refreshWordReading hardening: one unavailable word MUST NOT wipe another word's reading
        val mixedOwner =
            ConversationTranslation(
                context = null,
                source = "en",
                target = "ar",
                store = null,
                translator = arabicTranslator(emptyMap()),
                language = stubLanguage("en"),
                reading = { word, _ ->
                    if (word == "قهوة") FullMessageReading.available("qahwa")
                    else FullMessageReading.unavailable(FullMessageReadingFailure.UNRESOLVED)
                },
                mode = ImmersionMode.NEW_WORD,
                romanizedNormalizer = null,
                mainDispatcher = Dispatchers.Unconfined,
            )
        val sample =
            FullMessageTranslation(
                original = "coffee mystery",
                practiceText = "قهوة ؟؟",
                meaningText = "coffee mystery",
                inputLanguage = "en",
                practiceLanguage = "ar",
                meaningLanguage = "en",
                words =
                    listOf(
                        WordReplacement(0, 6, "coffee", "قهوة", null),
                        WordReplacement(7, 7, "mystery", "؟؟", null),
                    ),
                mode = ImmersionMode.NEW_WORD,
            )
        val refreshed = mixedOwner.refreshWordReading(sample)
        assertEquals(FullMessageReadingStatus.AVAILABLE, refreshed.readingStatus)
        assertEquals("qahwa ؟؟", refreshed.practiceReading)
        assertEquals("qahwa", refreshed.words?.first()?.reading)
        assertNull(refreshed.words?.last()?.reading)
        mixedOwner.close()
    }
}
