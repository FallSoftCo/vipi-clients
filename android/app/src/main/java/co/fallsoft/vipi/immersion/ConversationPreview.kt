package co.fallsoft.vipi.immersion

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.speech.NeuralVoiceState
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.speech.shouldShowSystemVoiceDownloadNeeded

/**
 * Authored onboarding UI inputs, selected by the language the user speaks. These are not practice
 * translations; the normal local engine produces those.
 */
internal object OnboardingPreviewSource {
    private val greetings =
        mapOf(
            "en" to "Hello! How are you?",
            "es" to "¡Hola! ¿Cómo estás?",
            "fr" to "Bonjour ! Comment vas-tu ?",
            "de" to "Hallo! Wie geht es dir?",
            "it" to "Ciao! Come stai?",
            "pt" to "Olá! Como você está?",
            "ja" to "こんにちは！元気ですか？",
            "ko" to "안녕하세요! 잘 지내세요?",
            "zh" to "你好！你好吗？",
            "ar" to "مرحبًا! كيف حالك؟",
            "sw" to "Habari! Unaendeleaje?",
            "af" to "Hallo!",
            "az" to "Salam!",
            "be" to "Прывітанне!",
            "bg" to "Здравей!",
            "bn" to "নমস্কার!",
            "bs" to "Zdravo!",
            "ca" to "Hola!",
            "cs" to "Ahoj!",
            "cy" to "Helo!",
            "da" to "Hej!",
            "el" to "Γεια σου!",
            "eo" to "Saluton!",
            "et" to "Tere!",
            "eu" to "Kaixo!",
            "fa" to "سلام!",
            "fi" to "Hei!",
            "ga" to "Dia duit!",
            "gl" to "Ola!",
            "gu" to "નમસ્તે!",
            "he" to "שלום!",
            "hi" to "नमस्ते!",
            "hr" to "Bok!",
            "ht" to "Bonjou!",
            "hu" to "Szia!",
            "id" to "Halo!",
            "is" to "Halló!",
            "ka" to "გამარჯობა!",
            "kn" to "ನಮಸ್ಕಾರ!",
            "lt" to "Labas!",
            "lv" to "Sveiki!",
            "mk" to "Здраво!",
            "ml" to "നമസ്കാരം!",
            "mr" to "नमस्कार!",
            "ms" to "Apa khabar?",
            "mt" to "Bongu!",
            "nl" to "Hallo!",
            "no" to "Hei!",
            "pl" to "Cześć!",
            "ro" to "Bună!",
            "ru" to "Привет!",
            "sk" to "Ahoj!",
            "sl" to "Živjo!",
            "sq" to "Përshëndetje!",
            "sr" to "Здраво!",
            "sv" to "Hej!",
            "ta" to "வணக்கம்!",
            "te" to "నమస్కారం!",
            "th" to "สวัสดี!",
            "tl" to "Kumusta!",
            "tr" to "Merhaba!",
            "ug" to "ياخشىمۇسىز!",
            "uk" to "Привіт!",
            "ur" to "سلام!",
            "vi" to "Xin chào!",
        )
    val languages: Set<String>
        get() = greetings.keys

    fun text(source: String): String = greetings.getValue(source)

    fun translation(
        context: Context,
        source: String,
        target: String,
        translator: LanguageTranslation = HybridLocalTranslation(context.applicationContext),
        mode: ImmersionMode = ImmersionMode.NEW_WORD,
    ): ConversationTranslation {
        require(source in greetings)
        return ConversationTranslation(
            context,
            source,
            target,
            translator = translator,
            language =
                object : MessageTranslationLanguage {
                    override suspend fun identify(text: String): String = source

                    override fun close() = Unit
                },
            mode = mode,
        )
    }
}

/**
 * Deduplicates speech failure copy across the composer help banner, plain status text, and bubbles.
 */
internal object SpeechNoticeDedupe {
    fun standaloneComposerError(
        speechState: SpeechState,
        speechError: String?,
        showVoiceHelp: Boolean,
        bubbleFailures: Collection<String>,
    ): String? {
        val error = speechError?.takeIf { it.isNotBlank() } ?: return null
        if (showVoiceHelp || speechState == SpeechState.UNAVAILABLE) return null
        if (bubbleFailures.any { it == error }) return null
        return error
    }

    fun bubbleFailureText(
        bubbleFailure: String?,
        speechState: SpeechState,
        speechError: String?,
        composerHelpVisible: Boolean,
    ): String? {
        val failure = bubbleFailure?.takeIf { it.isNotBlank() } ?: return null
        if (
            (composerHelpVisible || speechState == SpeechState.UNAVAILABLE) &&
                !speechError.isNullOrBlank() &&
                failure == speechError
        ) {
            return null
        }
        return failure
    }
}

internal fun shouldShowSpeechPreparationHelp(
    showVoiceHelp: Boolean,
    speechState: SpeechState,
    hasNeuralVoiceCatalogEntry: Boolean,
    neuralVoiceState: NeuralVoiceState,
    downloadsEnabled: Boolean = true,
    imeVisible: Boolean = false,
): Boolean =
    !imeVisible &&
        (showVoiceHelp || speechState == SpeechState.UNAVAILABLE) &&
        shouldShowSystemVoiceDownloadNeeded(
            hasNeuralVoiceCatalogEntry = hasNeuralVoiceCatalogEntry,
            neuralVoiceState = neuralVoiceState,
            downloadsEnabled = downloadsEnabled,
        )

internal fun shouldShowSpeechPreparationHelp(
    context: Context,
    target: String,
    showVoiceHelp: Boolean,
    speechState: SpeechState,
    downloadsEnabled: Boolean = true,
    imeVisible: Boolean = false,
): Boolean =
    !imeVisible &&
        (showVoiceHelp || speechState == SpeechState.UNAVAILABLE) &&
        shouldShowSystemVoiceDownloadNeeded(
            context = context,
            target = target,
            downloadsEnabled = downloadsEnabled,
        )

/** Actionable recovery when a selected pair cannot prepare offline speech. */
@Composable
internal fun SpeechPreparationHelp(
    state: SpeechState,
    error: String?,
    openSettings: (() -> Boolean)? = null,
    target: String? = null,
    downloadsEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    retry: () -> Unit,
) {
    val context = LocalContext.current
    if (
        target != null &&
            !shouldShowSystemVoiceDownloadNeeded(
                context = context,
                target = target,
                downloadsEnabled = downloadsEnabled,
            )
    )
        return
    var settingsError by remember { mutableStateOf(false) }
    Column(modifier) {
        error?.let {
            Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state == SpeechState.UNAVAILABLE) {
            if (error == null)
                Text(stringResource(R.string.speech_voices_not_ready_short), fontSize = 16.sp)
            if (settingsError)
                Text(stringResource(R.string.speech_open_tts_settings_hint), fontSize = 16.sp)
            Row {
                TextButton(
                    onClick = {
                        settingsError =
                            !(openSettings?.invoke()
                                ?: runCatching {
                                    context.startActivity(
                                        Intent("com.android.settings.TTS_SETTINGS")
                                    )
                                }
                                    .isSuccess)
                    }
                ) {
                    Text(stringResource(R.string.speech_settings_action))
                }
                TextButton(
                    onClick = {
                        settingsError = false
                        retry()
                    }
                ) {
                    Text(stringResource(R.string.speech_retry_voices_action))
                }
            }
        }
    }
}
