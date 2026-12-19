package co.fallsoft.vipi.speech

import co.fallsoft.vipi.media.SdpAudioPolicy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic JVM unit tests covering RC3 speech-timing hardening in [DeepSpeechTiming] and
 * canonical symmetric DTLS SAS derivation in [SdpAudioPolicy].
 */
class DeepSpeechTimingTest {

    private fun pcmWaveWithRuns(
        sampleRate: Int,
        totalFrames: Int,
        voicedRuns: List<IntRange>,
        marks: List<SpeechMark> = emptyList(),
    ): PcmWave {
        val buf = ByteBuffer.allocate(totalFrames * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (frame in 0 until totalFrames) {
            val active = voicedRuns.any { frame in it }
            val sample =
                if (active) {
                    (sin(2.0 * PI * 320.0 * frame / sampleRate) * 14_000.0).roundToInt().toShort()
                } else {
                    0
                }
            buf.putShort(sample)
        }
        return PcmWave(sampleRate = sampleRate, channels = 1, samples = buf.array(), marks = marks)
    }

    private fun wordRanges(text: String): List<IntRange> =
        Regex("[\\p{L}\\p{N}]+").findAll(text).map { it.range }.toList()

    @Test
    fun validNativeOnRangeStartMarksAreAcceptedAndPreservedAsNative() {
        val sampleRate = 16_000
        val text = "hello world again today"
        val words = wordRanges(text)
        // 4 voiced runs separated by clear silence gaps (~2.0s total).
        val runs =
            listOf(
                1_600..5_600,
                8_000..12_000,
                14_400..18_400,
                20_800..26_400,
            )
        val marks = words.mapIndexed { idx, r ->
            SpeechMark(r.first, r.last + 1, runs[idx].first)
        }
        val wave =
            pcmWaveWithRuns(sampleRate, totalFrames = 28_800, voicedRuns = runs, marks = marks)

        val validated = DeepSpeechTiming.validateReportedMarks(text, marks, wave)
        assertEquals(0, validated.rejectedCount)
        assertEquals(marks, validated.marks)

        val cues = DeepSpeechTiming.cues(text, words, wave).filter { it.range != null }
        assertEquals(words.size, cues.size)
        assertTrue("Valid onRangeStart marks should emit native=true cues", cues.all { it.native })
        for (i in words.indices) {
            assertEquals(runs[i].first, cues[i].frame)
            assertEquals(words[i], cues[i].range)
        }
    }

    @Test
    fun byteOffsetDoubledMarksOverflowRejectsEntireListInsteadOfDroppingSecondHalf() {
        val sampleRate = 16_000
        val text = "alpha bravo gamma delta"
        val words = wordRanges(text)
        val runs =
            listOf(
                1_600..5_600,
                9_600..13_600,
                17_600..21_600,
                25_600..29_600,
            )
        val totalFrames = 32_000
        // Simulate OEM TTS engine reporting byte offsets (2 * frame): first two fit < totalFrames,
        // last two overflow >= totalFrames.
        val byteOffsetMarks = words.mapIndexed { idx, r ->
            SpeechMark(r.first, r.last + 1, runs[idx].first * 2)
        }
        assertTrue(byteOffsetMarks[0].frame < totalFrames)
        assertTrue(byteOffsetMarks[1].frame < totalFrames)
        assertTrue(byteOffsetMarks[2].frame >= totalFrames)
        assertTrue(byteOffsetMarks[3].frame >= totalFrames)

        val wave =
            pcmWaveWithRuns(
                sampleRate,
                totalFrames = totalFrames,
                voicedRuns = runs,
                marks = byteOffsetMarks,
            )
        val validated = DeepSpeechTiming.validateReportedMarks(text, byteOffsetMarks, wave)
        assertTrue(
            "Any byte-offset overflow must reject the entire mark list",
            validated.marks.isEmpty(),
        )
        assertEquals(byteOffsetMarks.size, validated.rejectedCount)

        val cues = DeepSpeechTiming.cues(text, words, wave).filter { it.range != null }
        assertEquals(words.size, cues.size)
        assertTrue("Must fall back cleanly to voiced-run interpolation", cues.none { it.native })
        // Last word must land in the final voiced run, NOT be compressed into the first half.
        assertTrue(
            "Last word cue ${cues.last().frame} should land in final voiced run ${runs.last()}",
            cues.last().frame in runs.last().first..runs.last().last,
        )
    }

    @Test
    fun utf16CharOffsetMarksRejectEntireListAndFallBackToVoicedRuns() {
        val sampleRate = 16_000
        val text = "bonjour tout le monde"
        val words = wordRanges(text)
        val runs = listOf(1_600..24_000)
        // Corrupt engine reporting UTF-16 character offsets (0, 8, 13, 16) as frame indices.
        val charOffsetMarks = words.map { r -> SpeechMark(r.first, r.last + 1, r.first) }
        val wave =
            pcmWaveWithRuns(
                sampleRate,
                totalFrames = 26_000,
                voicedRuns = runs,
                marks = charOffsetMarks,
            )

        val validated = DeepSpeechTiming.validateReportedMarks(text, charOffsetMarks, wave)
        assertTrue(validated.marks.isEmpty())
        assertEquals(charOffsetMarks.size, validated.rejectedCount)

        val cues = DeepSpeechTiming.cues(text, words, wave).filter { it.range != null }
        assertEquals(words.size, cues.size)
        assertTrue(cues.none { it.native })
        assertTrue(cues.last().frame > 10_000)
    }

    @Test
    fun millisecondOffsetMarksOnSingleAndMultiRunAudioRejectEntireList() {
        val sampleRate = 16_000
        val text = "one two three four"
        val words = wordRanges(text)
        // Millisecond timestamps (0, 400, 900, 1400) on 2.0s 16 kHz audio (32_000 frames).
        val msMarks =
            listOf(
                SpeechMark(words[0].first, words[0].last + 1, 0),
                SpeechMark(words[1].first, words[1].last + 1, 400),
                SpeechMark(words[2].first, words[2].last + 1, 900),
                SpeechMark(words[3].first, words[3].last + 1, 1_400),
            )

        // Multi-run audio: lastAudibleRun.first = 22_000 -> 1400 < 22_000 * 0.35
        val multiRuns = listOf(1_600..6_000, 8_000..13_000, 15_000..20_000, 22_000..29_000)
        val multiWave =
            pcmWaveWithRuns(
                sampleRate,
                totalFrames = 32_000,
                voicedRuns = multiRuns,
                marks = msMarks,
            )
        assertTrue(DeepSpeechTiming.validateReportedMarks(text, msMarks, multiWave).marks.isEmpty())
        val multiCues = DeepSpeechTiming.cues(text, words, multiWave).filter { it.range != null }
        assertTrue(multiCues.none { it.native })

        // Single continuous voiced run: voicedStart = 1_600, voicedSpan = 27_400 -> 1400 < 1600 +
        // 4110
        val singleRun = listOf(1_600..29_000)
        val singleWave =
            pcmWaveWithRuns(
                sampleRate,
                totalFrames = 32_000,
                voicedRuns = singleRun,
                marks = msMarks,
            )
        assertTrue(
            DeepSpeechTiming.validateReportedMarks(text, msMarks, singleWave).marks.isEmpty()
        )
        val singleCues = DeepSpeechTiming.cues(text, words, singleWave).filter { it.range != null }
        assertTrue(singleCues.none { it.native })
        assertTrue(singleCues.last().frame > 15_000)
    }

    @Test
    fun syntheticAndDeadSilenceMarksNeverBypassVoicedRunAlignment() {
        val sampleRate = 16_000
        val text = "first second third"
        val words = wordRanges(text)
        // Long leading silence (6400 frames = 400ms) before speech starts.
        val runs = listOf(6_400..12_800, 19_200..26_000)

        // 1. Marks flagged synthetic=true must ALWAYS be rejected by validateReportedMarks & cues.
        val syntheticMarks =
            listOf(
                SpeechMark(words[0].first, words[0].last + 1, 6_400, synthetic = true),
                SpeechMark(words[1].first, words[1].last + 1, 9_600, synthetic = true),
                SpeechMark(words[2].first, words[2].last + 1, 19_200, synthetic = true),
            )
        val synthWave =
            pcmWaveWithRuns(
                sampleRate,
                totalFrames = 28_000,
                voicedRuns = runs,
                marks = syntheticMarks,
            )
        assertTrue(
            DeepSpeechTiming.validateReportedMarks(text, syntheticMarks, synthWave).marks.isEmpty()
        )
        val synthCues = DeepSpeechTiming.cues(text, words, synthWave).filter { it.range != null }
        assertEquals(words.size, synthCues.size)
        assertTrue("Synthetic marks must never emit native=true", synthCues.none { it.native })

        // 2. Marks placed in dead silence (frame 0 when voiced run starts at 6400, >120ms lead-in)
        // must not bypass voiced-run alignment.
        val deadSilenceMarks =
            listOf(
                SpeechMark(words[0].first, words[0].last + 1, 0),
                SpeechMark(words[1].first, words[1].last + 1, 14_500),
                SpeechMark(words[2].first, words[2].last + 1, 20_000),
            )
        val silenceWave =
            pcmWaveWithRuns(
                sampleRate,
                totalFrames = 28_000,
                voicedRuns = runs,
                marks = deadSilenceMarks,
            )
        val silenceCues =
            DeepSpeechTiming.cues(text, words, silenceWave).filter { it.range != null }
        assertEquals(words.size, silenceCues.size)
        assertTrue(
            "Marks sitting in dead silence must fall back to voiced-run interpolation",
            silenceCues.none { it.native },
        )
        assertTrue(
            "First interpolated cue must align to voiced onset, not frame 0 silence",
            silenceCues.first().frame >= 6_000,
        )
    }

    @Test
    fun symmetricDtlsSasIsOrderIndependentCaseInsensitiveAndFailsClosedOnMalformedInput() {
        val fpA =
            "dc:e8:2b:cf:11:22:33:44:55:66:77:88:99:aa:bb:cc:dd:ee:ff:00:01:02:03:04:05:06:07:08:09:0a:0b:0c"
        val fpB =
            "C6:25:D3:1E:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:10:20:30:40:50:60:70:80:90:A0:B0:C0"

        val sasAB = SdpAudioPolicy.symmetricPairSas(fpA, fpB)
        val sasBA = SdpAudioPolicy.symmetricPairSas(fpB, fpA)
        assertEquals("07:81:80:72", sasAB)
        assertEquals(sasAB, sasBA)

        // Single-side fallback during dialing/ringing uses 4-byte prefix; both sides upgrade to
        // SAS.
        assertEquals("DC:E8:2B:CF", SdpAudioPolicy.resolveCallSasPrefix(fpA, null))
        assertEquals("DC:E8:2B:CF", SdpAudioPolicy.resolveCallSasPrefix(null, fpA))
        assertEquals("07:81:80:72", SdpAudioPolicy.resolveCallSasPrefix(fpA, fpB))
        assertEquals("07:81:80:72", SdpAudioPolicy.resolveCallSasPrefix(fpB, fpA))

        // SDP helper matches symmetric pair SAS regardless of offer/answer order.
        val sdpA =
            "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=ice-ufrag:a\r\na=ice-pwd:1234567890\r\na=fingerprint:sha-256 $fpA\r\n"
        val sdpB =
            "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=ice-ufrag:b\r\na=ice-pwd:1234567890\r\na=fingerprint:sha-256 $fpB\r\n"
        assertEquals("07:81:80:72", SdpAudioPolicy.symmetricPairSasFromSdps(sdpA, sdpB))
        assertEquals("07:81:80:72", SdpAudioPolicy.symmetricPairSasFromSdps(sdpB, sdpA))
        assertNotNull(SdpAudioPolicy.normalizedDtlsFingerprint(sdpA))

        // Malformed or truncated fingerprints fail closed.
        assertNull(SdpAudioPolicy.symmetricPairSas("DC:E8:2B:CF", fpB))
        assertNull(SdpAudioPolicy.symmetricPairSas("not-a-fingerprint", fpB))
        assertNull(SdpAudioPolicy.resolveCallSasPrefix("bad", null))
        assertFalse(SdpAudioPolicy.normalizeFingerprintValue("ZZ:11:22:33") != null)
    }
}
