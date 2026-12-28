package co.fallsoft.vipi.media

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VoiceWaveformExtractorUnitTest {

    @Before
    fun setUp() {
        VoiceWaveformCache.clearAll()
    }

    @Test
    fun deterministicSpeechWaveformIsBoundedNonFlatAndStable() {
        val a1 = deterministicSpeechWaveform("att-alpha", 12_500L)
        val a2 = deterministicSpeechWaveform("att-alpha", 12_500L)
        val b = deterministicSpeechWaveform("att-beta", 12_500L)
        val c = deterministicSpeechWaveform("att-alpha", 4_200L)

        assertEquals(VOICE_NOTE_WAVEFORM_BARS, a1.size)
        assertEquals(a1, a2)
        assertNotEquals(a1, b)
        assertNotEquals(a1, c)

        for (bar in a1) {
            assertTrue("bar $bar must be finite", bar.isFinite())
            assertTrue("bar $bar must be >= 0.14", bar >= VOICE_WAVEFORM_MIN_BAR)
            assertTrue("bar $bar must be <= 1.0", bar <= VOICE_WAVEFORM_MAX_BAR)
        }

        val minBar = a1.minOrNull()!!
        val maxBar = a1.maxOrNull()!!
        assertTrue(
            "fallback must never be a flat line (range=${maxBar - minBar})",
            maxBar - minBar >= 0.35f,
        )
    }

    @Test
    fun downsamplePcmToBarsHandlesSilenceAndLoudSegments() {
        val silence = FloatArray(1024) { 0f }
        val silentBars = downsamplePcmToBars(silence)
        assertEquals(VOICE_NOTE_WAVEFORM_BARS, silentBars.size)
        assertTrue(silentBars.all { it == VOICE_WAVEFORM_MIN_BAR })

        // Quiet first half, loud second half.
        val samples =
            FloatArray(3600) { i ->
                val env = if (i < 1800) 0.08f else 0.9f
                (env * sin(i * 0.2)).toFloat()
            }
        val bars = downsamplePcmToBars(samples)
        assertEquals(VOICE_NOTE_WAVEFORM_BARS, bars.size)
        assertTrue(bars.all { it in VOICE_WAVEFORM_MIN_BAR..VOICE_WAVEFORM_MAX_BAR })
        val firstHalfAvg = bars.take(16).average()
        val secondHalfAvg = bars.drop(20).average()
        assertTrue(
            "loud second half ($secondHalfAvg) must exceed quiet first half ($firstHalfAvg)",
            secondHalfAvg > firstHalfAvg + 0.25,
        )
    }

    @Test
    fun pcmAccumulatorSupportsPcm16AndFloatInterleavedChannels() {
        val acc16 = PcmWaveformAccumulator(barCount = 36)
        acc16.configureExpectedSamples(720L)
        val buf16 = ByteBuffer.allocate(720 * 2 * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (frame in 0 until 720) {
            val amp = if (frame < 360) 1000 else 28000
            buf16.putShort(amp.toShort()) // Left channel
            buf16.putShort(0.toShort()) // Right channel (ignored)
        }
        buf16.flip()
        acc16.addPcm16Le(buf16, channelCount = 2)
        val bars16 = acc16.toNormalizedBars()
        assertEquals(36, bars16.size)
        assertTrue(bars16.drop(20).average() > bars16.take(16).average() + 0.4)

        val accF = PcmWaveformAccumulator(barCount = 36)
        accF.configureExpectedSamples(360L)
        val bufF = ByteBuffer.allocate(360 * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (frame in 0 until 360) {
            val v = if (frame == 180) Float.NaN else if (frame < 180) 0.1f else 0.9f
            bufF.putFloat(v)
        }
        bufF.flip()
        accF.addPcmFloatLe(bufF, channelCount = 1)
        val barsF = accF.toNormalizedBars()
        assertEquals(36, barsF.size)
        assertTrue(
            barsF.all { it.isFinite() && it in VOICE_WAVEFORM_MIN_BAR..VOICE_WAVEFORM_MAX_BAR }
        )
    }

    @Test
    fun normalizeWaveformPeaksResamplesAndClamps() {
        assertTrue(normalizeWaveformPeaks(emptyList()).all { it == VOICE_WAVEFORM_MIN_BAR })
        val peaks = listOf(0f, 0.2f, 0.5f, 1.5f, Float.NaN, 0.8f, 0.1f)
        val normalized = normalizeWaveformPeaks(peaks, 36)
        assertEquals(36, normalized.size)
        assertTrue(
            normalized.all { it.isFinite() && it in VOICE_WAVEFORM_MIN_BAR..VOICE_WAVEFORM_MAX_BAR }
        )
    }

    @Test
    fun waveformJsonRoundTripsAndRejectsMalformedPayloads() {
        val original = deterministicSpeechWaveform("json-test", 8_000L)
        val encoded = encodeWaveformJson(original)
        val decoded = decodeWaveformJson(encoded)
        assertNotNull(decoded)
        assertEquals(original.size, decoded!!.size)
        for (i in original.indices) {
            assertEquals(original[i], decoded[i], 0.002f)
        }
        assertNull(decodeWaveformJson("{}"))
        assertNull(decodeWaveformJson("""{"v":2,"b":[200]}"""))
        assertNull(decodeWaveformJson("""{"v":1,"b":[]}"""))
        assertNull(decodeWaveformJson("""{"v":1,"b":[2000]}"""))
    }

    @Test
    fun cacheSupportsLruEvictionClearAllAndPurgeEpoch() {
        val sample = List(36) { 0.5f }
        assertTrue(VoiceWaveformCache.put("att-1", sample))
        assertEquals(sample, VoiceWaveformCache.get("att-1"))

        val staleToken = VoiceWaveformCache.currentDeletionToken()
        VoiceWaveformCache.clearAll()
        assertNull(VoiceWaveformCache.get("att-1"))
        assertEquals(0, VoiceWaveformCache.size())

        // Stale in-flight write captured before clearAll must be rejected.
        assertFalse(VoiceWaveformCache.put("att-stale", sample, startedAtToken = staleToken))
        assertNull(VoiceWaveformCache.get("att-stale"))

        // Verify bounded LRU eviction at 256 entries.
        for (i in 0 until 270) {
            VoiceWaveformCache.put("lru-$i", sample)
        }
        assertEquals(256, VoiceWaveformCache.size())
        assertNull(VoiceWaveformCache.get("lru-0"))
        assertNotNull(VoiceWaveformCache.get("lru-269"))

        // Single-item remove rejects stale writes for that id only.
        val beforeRemove = VoiceWaveformCache.currentDeletionToken()
        VoiceWaveformCache.remove("lru-269")
        assertNull(VoiceWaveformCache.get("lru-269"))
        assertFalse(VoiceWaveformCache.put("lru-269", sample, startedAtToken = beforeRemove))
        assertTrue(VoiceWaveformCache.put("other-ok", sample, startedAtToken = beforeRemove))
    }

    @Test
    fun dynamicFallbackCompactsInsteadOfClampingWhenExpectedSamplesUnknown() {
        val acc = PcmWaveformAccumulator(barCount = 36)
        // Feed quiet first half then loud second half without calling configureExpectedSamples.
        val total = 40_000
        val buf = ByteBuffer.allocate(total * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until total) {
            val amp = if (i < total / 2) 1_200 else 28_000
            buf.putShort(amp.toShort())
        }
        buf.flip()
        acc.addPcm16Le(buf, channelCount = 1)
        val bars = acc.toNormalizedBars()
        assertEquals(36, bars.size)
        val firstQuarter = bars.take(9).average()
        val lastQuarter = bars.takeLast(9).average()
        assertTrue(
            "loud tail ($lastQuarter) must exceed quiet head ($firstQuarter) after dynamic compaction",
            lastQuarter > firstQuarter + 0.35,
        )
    }

    @Test
    fun scrubHelpersRespectRtlAndNonFiniteInputs() {
        assertEquals(0f, clampScrubFraction(-1f), 0f)
        assertEquals(1f, clampScrubFraction(2f), 0f)
        assertEquals(0f, clampScrubFraction(Float.NaN), 0f)
        assertEquals(0.25f, scrubFractionFromPointerX(25f, 100f, rtl = false), 0.001f)
        assertEquals(0.75f, scrubFractionFromPointerX(25f, 100f, rtl = true), 0.001f)
        assertEquals(0f, scrubFractionFromPointerX(10f, 0f, rtl = false), 0f)
        assertEquals(0f, scrubFractionFromPointerX(Float.POSITIVE_INFINITY, 100f, rtl = false), 0f)
    }
}
