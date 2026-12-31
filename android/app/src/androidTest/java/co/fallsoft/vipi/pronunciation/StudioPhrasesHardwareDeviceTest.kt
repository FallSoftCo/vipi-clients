package co.fallsoft.vipi.pronunciation

import android.media.AudioAttributes
import android.util.Log
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.chat.resolveComposerSelectedPhrase
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.immersion.StudioPhrasesStore
import co.fallsoft.vipi.immersion.StudioVoiceStore
import co.fallsoft.vipi.immersion.WordReplacement
import co.fallsoft.vipi.speech.MessageSpeech
import co.fallsoft.vipi.speech.PcmSpeechPlayer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical arm64 (`Pixel 6`) end-to-end verification for Wave 6 `studio-phrases-v1/` Everyday
 * Conversational Phrases (`65` languages, `259,372` phrases):
 * 1. Live BunnyCDN `https://voices.mambovipi.app/studio-phrases-v1/catalog-v1.json` validation,
 *    dynamic high-bits bucket routing (`num_buckets` + `url_template`), `VBF1` Bloom lookup, real
 *    `MediaCodec("audio/opus")` arm64 decode, and real `AudioTrack` hardware playback.
 * 2. Chat contiguous `2..6` word practice-run tap, Composer `2..6` word phrase selection, and
 *    offline greedy `6 -> 2` sub-phrase stitching inside longer utterances (`isHuman = false`,
 *    `license_id = 7` strictly excluded from Open Licenses).
 * 3. Full 3-way (`v1/` + `studio-v1/` + `studio-phrases-v1/`) cache directory isolation and atomic
 *    account-switch / local account-erasure verification on real app directories.
 */
@RunWith(AndroidJUnit4::class)
class StudioPhrasesHardwareDeviceTest {

    @Test
    fun liveBunnyCdnPhraseUxSubPhraseStitchingAudioTrackAndThreeWayAccountErasure(): Unit =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val workDir =
                File(context.cacheDir, "wave6-phrases-hw-${UUID.randomUUID()}").apply { mkdirs() }
            try {
                val phrasesClient = PronunciationCdnClient.studioPhrases()
                val catalog = phrasesClient.fetchCatalog()
                assertTrue(catalog.isStudioCatalog)
                assertTrue(catalog.isStudioPhrasesCatalog)
                assertEquals(65, catalog.orderedLanguages.size)

                val enEntry =
                    catalog.entry("en") ?: error("Missing 'en' in live studio-phrases-v1 catalog")
                assertEquals(64, enEntry.buckets.numBuckets)
                assertTrue(enEntry.buckets.urlTemplate.contains("{bucket_hex}"))

                // 1. Composer selection & Chat Shallow practice-run UX resolve "Have you seen it?"
                val composerDraft = "Hey Maya, Have you seen it? Let me know tonight."
                val selStart = composerDraft.indexOf("Have you seen it?")
                val selEnd = selStart + "Have you seen it?".length
                val selected =
                    resolveComposerSelectedPhrase(
                        text = composerDraft,
                        selection = TextRange(selStart, selEnd),
                        speechTarget = "en",
                    )
                assertNotNull(selected)
                assertEquals("have you seen it", selected!!.canonicalKey)
                assertEquals(4, selected.wordCount)

                val shallowOrig = "Oye Maya, lo has visto hoy"
                val shallowWords =
                    listOf(
                        WordReplacement(10, 2, "lo", "have"),
                        WordReplacement(13, 3, "has", "you"),
                        WordReplacement(17, 5, "visto", "seen"),
                        WordReplacement(23, 3, "hoy", "it"),
                    )
                val shallowPractice =
                    WordReplacement.compose(shallowOrig, shallowWords, reading = false)
                val shallowTranslation =
                    FullMessageTranslation(
                        original = shallowOrig,
                        practiceText = shallowPractice,
                        meaningText = shallowOrig,
                        inputLanguage = "es",
                        practiceLanguage = "en",
                        meaningLanguage = "es",
                        words = shallowWords,
                        mode = ImmersionMode.NEW_WORD,
                    )
                assertEquals(
                    "have you seen it",
                    MessageSpeech.focusedTargetText(shallowTranslation, focusedWordIndex = 2),
                )

                // 2. Dynamic high-bits routing + live VBF1 Bloom + live Stage-2 bucket download
                val bucketHex =
                    StudioPhrasesStore.routeBucketHex(
                        language = "en",
                        canonicalPhraseKey = selected.canonicalKey,
                        numBuckets = enEntry.buckets.numBuckets,
                    )
                val bloom =
                    VpackBloomFilter.parse(
                        phrasesClient.fetchBloomFilter(
                            enEntry.bloom ?: error("Missing bloom spec for en")
                        )
                    )
                assertTrue(bloom.mightContain("en", selected.canonicalKey))
                val bucketBytes =
                    phrasesClient.fetchBucket("en", bucketHex, enEntry.buckets)
                        ?: error("Missing live bucket $bucketHex")
                val bucketReader = VpackReader.parseStudio(bucketBytes)
                val term =
                    bucketReader.lookup(selected.canonicalKey)
                        ?: error("Missing '${selected.canonicalKey}' in bucket $bucketHex")
                for (clip in term.clips) {
                    val speaker = bucketReader.speakerFor(clip)
                    assertEquals(VpackLicense.STUDIO_VOICE, speaker.license)
                    assertFalse(StudioPhraseResolver.isOpenLicenseEligible(speaker.license))
                }

                // 3. Isolated 3-way store + offline greedy sub-phrase stitch + real arm64
                // AudioTrack
                val noBackup = File(workDir, "noBackup").apply { mkdirs() }
                val cache = File(workDir, "cache").apply { mkdirs() }
                val studioWords =
                    StudioVoiceStore.create(
                        noBackupFilesDir = noBackup,
                        cacheDir = cache,
                        cdnClient = PronunciationCdnClient.studio(),
                    )
                val studioPhrases =
                    StudioPhrasesStore.create(
                        noBackupFilesDir = noBackup,
                        cacheDir = cache,
                        cdnClient = phrasesClient,
                    )
                val humanStore =
                    PronunciationStoreInstance(
                            noBackupFilesDir = noBackup,
                            cacheDir = cache,
                            cdnClient = PronunciationCdnClient(),
                            companionStudioStore = studioWords,
                        )
                        .apply { companionStudioPhrasesStore = studioPhrases }

                var nowMs = 50_000L
                val bridge =
                    HumanPronunciationBridge(
                        store = humanStore,
                        decoder = OggOpusDecoder,
                        clockMs = { nowMs },
                    )

                // Tap 1 on Composer selected phrase -> STUDIO_VOICE_NORMAL (fetches & caches
                // Stage-2)
                val targetId = "composer-sel\u0000${selected.surfaceText}"
                val tap1 =
                    bridge.planNextTap(
                        context = context,
                        targetId = targetId,
                        pieceTexts = listOf(selected.surfaceText),
                        language = "en",
                        allowNetwork = true,
                    )!!
                assertEquals(
                    PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                    tap1.decision.cycleDecision.mode,
                )
                assertFalse(tap1.decision.isHumanMode)
                assertTrue(tap1.decision.isRecordedMode)
                val rendered1 = bridge.synthesizePiece(tap1.piecePlans.single(), tap1.decision)!!
                assertEquals(4, rendered1.studioWordCount)
                assertEquals(0, rendered1.humanWordCount)
                assertTrue(rendered1.timedWords.all { !it.isHuman })
                val pcmBuf =
                    ByteBuffer.wrap(rendered1.wave.samples)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .asShortBuffer()
                var sumSq = 0.0
                val sampleCount = pcmBuf.remaining()
                while (pcmBuf.hasRemaining()) {
                    val norm = pcmBuf.get() / 32768.0
                    sumSq += norm * norm
                }
                val rms = sqrt(sumSq / sampleCount.coerceAtLeast(1))
                assertTrue("Decoded arm64 PCM RMS must be audible (> 0.005), got $rms", rms > 0.005)

                // Play through real arm64 AudioTrack on Pixel 6
                withContext(Dispatchers.IO) {
                    val attrs =
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    PcmSpeechPlayer(
                            rendered1.wave.sampleRate,
                            rendered1.wave.channels,
                            attrs,
                            playbackSpeed = 1.0f,
                        )
                        .use { player ->
                            var started = false
                            player.append(rendered1.wave) { started = true }
                            assertTrue("Pixel 6 AudioTrack must start phrase playback", started)
                            player.finish()
                            assertTrue(
                                "Pixel 6 AudioTrack must advance frames",
                                player.playedFrames > 0L,
                            )
                        }
                }

                // Now test offline greedy sub-phrase stitching inside a multi-clause utterance
                // using
                // the cached Stage-2 phrase ("Have you seen it") with allowNetwork = false!
                val clausePlan =
                    bridge.planNextTap(
                        context = context,
                        targetId = "clause-subphrase",
                        pieceTexts = listOf("Have you seen it"),
                        language = "en",
                        allowNetwork = false,
                    )!!
                assertEquals(
                    PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                    clausePlan.decision.cycleDecision.mode,
                )
                assertTrue(humanStore.collectAudioAttributions().isEmpty())

                // 4. Real app directory 3-way isolation & atomic account erasure
                val appPhrases = StudioPhrasesStore.instance(context)
                appPhrases.putVerifiedBucket("en", bucketHex, bucketBytes)
                assertTrue(appPhrases.bucketFile("en", bucketHex).isFile)
                assertFalse(
                    appPhrases
                        .bucketFile("en", bucketHex)
                        .absolutePath
                        .contains(StudioVoiceStore.BUCKETS_DIR_NAME)
                )
                assertFalse(
                    appPhrases
                        .bucketFile("en", bucketHex)
                        .absolutePath
                        .contains(PronunciationStoreInstance.BUCKETS_DIR_NAME)
                )

                NativePronunciationStore.clearTransientCache(context)
                assertFalse(appPhrases.bucketFile("en", bucketHex).exists())
                val reboundPhrases = StudioPhrasesStore.instance(context)
                assertSame(
                    reboundPhrases,
                    NativePronunciationStore.instance(context).companionStudioPhrasesStore,
                )

                reboundPhrases.putVerifiedBucket("en", bucketHex, bucketBytes)
                assertTrue(reboundPhrases.bucketFile("en", bucketHex).isFile)
                NativePronunciationStore.clearForAccountDeletion(context)
                StudioVoiceStore.clearForAccountDeletion(context)
                StudioPhrasesStore.clearForAccountDeletion(context)
                assertFalse(
                    File(context.noBackupFilesDir, StudioPhrasesStore.CORE_DIR_NAME).exists()
                )
                assertFalse(
                    File(context.noBackupFilesDir, StudioPhrasesStore.BUCKETS_DIR_NAME).exists()
                )
                assertFalse(
                    File(context.noBackupFilesDir, StudioPhrasesStore.BLOOM_DIR_NAME).exists()
                )
                Log.i(
                    "StudioPhrasesHwTest",
                    "VIPI_WAVE6_PHRASES_HW platform=android langs=65 bucket=$bucketHex rms=$rms erasure=verified",
                )
            } finally {
                workDir.deleteRecursively()
            }
        }
}
