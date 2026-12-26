package co.fallsoft.vipi.immersion

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.text.TextRange
import co.fallsoft.vipi.chat.resolveComposerSelectedPhrase
import co.fallsoft.vipi.pronunciation.PronunciationCycleDecision
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.pronunciation.StudioPhraseResolver
import co.fallsoft.vipi.pronunciation.VpackBucketKey
import co.fallsoft.vipi.pronunciation.VpackCrc32c
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.speech.MessageSpeech
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave 6 unit verification for `studio-phrases-v1/` UX integration (chat contiguous practice phrase
 * taps, composer `2..6` word selection, multi-piece & offline greedy `6 -> 2` sub-phrase stitching,
 * strict `license_id = 7` Open-License exclusion, and 3-way isolated lifecycle erasure).
 */
class StudioPhrasesUxAndErasureUnitTest {

    private class IsolatedAppContext(private val rootDir: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(rootDir, "files").apply { mkdirs() }

        override fun getNoBackupFilesDir(): File = File(rootDir, "no_backup").apply { mkdirs() }

        override fun getCacheDir(): File = File(rootDir, "cache").apply { mkdirs() }

        override fun getSystemService(name: String): Any? = null
    }

    @Test
    fun shallowChatFocusedPracticeRunMergesAdjacentWordsAndPreservesNonAdjacentIsolation() {
        // "Hey, cómo estás hoy friend" -> 3 adjacent practice replacements ("cómo", "estás", "hoy")
        val original = "Hey, how are today friend"
        val words =
            listOf(
                WordReplacement(start = 5, length = 3, source = "how", target = "cómo"),
                WordReplacement(start = 9, length = 3, source = "are", target = "estás"),
                WordReplacement(start = 13, length = 5, source = "today", target = "hoy"),
            )
        val practice = WordReplacement.compose(original, words, reading = false)
        val translation =
            FullMessageTranslation(
                original = original,
                practiceText = practice,
                meaningText = original,
                inputLanguage = "en",
                practiceLanguage = "es",
                meaningLanguage = "en",
                words = words,
                mode = ImmersionMode.NEW_WORD,
            )

        // Tapping ANY word in the contiguous 3-word phrase resolves the full conversational phrase!
        assertEquals("cómo estás hoy", MessageSpeech.focusedTargetText(translation, 0))
        assertEquals("cómo estás hoy", MessageSpeech.focusedTargetText(translation, 1))
        assertEquals("cómo estás hoy", MessageSpeech.focusedTargetText(translation, 2))
        val pieces = MessageSpeech.pieces(translation, focusedWordIndex = 1)
        assertEquals(1, pieces.size)
        assertEquals("cómo estás hoy", pieces.single().text)

        // Non-adjacent single words ("I want pan and agua") MUST stay isolated!
        val separatedOrig = "I want bread and water"
        val separatedWords =
            listOf(
                WordReplacement(start = 7, length = 5, source = "bread", target = "pan"),
                WordReplacement(start = 17, length = 5, source = "water", target = "agua"),
            )
        val separatedPractice =
            WordReplacement.compose(separatedOrig, separatedWords, reading = false)
        val separated =
            FullMessageTranslation(
                original = separatedOrig,
                practiceText = separatedPractice,
                meaningText = separatedOrig,
                inputLanguage = "en",
                practiceLanguage = "es",
                meaningLanguage = "en",
                words = separatedWords,
                mode = ImmersionMode.NEW_WORD,
            )
        assertEquals("pan", MessageSpeech.focusedTargetText(separated, 0))
        assertEquals("agua", MessageSpeech.focusedTargetText(separated, 1))
        assertEquals("agua", MessageSpeech.pieces(separated, focusedWordIndex = 1).single().text)
    }

    @Test
    fun composerSelectedPhraseAcceptsTwoToSixWordsAndRejectsCollapsedSingleAndLongSelections() {
        val draft = "Hola amigo, ¿cómo estás hoy en casa con todos nosotros?"
        assertNull(resolveComposerSelectedPhrase(draft, TextRange(5, 5), "es"))
        // 1 word ("amigo") -> null
        assertNull(resolveComposerSelectedPhrase(draft, TextRange(5, 10), "es"))
        // 3 words ("¿cómo estás hoy") -> resolved!
        val hit = resolveComposerSelectedPhrase(draft, TextRange(12, 27), "es")
        assertNotNull(hit)
        assertEquals("¿cómo estás hoy", hit!!.surfaceText)
        assertEquals("cómo estás hoy", hit.canonicalKey)
        assertEquals(3, hit.wordCount)
        // Reversed drag selection (27 -> 12) works identically
        val reversed = resolveComposerSelectedPhrase(draft, TextRange(27, 12), "es")
        assertEquals(hit, reversed)
        // 7+ words -> null
        assertNull(resolveComposerSelectedPhrase(draft, TextRange(0, draft.length), "es"))
    }

    @Test
    fun stitcherSynthesizesOfflineGreedySubPhrasesAndMultiPiecePhrasesWithZeroLongSentenceNetworkCalls() =
        runBlocking {
            val noBackup = Files.createTempDirectory("vipi-subphrase-nb").toFile()
            val cache = Files.createTempDirectory("vipi-subphrase-cache").toFile()
            val networkPaths = CopyOnWriteArrayList<String>()
            val server =
                com.sun.net.httpserver.HttpServer.create(
                    java.net.InetSocketAddress("127.0.0.1", 0),
                    0,
                )
            server.createContext("/") { ex ->
                networkPaths.add(ex.requestURI.path)
                ex.sendResponseHeaders(404, -1)
                ex.close()
            }
            server.start()
            try {
                val baseUrl = "http://127.0.0.1:${server.address.port}"
                val studioWordsStore =
                    StudioVoiceStore.create(
                        noBackupFilesDir = noBackup,
                        cacheDir = cache,
                        cdnClient =
                            PronunciationCdnClient.studio(
                                baseUrl = baseUrl,
                                allowCleartextLoopback = true,
                            ),
                    )
                val studioPhrasesStore =
                    StudioPhrasesStore.create(
                        noBackupFilesDir = noBackup,
                        cacheDir = cache,
                        cdnClient =
                            PronunciationCdnClient.studioPhrases(
                                baseUrl = baseUrl,
                                allowCleartextLoopback = true,
                            ),
                    )
                val humanStore =
                    PronunciationStoreInstance(
                        noBackupFilesDir = noBackup,
                        cacheDir = cache,
                        cdnClient =
                            PronunciationCdnClient(
                                baseUrl = baseUrl,
                                allowCleartextLoopback = true,
                            ),
                        companionStudioStore = studioWordsStore,
                    )
                humanStore.companionStudioPhrasesStore = studioPhrasesStore

                // Install offline human word ("hola"), studio word ("hoy"), and studio phrase
                // ("cómo estás" + "nos vemos mañana") into their 3 strictly disjoint directories.
                humanStore.installCorePackBytes(
                    "es",
                    buildSyntheticVpack(
                        lang = "es",
                        terms = listOf("hola", "amigos", "todos", "aquí"),
                        version = 1,
                        licenseId = VpackLicense.CC_BY_4_0.id,
                        accent = "es-MX",
                    ),
                )
                studioWordsStore.installCorePackBytes(
                    "es",
                    buildSyntheticVpack(
                        lang = "es",
                        terms = listOf("hoy", "siempre"),
                        version = 2,
                        licenseId = VpackLicense.STUDIO_VOICE.id,
                        accent = "es-419",
                    ),
                )
                studioPhrasesStore.installCorePackBytes(
                    "es",
                    buildSyntheticVpack(
                        lang = "es",
                        terms = listOf("cómo estás", "nos vemos mañana"),
                        version = 2,
                        licenseId = VpackLicense.STUDIO_VOICE.id,
                        accent = "es-ES",
                    ),
                )

                val fakeDecoder =
                    object : OpusAudioDecoder {
                        override fun decodeToPcm24k(oggOpusBytes: ByteArray): ShortArray =
                            ShortArray(5_760) { i ->
                                ((i % 97 - 48) * 180 + oggOpusBytes.size).toShort()
                            }
                    }
                val bridge = HumanPronunciationBridge(store = humanStore, decoder = fakeDecoder)

                // 1. Multi-piece utterance: ["Hola", "¿cómo estás?"] resolves multi-piece
                //    capabilities including the 2nd piece's whole-phrase studio clip!
                val multiPlan =
                    bridge.planNextTapWithFormatter(
                        targetId = "multi-1",
                        pieceTexts = listOf("Hola", "¿cómo estás?"),
                        language = "es",
                        allowNetwork = false,
                    )
                assertNotNull(multiPlan)
                val studioDecision =
                    HumanPlaybackDecision(
                        cycleDecision =
                            PronunciationCycleDecision(
                                stepIndex = 0,
                                totalSteps = 2,
                                mode = PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                                playbackRate = 1.0,
                                preferAlternateAccent = false,
                                usesWholePhraseClip = true,
                                badgeKey = "pronunciation.mode.studio_voice",
                                accentLabel = "es-ES",
                                speakerLabel = "es-spk-1",
                            ),
                        label = "Studio Voice · es-ES",
                        playbackRate = 1.0f,
                        isHumanMode = false,
                        isRecordedMode = true,
                    )
                val piece2Rendered =
                    bridge.synthesizePiece(multiPlan!!.piecePlans[1], studioDecision)
                assertNotNull(piece2Rendered)
                assertEquals(2, piece2Rendered!!.studioWordCount)
                assertEquals(0, piece2Rendered.humanWordCount)
                assertTrue(piece2Rendered.timedWords.all { !it.isHuman })

                // 2. 8-word sentence containing cached 3-word phrase "nos vemos mañana":
                //    makes ZERO studio-phrases-v1 network calls while stitching the offline
                //    sub-phrase cleanly during STUDIO_VOICE_NORMAL!
                networkPaths.clear()
                val longSentence = "Hola amigos todos aquí, nos vemos mañana siempre"
                val longPlan =
                    bridge.planNextTapWithFormatter(
                        targetId = "long-8w",
                        pieceTexts = listOf(longSentence),
                        language = "es",
                        allowNetwork = true,
                    )
                assertNotNull(longPlan)
                assertTrue(
                    "7+ word sentence must make ZERO studio-phrases-v1 HTTP calls, got: $networkPaths",
                    networkPaths.none { it.contains("studio-phrases-v1") },
                )
                val stitchStudioDecision =
                    HumanPlaybackDecision(
                        cycleDecision =
                            PronunciationCycleDecision(
                                stepIndex = 0,
                                totalSteps = 2,
                                mode = PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                                playbackRate = 1.0,
                                preferAlternateAccent = false,
                                usesWholePhraseClip = false,
                                badgeKey = "pronunciation.mode.studio_voice",
                                accentLabel = null,
                                speakerLabel = null,
                            ),
                        label = "Studio Voice",
                        playbackRate = 1.0f,
                        isHumanMode = false,
                        isRecordedMode = true,
                    )
                val stitched =
                    bridge.synthesizePiece(longPlan!!.piecePlans.single(), stitchStudioDecision)
                assertNotNull(stitched)
                // 4 human words ("hola", "amigos", "todos", "aquí") + 3 studio phrase words
                // ("nos vemos mañana") + 1 studio word ("siempre") = 4 human + 4 studio!
                assertEquals(4, stitched!!.humanWordCount)
                assertEquals(4, stitched.studioWordCount)
                assertEquals(8, stitched.timedWords.size)
                val nosVemosMarks = stitched.timedWords.subList(4, 7)
                assertTrue(nosVemosMarks.all { !it.isHuman })

                // 3. Open Licenses strictly exclude license_id = 7 (STUDIO_VOICE).
                assertFalse(StudioPhraseResolver.isOpenLicenseEligible(VpackLicense.STUDIO_VOICE))
                val credits = humanStore.collectAudioAttributions()
                assertTrue(credits.isNotEmpty())
                assertFalse(credits.any { it.license == VpackLicense.STUDIO_VOICE })
            } finally {
                server.stop(0)
                noBackup.deleteRecursively()
                cache.deleteRecursively()
            }
        }

    @Test
    fun accountSwitchAndDeletionWipeThreeWayIsolatedStoresAndRebindLivePhraseCompanion() {
        val rootDir = Files.createTempDirectory("vipi-erasure-ctx").toFile()
        val context: Context = IsolatedAppContext(rootDir)
        val previousDispatcher = NativePronunciationStore.uiDispatcher
        NativePronunciationStore.uiDispatcher = Dispatchers.Unconfined
        try {
            NativePronunciationStore.clearForAccountDeletion(context)

            val humanSingleton = NativePronunciationStore.instance(context)
            val studioWordsSingleton = StudioVoiceStore.instance(context)
            val phrasesBefore = StudioPhrasesStore.instance(context)
            assertSame(phrasesBefore, humanSingleton.companionStudioPhrasesStore)

            // Populate all 3 strictly disjoint directories
            humanSingleton.installCorePackBytes(
                "es",
                buildSyntheticVpack("es", listOf("hola"), 1, VpackLicense.CC_BY_4_0.id, "es-MX"),
            )
            studioWordsSingleton.installCorePackBytes(
                "es",
                buildSyntheticVpack(
                    "es",
                    listOf("hola"),
                    2,
                    VpackLicense.STUDIO_VOICE.id,
                    "es-419",
                ),
            )
            phrasesBefore.installCorePackBytes(
                "es",
                buildSyntheticVpack(
                    "es",
                    listOf("cómo estás"),
                    2,
                    VpackLicense.STUDIO_VOICE.id,
                    "es-419",
                ),
            )
            val bucketHex = StudioPhrasesStore.routeBucketHex("es", "buenos días", 64)
            phrasesBefore.putVerifiedBucket(
                "es",
                bucketHex,
                buildSyntheticVpack(
                    "es",
                    listOf("buenos días"),
                    2,
                    VpackLicense.STUDIO_VOICE.id,
                    "es-ES",
                    kind = VpackPackKind.BUCKET,
                ),
            )

            assertTrue(humanSingleton.corePackFile("es").isFile)
            assertTrue(studioWordsSingleton.corePackFile("es").isFile)
            assertTrue(phrasesBefore.corePackFile("es").isFile)
            assertTrue(phrasesBefore.bucketFile("es", bucketHex).isFile)

            // 1. Sign-out / account switch wipes studio-phrases-v1 completely AND re-binds
            //    NativePronunciationStore.instance(context).companionStudioPhrasesStore to the
            // fresh
            //    StudioPhrasesStore instance!
            NativePronunciationStore.clearTransientCache(context)
            assertFalse(File(context.noBackupFilesDir, StudioPhrasesStore.CORE_DIR_NAME).exists())
            assertFalse(
                File(context.noBackupFilesDir, StudioPhrasesStore.BUCKETS_DIR_NAME).exists()
            )
            val phrasesAfterSwitch = StudioPhrasesStore.instance(context)
            assertSame(
                phrasesAfterSwitch,
                NativePronunciationStore.instance(context).companionStudioPhrasesStore,
            )

            // Re-populate studio-phrases-v1 and verify full local account deletion wipes all 3
            // stores!
            phrasesAfterSwitch.installCorePackBytes(
                "es",
                buildSyntheticVpack(
                    "es",
                    listOf("cómo estás"),
                    2,
                    VpackLicense.STUDIO_VOICE.id,
                    "es-419",
                ),
            )
            phrasesAfterSwitch.putVerifiedBucket(
                "es",
                bucketHex,
                buildSyntheticVpack(
                    "es",
                    listOf("buenos días"),
                    2,
                    VpackLicense.STUDIO_VOICE.id,
                    "es-ES",
                    kind = VpackPackKind.BUCKET,
                ),
            )
            assertNotNull(humanSingleton.lookupOffline("es", "cómo estás"))

            NativePronunciationStore.clearForAccountDeletion(context)
            StudioVoiceStore.clearForAccountDeletion(context)
            StudioPhrasesStore.clearForAccountDeletion(context)

            assertFalse(File(context.noBackupFilesDir, StudioVoiceStore.CORE_DIR_NAME).exists())
            assertFalse(File(context.cacheDir, StudioVoiceStore.BUCKETS_DIR_NAME).exists())
            assertFalse(File(context.noBackupFilesDir, StudioPhrasesStore.CORE_DIR_NAME).exists())
            assertFalse(
                File(context.noBackupFilesDir, StudioPhrasesStore.BUCKETS_DIR_NAME).exists()
            )
            assertFalse(File(context.noBackupFilesDir, StudioPhrasesStore.BLOOM_DIR_NAME).exists())
            assertFalse(
                File(context.cacheDir, PronunciationStoreInstance.BUCKETS_DIR_NAME).exists()
            )
            // Clean up the test human core pack file & temp root
            File(context.noBackupFilesDir, PronunciationStoreInstance.CORE_DIR_NAME)
                .deleteRecursively()
        } finally {
            NativePronunciationStore.uiDispatcher = previousDispatcher
            rootDir.deleteRecursively()
        }
    }

    private fun buildSyntheticVpack(
        lang: String,
        terms: List<String>,
        version: Int,
        licenseId: Int,
        accent: String,
        kind: VpackPackKind = VpackPackKind.CORE,
    ): ByteArray {
        val pool = ArrayList<Byte>()
        fun intern(s: String): Pair<Int, Int> {
            val bytes = s.toByteArray(Charsets.UTF_8)
            val off = pool.size
            bytes.forEach { pool.add(it) }
            pool.add(0)
            return off to bytes.size
        }
        val audio = byteArrayOf(0x4F, 0x67, 0x67, 0x53, 0x00, 0x02, 0x09, 0x0A)
        val nm = intern("$lang-spk-1")
        val src = intern(if (version == 2) "gemini_3_8_flash_tts" else "lingualibre")
        val url =
            intern(
                if (version == 2) "https://mambovipi.app"
                else "https://creativecommons.org/licenses/by/4.0/"
            )
        val spkBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        spkBuf.putInt(nm.first).putInt(src.first).putInt(url.first)
        spkBuf
            .putShort(nm.second.toShort())
            .putShort(src.second.toShort())
            .putShort(url.second.toShort())
        spkBuf.putShort(160.toShort()).put(licenseId.toByte()).put(1.toByte()).putShort(0)

        data class Entry(val term: String, val hash: ULong)

        val sorted =
            terms
                .map { Entry(it, VpackBucketKey.termKeyHash64(lang, it)) }
                .sortedWith(compareBy<Entry> { it.hash }.thenBy { it.term })

        val trmBuf = ByteBuffer.allocate(sorted.size * 32).order(ByteOrder.LITTLE_ENDIAN)
        val clpBuf = ByteBuffer.allocate(sorted.size * 32).order(ByteOrder.LITTLE_ENDIAN)
        val blob = ArrayList<Byte>()
        val slug = intern("v1")
        sorted.forEachIndexed { idx, entry ->
            val ks = intern(entry.term)
            val ms = intern("${entry.term}\u001f\u001f${entry.term}")
            trmBuf
                .putLong(entry.hash.toLong())
                .putInt(ks.first)
                .putShort(ks.second.toShort())
                .putShort(1.toShort())
                .putInt(idx)
                .putInt(ms.first)
                .putShort(ms.second.toShort())
                .putShort(0)
                .putInt(0)
            val rel = blob.size
            audio.forEach { blob.add(it) }
            val flags =
                (if (version == 2) 0x04 else 0x00) or
                    0x01 or
                    (if (entry.term.contains(' ')) 0x02 else 0x00)
            clpBuf
                .putInt(rel)
                .putInt(audio.size)
                .putInt(slug.first)
                .putShort(0)
                .putShort(460.toShort())
                .putShort(30.toShort())
                .putShort(420.toShort())
                .putShort((-4096).toShort())
                .putShort(160.toShort())
                .put(slug.second.toByte())
                .put(flags.toByte())
                .put(accent.toByteArray(Charsets.US_ASCII).copyOf(6))
        }
        val strBytes = pool.toByteArray()
        val pad = (4 - (strBytes.size and 3)) and 3
        val termOff = 64
        val clipOff = termOff + sorted.size * 32
        val spkOff = clipOff + sorted.size * 32
        val strOff = spkOff + 24
        val blobOff = strOff + strBytes.size + pad
        val blobBytes = blob.toByteArray()
        val total = blobOff + blobBytes.size
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.put(byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A))
        out.putShort(version.toShort()).putShort(kind.wireValue.toShort())
        out.put(lang.toByteArray(Charsets.US_ASCII).copyOf(8))
        out.putInt(1).putInt(sorted.size).putInt(sorted.size).putInt(1)
        out.putInt(termOff)
            .putInt(clipOff)
            .putInt(spkOff)
            .putInt(strOff)
            .putInt(blobOff)
            .putInt(total)
            .putInt(0)
        out.put(trmBuf.array()).put(clpBuf.array()).put(spkBuf.array()).put(strBytes)
        repeat(pad) { out.put(0) }
        out.put(blobBytes)
        val arr = out.array()
        var crc = VpackCrc32c.update(0xFFFFFFFF.toInt(), arr, 0, 60)
        crc = VpackCrc32c.update(crc, arr, 64, arr.size - 64)
        ByteBuffer.wrap(arr, 60, 4)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(VpackCrc32c.finalize(crc).toInt())
        return arr
    }
}
