package co.fallsoft.vipi.immersion

import android.content.Context
import android.icu.util.ULocale
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.readings.FullMessageReadings
import co.fallsoft.vipi.speech.NeuralVoiceCatalog
import co.fallsoft.vipi.speech.createTextToSpeech
import co.fallsoft.vipi.speech.installedTtsEnginePackages
import co.fallsoft.vipi.speech.practiceVoiceLanguage
import co.fallsoft.vipi.speech.preferredTtsEngines
import co.fallsoft.vipi.speech.shouldTryNextTtsEngine
import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

data class VipiLanguage(val code: String, val name: String, val localName: String)

val initialLanguages =
    listOf(
        VipiLanguage("en", "English", "English"),
        VipiLanguage("es", "Spanish", "Español"),
        VipiLanguage("fr", "French", "Français"),
        VipiLanguage("de", "German", "Deutsch"),
        VipiLanguage("it", "Italian", "Italiano"),
        VipiLanguage("pt", "Portuguese", "Português"),
        VipiLanguage("ja", "Japanese", "日本語"),
        VipiLanguage("ko", "Korean", "한국어"),
        VipiLanguage("zh", "Chinese", "中文"),
        VipiLanguage("ar", "Arabic", "العربية"),
        VipiLanguage("sw", "Swahili", "Kiswahili"),
    )

fun languageName(code: String): String =
    if (code in allKnownTranslationCodes)
        Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault())
    else code

internal val mlKitTranslationCodes: Set<String> = TranslateLanguage.getAllLanguages().toSet()

private fun buildLanguageList(codes: Set<String>): List<VipiLanguage> =
    initialLanguages +
        codes
            .filterNot { code -> initialLanguages.any { it.code == code } }
            .map { code ->
                val locale = Locale.forLanguageTag(code)
                VipiLanguage(
                    code,
                    locale.getDisplayLanguage(Locale.ENGLISH),
                    locale.getDisplayLanguage(locale),
                )
            }
            .sortedBy { it.name }

private val mlKitOnlyTranslationLanguages: List<VipiLanguage> by lazy {
    buildLanguageList(mlKitTranslationCodes)
}

private val bergamotEnabledTranslationLanguages: List<VipiLanguage> by lazy {
    buildLanguageList(mlKitTranslationCodes + BergamotCatalog.BERGAMOT_ONLY_CODES)
}

private val mlKitOnlyTranslationCodes: Set<String> by lazy {
    mlKitOnlyTranslationLanguages.mapTo(mutableSetOf()) { it.code }
}

private val allKnownTranslationCodes: Set<String> by lazy {
    bergamotEnabledTranslationLanguages.mapTo(mutableSetOf()) { it.code }
}

@Volatile internal var bergamotAbiSupportedProviderForTest: (() -> Boolean)? = null

/**
 * Returns `true` when Bergamot-only languages (`az, bs, eu, ml, sr, ug`) are usable on this device:
 * 64-bit ABI (checked without eager `System.loadLibrary` on Main) and NOT auto-demoted by
 * [BergamotHealthStore.isDemoted].
 */
internal fun isBergamotLanguagesEnabled(
    demoted: Boolean = BergamotDemotionState.isDemoted()
): Boolean {
    val abiSupported =
        bergamotAbiSupportedProviderForTest?.invoke() ?: BergamotNative.isAbiSupported
    return abiSupported && !demoted
}

internal fun availableTranslationLanguages(
    bergamotEnabled: Boolean = isBergamotLanguagesEnabled()
): List<VipiLanguage> =
    if (bergamotEnabled) bergamotEnabledTranslationLanguages else mlKitOnlyTranslationLanguages

internal val translationLanguages: List<VipiLanguage>
    get() = availableTranslationLanguages()

internal val translationCodes: Set<String>
    get() =
        if (isBergamotLanguagesEnabled()) allKnownTranslationCodes else mlKitOnlyTranslationCodes

internal fun translationCode(tag: String): String? =
    canonicalLanguageTag(tag).takeIf { it in translationCodes }

internal fun knownVipiLanguageCode(tag: String): String? {
    val trimmed = tag.trim()
    if (trimmed.isEmpty() || trimmed.length > 32) return null
    return canonicalLanguageTag(trimmed).takeIf { it in allKnownTranslationCodes }
}

internal fun savedImmersionMode(preferences: android.content.SharedPreferences): ImmersionMode =
    preferences.getString("immersionMode", null)?.let { name ->
        ImmersionMode.entries.firstOrNull { it.name == name }
    }
        ?: if (BuildConfig.DEFAULT_FULL_IMMERSION) ImmersionMode.FULL_MESSAGES
        else ImmersionMode.NEW_WORD

/** Earlier releases could persist just one side when the other still matched the device default. */
internal fun restoredLanguagePair(
    known: String?,
    target: String?,
    deviceTag: String,
): Pair<String, String> {
    val savedSource = known?.let(::translationCode)
    val savedTarget = target?.let(::translationCode)
    val device = translationCode(deviceTag) ?: "en"
    val source =
        savedSource
            ?: device.takeUnless { it == savedTarget }
            ?: if (savedTarget == "en") "es" else "en"
    val practice = savedTarget?.takeUnless { it == source } ?: if (source == "en") "es" else "en"
    return source to practice
}

internal fun Voice.installedPracticeCode(): String? =
    if (
        isNetworkConnectionRequired ||
            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in features.orEmpty()
    )
        null
    else practiceVoiceLanguage(locale)

/** Recheck preferred and active engines when a picker opens or returns from speech settings. */
internal suspend fun installedPracticeVoices(context: Context): Set<String> {
    val app = context.applicationContext
    val engines = preferredTtsEngines(installedTtsEnginePackages(app))
    val found = mutableSetOf<String>()
    var lastTried: String? = null
    var reportedDefault: String? = null
    for ((index, enginePackage) in engines.withIndex()) {
        if (index > 0 && !shouldTryNextTtsEngine(lastTried, enginePackage, reportedDefault)) {
            continue
        }
        val initialized = CompletableDeferred<Int>()
        val engine = createTextToSpeech(app, enginePackage) { initialized.complete(it) }
        try {
            if (withTimeoutOrNull(5000) { initialized.await() } == TextToSpeech.SUCCESS) {
                if (reportedDefault == null) {
                    reportedDefault = suspendRunCatching { engine.defaultEngine }.getOrNull()
                }
                engine.voices.orEmpty().mapNotNullTo(found) { it.installedPracticeCode() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            // Continue probing any fallback engine candidate.
        } finally {
            engine.shutdown()
        }
        lastTried = enginePackage
    }
    return found
}

internal class PracticeOptions(
    private val neuralAvailable: Set<String>,
    private val installed: Set<String>?,
    private val bergamotEnabled: Boolean = isBergamotLanguagesEnabled(),
    private val humanInstalled: Set<String> = emptySet(),
    private val downloadableVoices: Set<String> = emptySet(),
) {
    fun missingVoice(code: String) =
        installed != null &&
            code !in neuralAvailable &&
            code !in installed &&
            code !in humanInstalled &&
            code in googleTtsDownloadableCodes

    fun targets(source: String?, saved: String?): List<VipiLanguage> {
        val languages = availableTranslationLanguages(bergamotEnabled)
        val readable = readableCodesFor(bergamotEnabled)
        return languages.filter { language ->
            val code = language.code
            code != source &&
                (code == saved ||
                    (code in readable &&
                        (code in neuralAvailable ||
                            code in installed.orEmpty() ||
                            code in humanInstalled ||
                            code in downloadableVoices)))
        }
    }

    private companion object {
        private val mlKitReadableCodes: Set<String> by lazy {
            computeReadableCodes(mlKitOnlyTranslationCodes)
        }
        private val allReadableCodes: Set<String> by lazy {
            computeReadableCodes(allKnownTranslationCodes)
        }

        private fun computeReadableCodes(codes: Set<String>): Set<String> =
            codes.filterTo(mutableSetOf()) {
                FullMessageReadings.supports(it) ||
                    ULocale.addLikelySubtags(ULocale.forLanguageTag(it)).script == "Latn"
            }

        fun readableCodesFor(bergamotEnabled: Boolean): Set<String> =
            if (bergamotEnabled) allReadableCodes else mlKitReadableCodes
    }
}

private val googleTtsDownloadableCodes: Set<String> =
    setOf(
        "ar",
        "bg",
        "bn",
        "ca",
        "cs",
        "da",
        "de",
        "el",
        "en",
        "es",
        "et",
        "fi",
        "fr",
        "gu",
        "he",
        "hi",
        "hr",
        "hu",
        "id",
        "is",
        "it",
        "ja",
        "kn",
        "ko",
        "lt",
        "lv",
        "ml",
        "mr",
        "ms",
        "nb",
        "nl",
        "no",
        "pl",
        "pt",
        "ro",
        "ru",
        "sk",
        "sl",
        "sq",
        "sr",
        "sv",
        "sw",
        "ta",
        "te",
        "th",
        "tl",
        "tr",
        "uk",
        "ur",
        "vi",
        "zh",
    )

@Composable
internal fun rememberPracticeOptions(): PracticeOptions {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val neuralAvailable = remember { NeuralVoiceCatalog.availableLanguages }
    val bergamotDemoted by BergamotDemotionState.demotedFlow.collectAsState()
    val humanRevision = NativePronunciationStore.revision
    val humanInstalled by
        produceState<Set<String>>(emptySet(), context, humanRevision) {
            value =
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    suspendRunCatching { NativePronunciationStore.installedAnyLanguages(context) }
                        .getOrDefault(emptySet())
                }
        }
    val installed =
        produceState<Set<String>?>(null, context, lifecycle) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    BergamotDemotionState.refresh(context)
                    value = installedPracticeVoices(context)
                }
            }
            .value
    val bergamotEnabled = isBergamotLanguagesEnabled(demoted = bergamotDemoted)
    val downloadableVoices =
        remember(bergamotEnabled, neuralAvailable, humanInstalled) {
            val active =
                if (bergamotEnabled) allKnownTranslationCodes else mlKitOnlyTranslationCodes
            (googleTtsDownloadableCodes + neuralAvailable + humanInstalled).intersect(active)
        }
    return remember(
        neuralAvailable,
        installed,
        bergamotEnabled,
        humanInstalled,
        downloadableVoices,
    ) {
        PracticeOptions(
            neuralAvailable,
            installed,
            bergamotEnabled,
            humanInstalled,
            downloadableVoices,
        )
    }
}
