package co.fallsoft.vipi.media

import android.content.Context
import android.os.ParcelFileDescriptor
import android.util.Log
import co.fallsoft.vipi.core.suspendRunCatching
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Bounded, fail-open, strictly on-device sender-side transcription for short (`<= 30s`) voice notes
 * and walkie-talkie clips.
 *
 * The resulting sanitized `(preview, languageCode)` pair is carried strictly inside the E2EE
 * `AttachmentManifest` envelope so receivers can display notification previews and instant captions
 * without downloading audio on push wake.
 */
internal object ShortVoiceTranscriptHelper {
    suspend fun transcribeShortClipBestEffort(
        context: Context,
        audioFile: File,
        durationMs: Long,
        candidateLanguageCodes: List<String>,
    ): Pair<String, String>? =
        transcribeShortClipWithEngine(
            audioFile = audioFile,
            durationMs = durationMs,
            candidateLanguageCodes = candidateLanguageCodes,
            engine = AndroidOfflineVoiceTranscriber(context.applicationContext),
        )

    internal suspend fun transcribeShortClipWithEngine(
        audioFile: File,
        durationMs: Long,
        candidateLanguageCodes: List<String>,
        engine: VoiceNoteTranscriptEngine,
        budgetMs: Long = SENDER_TRANSCRIPT_BUDGET_MS,
        openAudioOverride: (suspend () -> ParcelFileDescriptor)? = null,
    ): Pair<String, String>? {
        if (durationMs <= 0L || durationMs > SHORT_NOTIFICATION_TRANSCRIPT_MAX_DURATION_MS) {
            return null
        }
        if (openAudioOverride == null && (!audioFile.isFile || audioFile.length() <= 0L)) {
            return null
        }
        if (!engine.isDeviceSupported()) return null
        val candidates = VoiceTranscriptCatalog.normalizeCandidateLanguages(candidateLanguageCodes)
        if (candidates.isEmpty()) return null
        return try {
            withTimeoutOrNull(budgetMs) {
                val probe = engine.probeCandidateLanguages(candidates)
                val offline =
                    probe.capability as? VoiceTranscriptCapability.AvailableOffline
                        ?: return@withTimeoutOrNull null
                val matchedLocale = probe.installedMatches.firstOrNull()
                val targetLang = matchedLocale?.languageCode ?: offline.languageCode
                val targetLocaleId = matchedLocale?.localeIdentifier ?: offline.localeIdentifier
                val openAudio: suspend () -> ParcelFileDescriptor =
                    openAudioOverride
                        ?: {
                            withContext(Dispatchers.IO) {
                                ParcelFileDescriptor.open(
                                    audioFile,
                                    ParcelFileDescriptor.MODE_READ_ONLY,
                                )
                            }
                        }
                val metadata =
                    engine.transcribeResolved(
                        openAudio = openAudio,
                        languageCode = targetLang,
                        localeIdentifier = targetLocaleId,
                        audioDurationMs = durationMs,
                    )
                val cleanPreview =
                    sanitizeTranscriptPreview(metadata.fullText) ?: return@withTimeoutOrNull null
                val cleanLang =
                    sanitizeTranscriptLang(
                        VoiceTranscriptCatalog.canonicalBaseCode(metadata.languageCode)
                    ) ?: sanitizeTranscriptLang(targetLang) ?: return@withTimeoutOrNull null
                cleanPreview to cleanLang
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            suspendRunCatching { Log.d("VipiStt", "short_clip_skip:${error.javaClass.simpleName}") }
            null
        }
    }
}
