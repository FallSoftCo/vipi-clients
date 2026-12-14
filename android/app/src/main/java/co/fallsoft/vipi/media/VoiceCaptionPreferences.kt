package co.fallsoft.vipi.media

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import co.fallsoft.vipi.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val PREF_VOICE_CAPTIONS_OPT_IN = "voice_note_captions_opt_in_enabled"

/**
 * Persistence contract for Android's explicit opt-in consent before invoking on-device
 * `SpeechRecognizer` file transcription (`EXTRA_AUDIO_SOURCE`). Defaults to `false`.
 */
internal interface VoiceCaptionOptInStore {
    val enabled: StateFlow<Boolean>

    fun isEnabled(): Boolean = enabled.value

    fun setEnabled(enabled: Boolean)
}

internal class SharedPreferencesVoiceCaptionOptInStore(
    private val prefs: SharedPreferences,
    private val key: String = PREF_VOICE_CAPTIONS_OPT_IN,
) : VoiceCaptionOptInStore {
    private val state = MutableStateFlow(prefs.getBoolean(key, false))

    override val enabled: StateFlow<Boolean> = state.asStateFlow()

    override fun setEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(key, enabled) }
        state.value = enabled
    }
}

/** Process-shared opt-in store so Settings and open conversations stay synchronized instantly. */
internal object VoiceCaptionOptInPrefs {
    private val lock = Any()
    @Volatile private var instance: VoiceCaptionOptInStore? = null

    fun shared(context: Context): VoiceCaptionOptInStore {
        instance?.let {
            return it
        }
        return synchronized(lock) {
            instance
                ?: SharedPreferencesVoiceCaptionOptInStore(
                        context.applicationContext.getSharedPreferences(
                            "preferences",
                            Context.MODE_PRIVATE,
                        )
                    )
                    .also { instance = it }
        }
    }

    fun clearForAccountErase(context: Context) {
        synchronized(lock) {
            instance?.setEnabled(false)
            instance = null
        }
        context
            .getSharedPreferences("preferences", Context.MODE_PRIVATE)
            .edit()
            .remove(PREF_VOICE_CAPTIONS_OPT_IN)
            .apply()
        context
            .getSharedPreferences("vipi_voice_captions", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }
}

/**
 * Clear one-time Android caveat opt-in dialog shown both on first tap of "Caption" on a voice note
 * and when enabling Voice Note Captions in Settings → Privacy.
 */
@Composable
internal fun VoiceCaptionsOptInDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("voice-captions-opt-in-dialog"),
        title = { Text(stringResource(R.string.voice_captions_opt_in_title)) },
        text = { Text(stringResource(R.string.voice_captions_opt_in_message)) },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("voice-captions-opt-in-cancel"),
            ) {
                Text(stringResource(R.string.voice_captions_opt_in_cancel))
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("voice-captions-opt-in-confirm"),
            ) {
                Text(stringResource(R.string.voice_captions_opt_in_enable))
            }
        },
    )
}
