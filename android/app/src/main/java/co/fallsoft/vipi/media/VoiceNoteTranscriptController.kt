package co.fallsoft.vipi.media

import android.os.ParcelFileDescriptor
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.crypto.VaultStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal sealed interface VoiceTranscriptUiState {
    data object Unavailable : VoiceTranscriptUiState

    data object Idle : VoiceTranscriptUiState

    data object Transcribing : VoiceTranscriptUiState

    data class Ready(val metadata: VoiceTranscriptMetadata) : VoiceTranscriptUiState

    data class LanguagePackMissing(
        val missingLanguageCodes: List<String>,
        val downloadableOnDevice: Boolean,
    ) : VoiceTranscriptUiState

    data class Failed(val reason: String) : VoiceTranscriptUiState
}

/**
 * Strictly offline, opt-in and trust-gated controller for one voice note's captions rendered
 * cleanly below the compact `216dp` voice bubble.
 *
 * Security & privacy invariants:
 * - Fails closed on untrusted peers (`isPeerTrusted() == false`, i.e. unaccepted Message Requests).
 * - Hidden on API 29–32 or when `SpeechRecognizer.isOnDeviceRecognitionAvailable == false`.
 * - Default OFF on Android until the user accepts the one-time Android caveat opt-in dialog; audio
 *   is NEVER opened and STT is NEVER called before opt-in consent is persisted.
 * - Probes on-device language availability against `[conversationPracticeLang, nativeLang]` before
 *   opening audio and displays a calm non-blocking note if the offline language pack isn't
 *   installed.
 * - Persists transcripts strictly in encrypted [VaultStore] with deletion-epoch race protection.
 */
@Stable
internal class VoiceNoteTranscriptController(
    val attachmentId: String,
    candidateLanguages: List<String>,
    val durationMs: Long,
    private val vault: VaultStore?,
    private val engine: VoiceNoteTranscriptEngine,
    private val optInStore: VoiceCaptionOptInStore,
    private val scope: CoroutineScope,
    private val isPeerTrusted: () -> Boolean = { true },
    private val canRunTranscription: () -> Boolean = { true },
) {
    val candidateLanguages: List<String> =
        VoiceTranscriptCatalog.normalizeCandidateLanguages(candidateLanguages)

    var uiState by mutableStateOf<VoiceTranscriptUiState>(VoiceTranscriptUiState.Idle)
        private set

    var expanded by mutableStateOf(false)
        private set

    var optInPromptVisible by mutableStateOf(false)
        private set

    var installedCandidateLocales by mutableStateOf<List<VoiceTranscriptLocaleMatch>>(emptyList())
        private set

    var activeLanguageCode by mutableStateOf<String?>(null)
        private set

    private var activeJob: Job? = null
    private var activeTaskToken = 0L
    private var pendingOpenAudio: (suspend () -> ParcelFileDescriptor)? = null

    val hasTrustedPeer: Boolean
        get() = isPeerTrusted()

    /**
     * Whether the subtle "Caption" trigger below the bubble should appear. Hidden on API 29–32,
     * when on-device recognition service is absent, or on unaccepted Message Requests.
     */
    val canShowTrigger: Boolean
        get() = isPeerTrusted() && engine.isDeviceSupported()

    val isOptInEnabled: Boolean
        get() = optInStore.isEnabled()

    /**
     * Hydrates a previously cached encrypted transcript without auto-expanding the card. Never
     * touches audio or STT, and fails closed when untrusted or opted out.
     */
    suspend fun hydrateCachedIfAllowed() {
        if (!canShowTrigger) {
            uiState = VoiceTranscriptUiState.Unavailable
            expanded = false
            return
        }
        if (!optInStore.isEnabled()) {
            uiState = VoiceTranscriptUiState.Idle
            expanded = false
            return
        }
        val cached = vault?.let {
            suspendRunCatching { VoiceTranscriptCache.read(it, attachmentId) }.getOrNull()
        }
        if (cached != null && isPeerTrusted() && optInStore.isEnabled()) {
            activeLanguageCode = cached.languageCode
            uiState = VoiceTranscriptUiState.Ready(cached)
        } else if (uiState == VoiceTranscriptUiState.Unavailable) {
            uiState = VoiceTranscriptUiState.Idle
        }
    }

    /** Synchronizes active controller state when the user toggles Voice Captions in Settings. */
    fun onOptInChanged(enabled: Boolean) {
        if (!enabled) {
            cancel()
            expanded = false
            optInPromptVisible = false
            pendingOpenAudio = null
            uiState =
                if (canShowTrigger) VoiceTranscriptUiState.Idle
                else VoiceTranscriptUiState.Unavailable
        } else if (canShowTrigger && uiState == VoiceTranscriptUiState.Unavailable) {
            uiState = VoiceTranscriptUiState.Idle
        }
    }

    /** Handles tap on the subtle "Caption" / "Hide captions" trigger below the voice bubble. */
    fun onCaptionTriggerClick(openAudio: suspend () -> ParcelFileDescriptor) {
        if (!canShowTrigger) {
            cancel()
            expanded = false
            optInPromptVisible = false
            uiState = VoiceTranscriptUiState.Unavailable
            return
        }
        if (expanded) {
            expanded = false
            if (uiState == VoiceTranscriptUiState.Transcribing) cancel()
            return
        }
        if (!optInStore.isEnabled()) {
            pendingOpenAudio = openAudio
            optInPromptVisible = true
            return
        }
        expanded = true
        when (uiState) {
            is VoiceTranscriptUiState.Ready -> {
                refreshInstalledLanguagesInBackground()
                return
            }
            VoiceTranscriptUiState.Transcribing -> return
            VoiceTranscriptUiState.Idle,
            is VoiceTranscriptUiState.LanguagePackMissing,
            is VoiceTranscriptUiState.Failed,
            VoiceTranscriptUiState.Unavailable -> startTranscription(openAudio)
        }
    }

    /** Confirms the one-time Android caveat dialog, persists opt-in, and starts transcription. */
    fun confirmOptInAndTranscribe(fallbackOpenAudio: (suspend () -> ParcelFileDescriptor)? = null) {
        val openAudio = pendingOpenAudio ?: fallbackOpenAudio
        pendingOpenAudio = null
        optInPromptVisible = false
        if (!canShowTrigger) {
            expanded = false
            uiState = VoiceTranscriptUiState.Unavailable
            return
        }
        optInStore.setEnabled(true)
        if (openAudio != null) {
            expanded = true
            startTranscription(openAudio)
        }
    }

    fun dismissOptInPrompt() {
        optInPromptVisible = false
        pendingOpenAudio = null
    }

    fun retry(openAudio: suspend () -> ParcelFileDescriptor) {
        if (!canShowTrigger || !optInStore.isEnabled()) return
        expanded = true
        startTranscription(openAudio, forceLanguageCode = activeLanguageCode)
    }

    /** Re-transcribes using another installed `[practiceLang, nativeLang]` pack on user tap. */
    fun switchSpokenLanguage(
        languageCode: String,
        openAudio: suspend () -> ParcelFileDescriptor,
    ) {
        val normalized = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
        if (normalized.isBlank() || !canShowTrigger || !optInStore.isEnabled()) return
        val current = (uiState as? VoiceTranscriptUiState.Ready)?.metadata?.languageCode
        if (current == normalized) return
        expanded = true
        cancel()
        startTranscription(openAudio, forceLanguageCode = normalized, bypassCache = true)
    }

    fun cancel() {
        activeTaskToken++
        activeJob?.cancel()
        activeJob = null
        if (uiState == VoiceTranscriptUiState.Transcribing) {
            uiState =
                if (canShowTrigger) VoiceTranscriptUiState.Idle
                else VoiceTranscriptUiState.Unavailable
        }
    }

    private fun refreshInstalledLanguagesInBackground() {
        if (installedCandidateLocales.isNotEmpty() || candidateLanguages.isEmpty()) return
        scope.launch {
            if (!canShowTrigger || !optInStore.isEnabled()) return@launch
            val probe = suspendRunCatching {
                engine.probeCandidateLanguages(candidateLanguages)
            }
                .getOrNull()
            if (probe != null && isPeerTrusted()) {
                installedCandidateLocales = probe.installedMatches
            }
        }
    }

    private fun isTranscriptionPermitted(): Boolean =
        isPeerTrusted() && optInStore.isEnabled() && canRunTranscription()

    private fun resetToNonRunningState() {
        expanded = false
        uiState =
            if (canShowTrigger) VoiceTranscriptUiState.Idle else VoiceTranscriptUiState.Unavailable
    }

    private fun applyUnavailableCapability(
        cap: VoiceTranscriptCapability.Unavailable,
        probe: VoiceTranscriptEngineProbe,
    ) {
        when (cap.reason) {
            VoiceTranscriptUnavailableReason.OS_UNSUPPORTED,
            VoiceTranscriptUnavailableReason.ENGINE_DISABLED,
            VoiceTranscriptUnavailableReason.UNTRUSTED_PEER -> {
                expanded = false
                uiState = VoiceTranscriptUiState.Unavailable
            }
            VoiceTranscriptUnavailableReason.OFFLINE_ASSET_MISSING,
            VoiceTranscriptUnavailableReason.LANGUAGE_UNSUPPORTED -> {
                val downloadable =
                    probe.supportedMatches.isNotEmpty() || probe.pendingMatches.isNotEmpty()
                uiState =
                    VoiceTranscriptUiState.LanguagePackMissing(
                        missingLanguageCodes = candidateLanguages,
                        downloadableOnDevice = downloadable,
                    )
            }
            VoiceTranscriptUnavailableReason.OPT_IN_REQUIRED -> {
                expanded = false
                optInPromptVisible = true
                uiState = VoiceTranscriptUiState.Idle
            }
            VoiceTranscriptUnavailableReason.PERMISSION_DENIED,
            VoiceTranscriptUnavailableReason.FORMAT_UNSUPPORTED -> {
                uiState = VoiceTranscriptUiState.Failed(cap.reason.name)
            }
        }
    }

    private suspend fun tryHydrateCachedBeforeTranscribe(
        forceLanguageCode: String?,
        isCurrentTask: () -> Boolean,
    ): Boolean {
        val cached = vault?.let {
            suspendRunCatching { VoiceTranscriptCache.read(it, attachmentId) }.getOrNull()
        }
        if (!isCurrentTask()) return true
        val usable =
            cached != null &&
                (forceLanguageCode == null || cached.languageCode == forceLanguageCode)
        if (!usable) return false
        if (!isPeerTrusted() || !optInStore.isEnabled()) {
            expanded = false
            uiState = VoiceTranscriptUiState.Idle
            return true
        }
        activeLanguageCode = cached.languageCode
        uiState = VoiceTranscriptUiState.Ready(cached)
        refreshInstalledLanguagesInBackground()
        return true
    }

    private suspend fun executeTranscriptionRun(
        openAudio: suspend () -> ParcelFileDescriptor,
        forceLanguageCode: String?,
        bypassCache: Boolean,
        startedToken: Long,
        isCurrentTask: () -> Boolean,
    ) {
        if (!bypassCache && tryHydrateCachedBeforeTranscribe(forceLanguageCode, isCurrentTask)) {
            return
        }
        val probeCandidates =
            if (forceLanguageCode != null) {
                listOf(forceLanguageCode) + candidateLanguages.filterNot { it == forceLanguageCode }
            } else candidateLanguages
        val probe = engine.probeCandidateLanguages(probeCandidates)
        if (!isCurrentTask()) return
        if (!isTranscriptionPermitted()) {
            resetToNonRunningState()
            return
        }
        installedCandidateLocales = probe.installedMatches
        when (val cap = probe.capability) {
            is VoiceTranscriptCapability.Unavailable -> applyUnavailableCapability(cap, probe)
            is VoiceTranscriptCapability.AvailableOffline -> {
                val targetLang =
                    forceLanguageCode?.takeIf { requested ->
                        probe.installedMatches.any { it.languageCode == requested }
                    } ?: probe.installedMatches.firstOrNull()?.languageCode ?: cap.languageCode
                val result = engine.transcribe(openAudio, targetLang, durationMs)
                if (!isCurrentTask()) return
                if (!isTranscriptionPermitted()) {
                    resetToNonRunningState()
                    return
                }
                if (vault != null) {
                    val saved =
                        VoiceTranscriptCache.writeIfNotDeleted(
                            vault = vault,
                            attachmentId = attachmentId,
                            metadata = result,
                            startedAtToken = startedToken,
                        )
                    if (!isCurrentTask()) return
                    if (!saved) {
                        expanded = false
                        uiState = VoiceTranscriptUiState.Unavailable
                        return
                    }
                }
                activeLanguageCode = result.languageCode
                uiState = VoiceTranscriptUiState.Ready(result)
            }
        }
    }

    private fun startTranscription(
        openAudio: suspend () -> ParcelFileDescriptor,
        forceLanguageCode: String? = null,
        bypassCache: Boolean = false,
    ) {
        if (activeJob?.isActive == true) return
        if (!canShowTrigger || !optInStore.isEnabled() || !canRunTranscription()) {
            resetToNonRunningState()
            return
        }
        val startedToken = VoiceTranscriptCache.currentDeletionToken()
        val taskToken = ++activeTaskToken
        val isCurrentTask = { activeTaskToken == taskToken }
        uiState = VoiceTranscriptUiState.Transcribing
        activeJob = scope.launch {
            try {
                executeTranscriptionRun(
                    openAudio = openAudio,
                    forceLanguageCode = forceLanguageCode,
                    bypassCache = bypassCache,
                    startedToken = startedToken,
                    isCurrentTask = isCurrentTask,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (isCurrentTask()) {
                    uiState =
                        VoiceTranscriptUiState.Failed(
                            error.message?.takeIf { it.isNotBlank() } ?: "transcription_failed"
                        )
                }
            } finally {
                if (isCurrentTask()) activeJob = null
            }
        }
    }
}
