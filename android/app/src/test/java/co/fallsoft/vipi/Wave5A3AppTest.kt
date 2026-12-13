package co.fallsoft.vipi

import co.fallsoft.vipi.chat.LocalMessageSearch
import co.fallsoft.vipi.chat.SearchableMessage
import co.fallsoft.vipi.chat.formatTimelineDayLabel
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.EncounteredVocabStore
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.IncrementalWords
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.PhotoVisionAnchor
import co.fallsoft.vipi.immersion.PhotoVisionBox
import co.fallsoft.vipi.immersion.PhotoVisionKind
import co.fallsoft.vipi.immersion.PhotoVisionTag
import co.fallsoft.vipi.immersion.ResolvedPhotoTag
import co.fallsoft.vipi.immersion.SpacedExposureScorer
import co.fallsoft.vipi.immersion.translateLinkTitleIfReady
import co.fallsoft.vipi.media.VoiceNoteSpeedPolicy
import co.fallsoft.vipi.readings.FullMessageReading
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave5A3AppTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested message transaction" }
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
            check(inTx) { "Message records require an atomic transaction" }
        }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            require(kind.matches(Regex("[a-z-]{1,48}")) && id.length in 1..512 && '\u0000' !in id)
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
            require(limit in 1..100)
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

    @Test
    fun timelineDayDividerFormatsTargetLocaleAndCrossfadesBackToOsLocale() {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 10, 15)
        val yesterday = today.minusDays(1)
        val older = today.minusDays(12)
        val nowMs = today.atTime(14, 0).atZone(zone).toInstant().toEpochMilli()
        val todayMsgMs = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val yesterdayMsgMs = yesterday.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val olderMsgMs = older.atTime(11, 0).atZone(zone).toInstant().toEpochMilli()

        // Spanish rest state vs hold-to-reveal OS locale (US English)
        val esToday =
            formatTimelineDayLabel(
                context = null,
                day = today,
                timestampMs = todayMsgMs,
                zoneId = zone,
                nowMs = nowMs,
                targetLanguage = "es",
                showingMeaning = false,
                osLocale = Locale.US,
            )
        val esYesterday =
            formatTimelineDayLabel(
                context = null,
                day = yesterday,
                timestampMs = yesterdayMsgMs,
                zoneId = zone,
                nowMs = nowMs,
                targetLanguage = "es",
                showingMeaning = false,
                osLocale = Locale.US,
            )
        assertEquals("hoy", esToday.lowercase(Locale.ROOT))
        assertEquals("ayer", esYesterday.lowercase(Locale.ROOT))

        // Japanese rest state
        assertEquals(
            "今日",
            formatTimelineDayLabel(
                context = null,
                day = today,
                timestampMs = todayMsgMs,
                zoneId = zone,
                nowMs = nowMs,
                targetLanguage = "ja",
                showingMeaning = false,
                osLocale = Locale.US,
            ),
        )
        assertEquals(
            "昨日",
            formatTimelineDayLabel(
                context = null,
                day = yesterday,
                timestampMs = yesterdayMsgMs,
                zoneId = zone,
                nowMs = nowMs,
                targetLanguage = "ja",
                showingMeaning = false,
                osLocale = Locale.US,
            ),
        )

        // Hold-to-reveal swaps back to OS locale
        assertEquals(
            "Today",
            formatTimelineDayLabel(
                context = null,
                day = today,
                timestampMs = todayMsgMs,
                zoneId = zone,
                nowMs = nowMs,
                targetLanguage = "es",
                showingMeaning = true,
                osLocale = Locale.US,
            ),
        )
        assertEquals(
            "Yesterday",
            formatTimelineDayLabel(
                context = null,
                day = yesterday,
                timestampMs = yesterdayMsgMs,
                zoneId = zone,
                nowMs = nowMs,
                targetLanguage = "ja",
                showingMeaning = true,
                osLocale = Locale.US,
            ),
        )

        // Older date formats differently in Japanese vs US English
        val jaOlder =
            formatTimelineDayLabel(
                context = null,
                day = older,
                timestampMs = olderMsgMs,
                zoneId = zone,
                nowMs = nowMs,
                targetLanguage = "ja",
                showingMeaning = false,
                osLocale = Locale.US,
            )
        val usOlder =
            formatTimelineDayLabel(
                context = null,
                day = older,
                timestampMs = olderMsgMs,
                zoneId = zone,
                nowMs = nowMs,
                targetLanguage = "ja",
                showingMeaning = true,
                osLocale = Locale.US,
            )
        assertNotEquals(jaOlder, usOlder)
    }

    @Test
    fun inlineVoicePlayerSpeedPolicyHiddenWhileIdleAndCyclesWhenActive() {
        assertFalse(VoiceNoteSpeedPolicy.shouldShowControl(isPlaying = false, isPaused = false))
        assertTrue(VoiceNoteSpeedPolicy.shouldShowControl(isPlaying = true, isPaused = false))
        assertTrue(VoiceNoteSpeedPolicy.shouldShowControl(isPlaying = false, isPaused = true))

        var speed = VoiceNoteSpeedPolicy.SPEED_NORMAL
        assertEquals("1×", VoiceNoteSpeedPolicy.label(speed))
        speed = VoiceNoteSpeedPolicy.nextSpeed(speed)
        assertEquals(0.75f, speed, 0.001f)
        assertEquals("0.75×", VoiceNoteSpeedPolicy.label(speed))
        speed = VoiceNoteSpeedPolicy.nextSpeed(speed)
        assertEquals(1.5f, speed, 0.001f)
        assertEquals("1.5×", VoiceNoteSpeedPolicy.label(speed))
        speed = VoiceNoteSpeedPolicy.nextSpeed(speed)
        assertEquals(1.0f, speed, 0.001f)
    }

    @Test
    fun photoVisionSpacedReExposurePrioritizesShallowAndGraduatesAtThresholdFive(): Unit =
        runBlocking {
            val vault = InMemoryVaultStore()
            val message = "Please walk toward the quiet morning market coffee table"
            val tokens = IncrementalWords.tokens(message, "en")
            val id =
                (0..200)
                    .map { "reexposure-$it" }
                    .first {
                        val idx = IncrementalWords.candidateStart(it, tokens.size)
                        tokens[idx].key != "coffee"
                    }

            val coffeeTag =
                ResolvedPhotoTag(
                    tag =
                        PhotoVisionTag(
                            id = "obj-coffee",
                            kind = PhotoVisionKind.OBJECT,
                            label = "coffee",
                            score = 92,
                            bbox = PhotoVisionBox(100, 100, 300, 300),
                            anchor = PhotoVisionAnchor(200, 200),
                        ),
                    sourceLanguage = "en",
                    targetText = "café",
                    knownText = "coffee",
                    readingText = null,
                    targetTranslated = true,
                    knownTranslated = false,
                )

            // Read-only query on virgin vault leaves zero records (no spurious index-key creation)
            assertTrue(
                EncounteredVocabStore.readEncounters(vault, "en", listOf("coffee")).isEmpty()
            )
            assertTrue(vault.transaction { vault.ids("word-index").isEmpty() })

            // Photo viewed 1 day ago boosts "coffee"; reopening the same attachment does NOT
            // inflate count
            val oneDayAgo = System.currentTimeMillis() - SpacedExposureScorer.DAY_MS
            assertTrue(
                EncounteredVocabStore.recordPhotoTags(
                    vault = vault,
                    attachmentId = "photo-1",
                    knownLanguage = "en",
                    targetLanguage = "es",
                    tags = listOf(coffeeTag),
                    nowMs = oneDayAgo,
                )
            )
            assertFalse(
                EncounteredVocabStore.recordPhotoTags(
                    vault = vault,
                    attachmentId = "photo-1",
                    knownLanguage = "en",
                    targetLanguage = "es",
                    tags = listOf(coffeeTag),
                    nowMs = System.currentTimeMillis(),
                )
            )
            val afterPhoto = EncounteredVocabStore.readEncounters(vault, "en", listOf("coffee"))
            assertEquals(1, afterPhoto["coffee"]?.count)

            val translator =
                object : LanguageTranslation {
                    override suspend fun prepare(
                        source: String,
                        target: String,
                        cellularAllowed: Boolean,
                    ) = Unit

                    override suspend fun isReady(source: String, target: String) = true

                    override suspend fun translate(text: String, source: String, target: String) =
                        when (text.lowercase(Locale.ROOT)) {
                            message.lowercase(Locale.ROOT) ->
                                "Por favor camina hacia la mesa de café del mercado tranquilo de la mañana"
                            "coffee" -> "café"
                            else -> "palabra"
                        }

                    override fun close() = Unit
                }
            val owner =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "es",
                    store = FullMessageTranslationStore(vault),
                    translator = translator,
                    language =
                        object : MessageTranslationLanguage {
                            override suspend fun identify(text: String) = "en"

                            override fun close() = Unit
                        },
                    reading = { _, _ -> FullMessageReading.notNeeded() },
                    mode = ImmersionMode.NEW_WORD,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            try {
                // Hash rotation alone would NOT pick "coffee", but 1-day spaced exposure
                // prioritizes it!
                val resolved = owner.resolve(id, message)
                assertEquals(
                    "coffee",
                    resolved.words?.singleOrNull()?.source?.lowercase(Locale.ROOT),
                )
                assertEquals("café", resolved.words?.singleOrNull()?.target)

                // Commit advanced encounter count to 2 ("photo-1" + "plan:...")
                assertEquals(
                    2,
                    EncounteredVocabStore.readEncounterCounts(vault, listOf("es" to "café"))[
                            "es" to "café"],
                )
                assertTrue(SpacedExposureScorer.shouldShowAutomaticReading(2))
                assertFalse(SpacedExposureScorer.isFamiliarityGraduated(2))

                // Encounter "café" in 3 more distinct attachments -> reaches 5 (graduated!)
                for (i in 2..4) {
                    EncounteredVocabStore.recordPhotoTags(
                        vault = vault,
                        attachmentId = "photo-$i",
                        knownLanguage = "en",
                        targetLanguage = "es",
                        tags = listOf(coffeeTag),
                        nowMs = System.currentTimeMillis(),
                    )
                }
                val countAtFive =
                    EncounteredVocabStore.readEncounterCounts(vault, listOf("es" to "café"))[
                            "es" to "café"] ?: 0
                assertEquals(5, countAtFive)
                assertTrue(SpacedExposureScorer.isFamiliarityGraduated(countAtFive))
                assertFalse(SpacedExposureScorer.shouldShowAutomaticReading(countAtFive))
                assertEquals(
                    SpacedExposureScorer.GRADUATED_HIGHLIGHT_ALPHA,
                    SpacedExposureScorer.highlightAlpha(countAtFive),
                    0.001f,
                )

                // Wipe clears all encountered-vocab records cleanly
                EncounteredVocabStore.wipeAll(vault)
                assertTrue(
                    vault.transaction {
                        vault.ids(EncounteredVocabStore.KIND_ENCOUNTERED_VOCAB).isEmpty()
                    }
                )
            } finally {
                owner.close()
            }
        }

    @Test
    fun linkSnapshotTranslationRespectsStrictLocalReadinessAndZeroDownloadPolicy(): Unit =
        runBlocking {
            val unreadyCalls = mutableListOf<String>()
            val unreadyOwner =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "es",
                    translator =
                        object : LanguageTranslation {
                            override suspend fun prepare(
                                source: String,
                                target: String,
                                cellularAllowed: Boolean,
                            ) {
                                unreadyCalls += "prepare"
                            }

                            override suspend fun isReady(source: String, target: String) = false

                            override suspend fun translate(
                                text: String,
                                source: String,
                                target: String,
                            ): String {
                                unreadyCalls += "translate:$text"
                                return "should not run"
                            }

                            override fun close() = Unit
                        },
                    language =
                        object : MessageTranslationLanguage {
                            override suspend fun identify(text: String) = "en"

                            override fun close() = Unit
                        },
                    reading = { _, _ -> FullMessageReading.notNeeded() },
                    mode = ImmersionMode.FULL_MESSAGES,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            try {
                assertNull(unreadyOwner.translateLinkTitleIfReady("Saturday coffee • Station Café"))
                assertTrue(unreadyCalls.isEmpty())
            } finally {
                unreadyOwner.close()
            }

            var readyTranslates = 0
            val readyOwner =
                ConversationTranslation(
                    context = null,
                    source = "en",
                    target = "es",
                    translator =
                        object : LanguageTranslation {
                            override suspend fun prepare(
                                source: String,
                                target: String,
                                cellularAllowed: Boolean,
                            ) = error("No download")

                            override suspend fun isReady(source: String, target: String) =
                                source == "en" && target == "es"

                            override suspend fun translate(
                                text: String,
                                source: String,
                                target: String,
                            ): String {
                                readyTranslates++
                                return "Café del sábado • Café de la Estación"
                            }

                            override fun close() = Unit
                        },
                    language =
                        object : MessageTranslationLanguage {
                            override suspend fun identify(text: String) = "en"

                            override fun close() = Unit
                        },
                    reading = { _, _ -> FullMessageReading.notNeeded() },
                    mode = ImmersionMode.FULL_MESSAGES,
                    romanizedNormalizer = null,
                    mainDispatcher = Dispatchers.Unconfined,
                )
            try {
                assertEquals(
                    "Café del sábado • Café de la Estación",
                    readyOwner.translateLinkTitleIfReady("Saturday coffee • Station Café"),
                )
                assertEquals(
                    "Café del sábado • Café de la Estación",
                    readyOwner.translateLinkTitleIfReady("Saturday coffee • Station Café"),
                )
                assertEquals(1, readyTranslates)
            } finally {
                readyOwner.close()
            }
        }

    @Test
    fun bilingualLocalEncryptedSearchMatchesOriginalAndCachedImmersionTextDiacriticInsensitively() {
        val vault = InMemoryVaultStore()
        val store = FullMessageTranslationStore(vault)
        val deepCached =
            FullMessageTranslation(
                original = "See you tomorrow morning",
                practiceText = "Nos vemos mañana por la mañana",
                meaningText = "See you tomorrow morning",
                inputLanguage = "en",
                practiceLanguage = "es",
                meaningLanguage = "en",
                mode = ImmersionMode.FULL_MESSAGES,
            )
        store.write("deep-key-1", deepCached)

        val candidates =
            listOf(
                SearchableMessage("peer-1", "m1", "See you tomorrow morning", title = "Maya"),
                SearchableMessage("peer-2", "m2", "Unrelated message", title = "Sam"),
            )

        assertEquals(
            listOf("peer-1"),
            LocalMessageSearch.searchMessages(vault, "manana", candidates).map {
                it.conversationKey
            },
        )
        assertEquals(
            listOf("peer-1"),
            LocalMessageSearch.searchMessages(vault, "mañana", candidates).map {
                it.conversationKey
            },
        )
        assertEquals(
            listOf("peer-1"),
            LocalMessageSearch.searchMessages(vault, "tomorrow", candidates).map {
                it.conversationKey
            },
        )
        assertTrue(LocalMessageSearch.searchMessages(vault, "nonexistent", candidates).isEmpty())
    }
}
