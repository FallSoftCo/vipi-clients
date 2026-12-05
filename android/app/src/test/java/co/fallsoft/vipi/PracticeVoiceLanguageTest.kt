package co.fallsoft.vipi

import co.fallsoft.vipi.speech.PcmNormalization
import co.fallsoft.vipi.speech.PcmWave
import co.fallsoft.vipi.speech.practiceVoiceLanguage
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PracticeVoiceLanguageTest {
    @Test
    fun mandarinMatchesTheDisplayedPinyin() {
        for (tag in
            listOf(
                "cmn",
                "cmn-HK",
                "zh-cmn-Hans-CN",
                "zh-CN",
                "zh-Hans-SG",
                "zh-TW",
                "zh-Hant-TW",
            )) {
            assertEquals(tag, "zh", practiceVoiceLanguage(Locale.forLanguageTag(tag)))
        }
        for (tag in
            listOf(
                "zh",
                "zh-Hant",
                "zh-Hans",
                "zh-HK",
                "zh-Hant-HK",
                "zh-MO",
                "yue",
                "zh-yue-CN",
                "wuu-CN",
                "zh-gan-CN",
                "zh-CN-x-regional",
            )) {
            assertNotEquals(tag, "zh", practiceVoiceLanguage(Locale.forLanguageTag(tag)))
        }
        assertEquals("es", practiceVoiceLanguage(Locale.forLanguageTag("es-MX")))
    }

    @Test
    fun pcmNormalizationPreservesRateChannelsAndDuration() {
        val passthrough = PcmWave(24_000, 1, ByteArray(4_800) { (it % 17).toByte() })
        val direct = PcmNormalization.normalize(passthrough)
        assertEquals(24_000, direct.sampleRate)
        assertEquals(1, direct.channels)
        assertEquals(4_800, direct.samples.size)

        // 48 kHz stereo -> 24 kHz mono should produce ~half the frame count per channel (quarter
        // bytes).
        val stereoFrames = 4_800
        val stereo = ByteArray(stereoFrames * 4)
        for (i in 0 until stereoFrames) {
            val sample = (kotlin.math.sin(i * 0.05) * 12_000).toInt().toShort()
            val at = i * 4
            stereo[at] = sample.toByte()
            stereo[at + 1] = (sample.toInt() shr 8).toByte()
            stereo[at + 2] = stereo[at]
            stereo[at + 3] = stereo[at + 1]
        }
        val normalized = PcmNormalization.normalize(PcmWave(48_000, 2, stereo))
        assertEquals(24_000, normalized.sampleRate)
        assertEquals(1, normalized.channels)
        assertEquals(4_800, normalized.samples.size)
    }
}
