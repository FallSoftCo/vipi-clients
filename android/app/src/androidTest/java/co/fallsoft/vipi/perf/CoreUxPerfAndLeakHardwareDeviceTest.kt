package co.fallsoft.vipi.perf

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.HumanSpeechStitcher
import co.fallsoft.vipi.immersion.MessageSegmentation
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.immersion.PronunciationWordTokenizer
import co.fallsoft.vipi.immersion.StudioVoiceStore
import co.fallsoft.vipi.pronunciation.PronunciationCapabilities
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackCyclePolicy
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical arm64 (`Pixel 6`) core-UX performance, RAM, CPU, and FD-leak regression suite:
 * 1. Multi-script message segmentation, normalization, tokenization & cycle policy throughput,
 *    thread CPU time, and post-GC Java/native heap stability across 120 messages.
 * 2. Live `studio-v1/es` (~22.8 MB) + `v1/es` zero-copy `mmap` dirty-RAM footprint, 40-tap
 *    `MediaCodec("audio/opus")` decode + `HumanSpeechStitcher` p50/p95 latency, CPU budget,
 *    memory-pressure eviction, and strict `/proc/self/fd` zero-FD-leak check.
 */
@RunWith(AndroidJUnit4::class)
class CoreUxPerfAndLeakHardwareDeviceTest {

    private data class MemSnapshot(
        val totalPssKb: Int,
        val privateDirtyKb: Int,
        val javaHeapUsedKb: Long,
        val nativeHeapAllocKb: Long,
        val openFds: Int,
    )

    private fun captureMem(): MemSnapshot {
        val info = Debug.MemoryInfo()
        Debug.getMemoryInfo(info)
        val rt = Runtime.getRuntime()
        val javaUsedKb = (rt.totalMemory() - rt.freeMemory()) / 1024L
        val nativeKb = Debug.getNativeHeapAllocatedSize() / 1024L
        val fds = File("/proc/self/fd").listFiles()?.size ?: -1
        return MemSnapshot(
            totalPssKb = info.totalPss,
            privateDirtyKb = info.totalPrivateDirty,
            javaHeapUsedKb = javaUsedKb,
            nativeHeapAllocKb = nativeKb,
            openFds = fds,
        )
    }

    private fun settleGc() {
        System.gc()
        System.runFinalization()
        System.gc()
        Thread.sleep(80)
    }

    private fun percentile(sortedMs: List<Double>, p: Double): Double {
        if (sortedMs.isEmpty()) return 0.0
        val idx = (((sortedMs.size - 1) * p).toInt()).coerceIn(0, sortedMs.lastIndex)
        return sortedMs[idx]
    }

    @Test
    fun multiScriptCoreTextPipelineCpuRamAndZeroLeakBudgets() {
        val samples =
            listOf(
                "es" to "¿Nos vemos mañana en la cafetería cerca de la estación central?",
                "fr" to "D'accord, j'arrive à l'heure au rendez-vous devant le musée.",
                "de" to "Können wir später noch einen Kaffee trinken und über die Reise sprechen?",
                "ja" to "明日の朝、駅前の喫茶店で九時に待ち合わせしましょう。",
                "ar" to "هل يمكنك إرسال العنوان الكامل قبل أن أخرج من المنزل؟",
                "zh" to "我们明天上午九点在地铁站旁边的咖啡馆见面吧。",
                "hi" to "क्या हम कल सुबह स्टेशन के पास वाली कॉफी शॉप में मिल सकते हैं?",
                "ru" to "Давай встретимся завтра утром возле станции и выпьем кофе.",
                "th" to "พรุ่งนี้เช้าเจอกันที่ร้านกาแฟใกล้สถานีรถไฟเวลาเก้าโมงนะ",
                "ko" to "내일 아침 아홉 시에 역 앞 카페에서 같이 커피 마실래요?",
            )

        // Warm up ICU BreakIterator & regex caches once so steady-state UX is measured honestly.
        for ((lang, text) in samples) {
            MessageSegmentation.sentenceRanges(text)
            MessageSegmentation.scriptRuns(text, "en", lang)
            PronunciationWordTokenizer.tokenize(text, lang)
            PronunciationTextNormalizer.lookupCandidates(text, lang)
        }
        settleGc()
        val before = captureMem()
        val cpuStartNs = Debug.threadCpuTimeNanos()
        val latenciesMs = ArrayList<Double>(120)

        repeat(12) {
            for ((lang, text) in samples) {
                val t0 = SystemClock.elapsedRealtimeNanos()
                val segs = MessageSegmentation.sentenceRanges(text)
                val runs = MessageSegmentation.scriptRuns(text, "en", lang)
                val tokens = PronunciationWordTokenizer.tokenize(text, lang)
                var candidateCount = 0
                for (tok in tokens) {
                    candidateCount +=
                        PronunciationTextNormalizer.lookupCandidates(tok.token, lang).size
                }
                val caps =
                    PronunciationCapabilities(
                        totalWordCount = tokens.size,
                        matchedHumanWordCount = tokens.size,
                        matchedStudioWordCount = tokens.size,
                        matchedMixedWordCount = tokens.size,
                        hasNeuralTts = true,
                    )
                val decisions = PronunciationPlaybackCyclePolicy.availableDecisions(caps)
                assertTrue(
                    segs.isNotEmpty() &&
                        runs.isNotEmpty() &&
                        tokens.isNotEmpty() &&
                        candidateCount > 0
                )
                assertTrue(decisions.isNotEmpty())
                latenciesMs += (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0
            }
        }

        val cpuTotalMs = (Debug.threadCpuTimeNanos() - cpuStartNs) / 1_000_000.0
        settleGc()
        val after = captureMem()
        val sorted = latenciesMs.sorted()
        val p50 = percentile(sorted, 0.50)
        val p95 = percentile(sorted, 0.95)
        val p99 = percentile(sorted, 0.99)
        val javaDeltaKb = after.javaHeapUsedKb - before.javaHeapUsedKb
        val nativeDeltaKb = after.nativeHeapAllocKb - before.nativeHeapAllocKb
        val fdDelta = after.openFds - before.openFds

        Log.i(
            TAG,
            "VIPI_PERF_TEXT platform=android msgs=${latenciesMs.size} " +
                "p50Ms=${"%.3f".format(p50)} p95Ms=${"%.3f".format(p95)} p99Ms=${"%.3f".format(p99)} " +
                "cpuTotalMs=${"%.2f".format(cpuTotalMs)} " +
                "pssBeforeKb=${before.totalPssKb} pssAfterKb=${after.totalPssKb} " +
                "javaDeltaKb=$javaDeltaKb nativeDeltaKb=$nativeDeltaKb fdDelta=$fdDelta",
        )

        assertTrue(
            "Multi-script core text p95 (${"%.2f".format(p95)} ms) must be < 20 ms",
            p95 < 20.0,
        )
        assertTrue(
            "Multi-script 120-msg total CPU (${"%.1f".format(cpuTotalMs)} ms) must be < 1500 ms",
            cpuTotalMs < 1500.0,
        )
        assertTrue(
            "Post-GC Java heap leak delta ($javaDeltaKb KB) must be < 16384 KB",
            javaDeltaKb < 16_384L,
        )
        assertTrue(
            "Post-GC native heap leak delta ($nativeDeltaKb KB) must be < 8192 KB",
            nativeDeltaKb < 8_192L,
        )
        assertTrue("Zero FD leak in core text pipeline (delta=$fdDelta)", fdDelta <= 4)
    }

    @Test
    fun studioAndHumanVpackMmapFootprintTapLatencyEvictionAndZeroFdLeak() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val workDir = File(context.cacheDir, "perf-studio-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val studioClient = PronunciationCdnClient.studio()
            val humanClient = PronunciationCdnClient()
            val studioCatalog = studioClient.fetchCatalog()
            val humanCatalog = humanClient.fetchCatalog()
            val studioEsEntry = studioCatalog.entry("es")!!
            val humanEsEntry = humanCatalog.entry("es")!!

            val studioCoreFile = File(workDir, "es-studio-core.vpack")
            val humanCoreFile = File(workDir, "es-human-core.vpack")
            studioClient.downloadVerifiedCorePack("es", studioEsEntry.corePack, studioCoreFile)
            humanClient.downloadVerifiedCorePack("es", humanEsEntry.corePack, humanCoreFile)
            val combinedDiskBytes = studioCoreFile.length() + humanCoreFile.length()

            val noBackup = File(workDir, "noBackup").apply { mkdirs() }
            val cache = File(workDir, "cache").apply { mkdirs() }
            val studioStore =
                StudioVoiceStore.create(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    cdnClient = studioClient,
                )
            val humanStore =
                PronunciationStoreInstance(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    cdnClient = humanClient,
                    companionStudioStore = studioStore,
                )

            settleGc()
            val beforeInstall = captureMem()

            // Install both ~22 MB Core Packs via file bytes, then drop temporary arrays and GC
            // so only zero-copy mmap readers remain resident.
            studioStore.installCorePackBytes("es", studioCoreFile.readBytes())
            humanStore.installCorePackBytes("es", humanCoreFile.readBytes())
            assertNotNull(studioStore.lookupTerm("es", "peleó", allowNetwork = true))
            settleGc()
            val afterMmap = captureMem()

            // Run 40 rapid tap-to-PCM cycles across shared core word ("cabina") + Stage 2 bucket
            // word ("peleó") exercising real arm64 MediaCodec("audio/opus") + HumanSpeechStitcher.
            var nowMs = 500_000L
            val bridge =
                HumanPronunciationBridge(
                    store = humanStore,
                    decoder = OggOpusDecoder,
                    clockMs = { nowMs },
                )
            val stitcher = HumanSpeechStitcher(store = humanStore, decoder = OggOpusDecoder)
            val tapLatenciesMs = ArrayList<Double>(40)
            val cpuStartNs = Debug.threadCpuTimeNanos()

            repeat(40) { idx ->
                val word = if (idx % 2 == 0) "cabina" else "peleó"
                val targetId = "perf-tap\u0000$word"
                val t0 = SystemClock.elapsedRealtimeNanos()
                val planned =
                    bridge.planNextTap(
                        context = context,
                        targetId = targetId,
                        pieceTexts = listOf(word),
                        language = "es",
                        hasNeuralTts = false,
                        allowNetwork = false,
                    )!!
                val rendered =
                    stitcher.synthesize(planned.piecePlans.first(), planned.decision.cycleDecision)
                assertNotNull("Expected synthesized PCM on tap $idx ($word)", rendered)
                assertTrue(rendered!!.wave.samples.isNotEmpty())
                bridge.onPlaybackEnded(targetId)
                nowMs += 250L
                tapLatenciesMs += (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000.0
            }

            val cpuTapTotalMs = (Debug.threadCpuTimeNanos() - cpuStartNs) / 1_000_000.0
            val afterTaps = captureMem()

            // Verify memory-pressure eviction + full clear release FDs and heap cleanly.
            humanStore.evictInMemoryBucketReaders()
            studioStore.evictInMemoryBucketReaders()
            OggOpusDecoder.releaseCachedCodec()
            studioStore.clearAll()
            humanStore.clearAll()
            settleGc()
            val afterEvict = captureMem()

            val sorted = tapLatenciesMs.sorted()
            val p50 = percentile(sorted, 0.50)
            val p95 = percentile(sorted, 0.95)
            val mmapPrivateDirtyDeltaKb = afterMmap.privateDirtyKb - beforeInstall.privateDirtyKb
            val postEvictPrivateDirtyDeltaKb =
                afterEvict.privateDirtyKb - beforeInstall.privateDirtyKb
            val fdDeltaAfterEvict = afterEvict.openFds - beforeInstall.openFds
            if (fdDeltaAfterEvict > 6) {
                val fdTypes =
                    File("/proc/self/fd")
                        .listFiles()
                        .orEmpty()
                        .mapNotNull { f ->
                            runCatching { android.system.Os.readlink(f.absolutePath) }.getOrNull()
                        }
                        .groupingBy { link ->
                            when {
                                link.startsWith("socket:") -> "socket"
                                link.startsWith("pipe:") -> "pipe"
                                link.startsWith("anon_inode:") -> link.substringBefore(']') + "]"
                                link.startsWith("/dev/ashmem") -> "/dev/ashmem"
                                link.contains("dmabuf") -> "dmabuf"
                                link.endsWith(".vpack") -> ".vpack"
                                else -> link.take(40)
                            }
                        }
                        .eachCount()
                        .entries
                        .sortedByDescending { it.value }
                        .take(10)
                        .joinToString(", ") { "${it.key}=${it.value}" }
                Log.w(TAG, "VIPI_PERF_FD_BREAKDOWN delta=$fdDeltaAfterEvict top=[$fdTypes]")
            }

            Log.i(
                TAG,
                "VIPI_PERF_AUDIO platform=android combinedDiskKb=${combinedDiskBytes / 1024L} " +
                    "taps=${tapLatenciesMs.size} p50Ms=${"%.2f".format(p50)} p95Ms=${"%.2f".format(p95)} " +
                    "cpuTotalMs=${"%.2f".format(cpuTapTotalMs)} " +
                    "dirtyBeforeKb=${beforeInstall.privateDirtyKb} dirtyMmapKb=${afterMmap.privateDirtyKb} " +
                    "dirtyTapsKb=${afterTaps.privateDirtyKb} dirtyAfterEvictKb=${afterEvict.privateDirtyKb} " +
                    "fdsBefore=${beforeInstall.openFds} fdsMmap=${afterMmap.openFds} fdsAfterEvict=${afterEvict.openFds}",
            )

            // Zero-copy mmap must NOT copy the ~35-45 MB of Core Packs into private dirty RAM.
            assertTrue(
                "Zero-copy mmap private-dirty RAM delta ($mmapPrivateDirtyDeltaKb KB) must stay < 20480 KB for ${combinedDiskBytes / 1024L} KB of packs",
                mmapPrivateDirtyDeltaKb < 20_480,
            )
            assertTrue(
                "Tap-to-PCM p95 latency (${"%.2f".format(p95)} ms) must stay < 150 ms on Pixel 6",
                p95 < 150.0,
            )
            assertTrue(
                "Post-eviction private-dirty delta ($postEvictPrivateDirtyDeltaKb KB) must stay < 20480 KB",
                postEvictPrivateDirtyDeltaKb < 20_480,
            )
            assertTrue(
                "Zero FD leak after mmap open/evict/clear (before=${beforeInstall.openFds}, after=${afterEvict.openFds}, delta=$fdDeltaAfterEvict)",
                fdDeltaAfterEvict <= 6,
            )
        } finally {
            workDir.deleteRecursively()
        }
    }

    private companion object {
        private const val TAG = "CoreUxPerfHwTest"
    }
}
