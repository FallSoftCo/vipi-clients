package co.fallsoft.vipi

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.immersion.BergamotCatalog
import co.fallsoft.vipi.immersion.BergamotNative
import co.fallsoft.vipi.immersion.OnboardingPreviewSource
import co.fallsoft.vipi.immersion.PracticeOptions
import co.fallsoft.vipi.immersion.installedPracticeCode
import co.fallsoft.vipi.immersion.installedPracticeVoices
import co.fallsoft.vipi.immersion.restoredLanguagePair
import co.fallsoft.vipi.immersion.translationCode
import co.fallsoft.vipi.immersion.translationCodes
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import co.fallsoft.vipi.readings.FullMessageReadings
import co.fallsoft.vipi.speech.NeuralVoiceCatalog
import co.fallsoft.vipi.speech.PermissiveIpaPhonemizer
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ExpandedLanguageDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun pickerMatchesReadingAndActualOfflineVoiceWhileKeepingSavedTargets() = runBlocking {
        assertEquals("en" to "fa", restoredLanguagePair(null, "fa", "en-US"))
        assertEquals("he" to "en", restoredLanguagePair("iw", null, "en-US"))
        assertEquals("es" to "en", restoredLanguagePair(null, "en", "en-US"))
        assertEquals("no" to "tl", restoredLanguagePair("nb", "fil", "es-MX"))
        val neural = NeuralVoiceCatalog.availableLanguages
        val installed = withContext(Dispatchers.Main) { installedPracticeVoices(context) }
        val bergamotExtras =
            if (BergamotNative.isAvailable) BergamotCatalog.BERGAMOT_ONLY_CODES else emptySet()
        val held = setOf("he", "fa", "ur", "th")
        assertEquals(59 + bergamotExtras.size, translationCodes.size)
        assertEquals(20, neural.size)
        assertTrue("sw" in neural)
        assertTrue("gl" in neural)
        assertEquals(
            setOf("no", "tl", "id", "he", "zh"),
            listOf("nb-NO", "fil-PH", "in-ID", "iw-IL", "cmn-CN")
                .mapNotNull(::translationCode)
                .toSet(),
        )
        fun voice(tag: String, network: Boolean, features: Set<String> = emptySet()) =
            Voice(
                tag,
                Locale.forLanguageTag(tag),
                Voice.QUALITY_NORMAL,
                Voice.LATENCY_NORMAL,
                network,
                features,
            )
        assertEquals("tl", voice("fil-PH", false).installedPracticeCode())
        assertEquals("gl", voice("gl-ES", false).installedPracticeCode())
        assertNull(voice("gl-ES", true).installedPracticeCode())
        assertNull(
            voice("fil-PH", false, setOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))
                .installedPracticeCode()
        )
        assertNull(voice("zh-HK", false).installedPracticeCode())
        val options = PracticeOptions(neural, installed)
        val availableVoices = neural + installed
        for (source in translationCodes) {
            val expected = (translationCodes - held).intersect(availableVoices) - source
            assertEquals(source, expected, options.targets(source, null).map { it.code }.toSet())
            for (saved in held - source) assertTrue(
                options.targets(source, saved).any { it.code == saved }
            )
        }
        assertEquals(
            55 + bergamotExtras.size,
            PracticeOptions(neural, translationCodes).targets(null, null).size,
        )
        val liveOptions = PracticeOptions(neural, installed, downloadableVoices = translationCodes)
        assertEquals(55 + bergamotExtras.size, liveOptions.targets(null, null).size)
        for (core in listOf("en", "es", "fr", "de", "it", "pt", "ja", "ko", "zh", "ar", "sw")) {
            assertTrue(
                "Core language $core must stay offered in picker",
                liveOptions.targets(null, null).any { it.code == core },
            )
        }
        assertEquals("es" !in installed, liveOptions.missingVoice("es"))
        assertFalse(liveOptions.missingVoice("sw"))
        File(context.filesDir, "expanded-language-picker.json")
            .writeText(
                JSONObject()
                    .put("neural_catalog", JSONArray(neural.sorted()))
                    .put("installed_system", JSONArray(installed.sorted()))
                    .put(
                        "targets_before_source_exclusion",
                        JSONArray(options.targets(null, null).map { it.code }),
                    )
                    .put("sources", JSONArray(translationCodes.sorted()))
                    .toString(2)
            )
    }

    @Test
    fun addedScriptReadingsPreserveLiteralsAndRejectUnresolvedOutput() {
        val samples =
            mapOf(
                "be" to "Добрай раніцы",
                "bg" to "Добро утро",
                "bn" to "সুপ্রভাত",
                "el" to "Καλημέρα",
                "gu" to "સુપ્રભાત",
                "hi" to "शुभ प्रभात",
                "ka" to "დილა მშვიდობისა",
                "kn" to "ಶುಭೋದಯ",
                "mk" to "Добро утро",
                "mr" to "शुभ प्रभात",
                "ru" to "Доброе утро",
                "ta" to "காலை வணக்கம்",
                "te" to "శుభోదయం",
                "uk" to "Доброго ранку",
            )
        val results = JSONObject()
        val literal = "https://example.test/資料 user@例子.test `文件`"
        for ((code, sample) in samples) {
            val reading = FullMessageReadings.read(context, "$sample $literal", code)
            assertEquals(
                "$code $sample: $reading",
                FullMessageReadingStatus.AVAILABLE,
                reading.status,
            )
            assertTrue(reading.text!!.endsWith(" $literal"))
            val rendered = reading.text.removeSuffix(" $literal")
            assertTrue(
                rendered.any {
                    Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN
                }
            )
            assertEquals(
                FullMessageReadingStatus.UNAVAILABLE,
                FullMessageReadings.read(context, "$sample 漢", code).status,
            )
            results.put(code, JSONObject().put("surface", sample).put("reading", rendered))
        }
        assertEquals("Dobroho ranku", results.getJSONObject("uk").getString("reading"))
        assertEquals("Dobroye utro", results.getJSONObject("ru").getString("reading"))
        val mixed = "Привет $literal"
        val guide = FullMessageReadings.read(context, mixed, "ru").text!!
        val marks = FullMessageReadings.spokenAlignment(context, mixed, guide, "ru")
        assertTrue(
            marks.any {
                mixed.substring(it.script).startsWith("https://") &&
                    guide.substring(it.reading!!) == mixed.substring(it.script)
            }
        )
        for (broken in listOf("Привет \u0301", "Привет \ufffd", "Привет ◌")) assertEquals(
            FullMessageReadingStatus.UNAVAILABLE,
            FullMessageReadings.read(context, broken, "ru").status,
        )
        File(context.filesDir, "expanded-language-readings.json").writeText(results.toString(2))
    }

    @Test
    fun everyRuleIpaNeuralVoicePhonemizesLocalizedPreviewText() {
        val ruleSpecs = NeuralVoiceCatalog.all.filter { it.phonemeType == "rule_ipa" }
        assertEquals(16, ruleSpecs.size)
        val reports = JSONObject()
        for (spec in ruleSpecs.sortedBy { it.language }) {
            val text = OnboardingPreviewSource.text(spec.language)
            val clauses = PermissiveIpaPhonemizer.phonemize(text, spec.language)
            assertTrue("Empty IPA for ${spec.language}", clauses.isNotEmpty())
            assertTrue(
                "Missing primary stress mark for ${spec.language}: $clauses",
                clauses.any { 'ˈ' in it },
            )
            reports.put(
                spec.language,
                JSONObject()
                    .put("voice_id", spec.id)
                    .put("text", text)
                    .put("ipa_clauses", JSONArray(clauses)),
            )
        }
        assertEquals(16, reports.length())
        File(context.filesDir, "expanded-language-ipa.json").writeText(reports.toString(2))
    }
}
