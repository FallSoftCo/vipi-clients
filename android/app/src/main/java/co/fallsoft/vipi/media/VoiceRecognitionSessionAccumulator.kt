package co.fallsoft.vipi.media

import android.speech.SpeechRecognizer

internal data class ParsedRecognitionChunk(
    val text: String,
    val segments: List<VoiceTranscriptSegment> = emptyList(),
)

internal sealed interface VoiceRecognitionAction {
    data object Continue : VoiceRecognitionAction

    data object DeferEmptyResult : VoiceRecognitionAction

    data class Complete(val metadata: VoiceTranscriptMetadata) : VoiceRecognitionAction

    data class Fail(val error: Throwable) : VoiceRecognitionAction
}

/**
 * Pure session state machine accumulating segmented (`onSegmentResults` +
 * `onEndOfSegmentedSession`), partial (`onPartialResults`), and single-shot (`onResults`) callbacks
 * from Android 13–16 on-device SODA without prematurely destroying recognition on an early empty
 * leading-silence bundle or discarding captured speech on an empty EOF final bundle.
 */
internal class VoiceRecognitionSessionAccumulator(
    private val localeIdentifier: String,
    private val languageCode: String,
    private val audioDurationMs: Long,
    private val truncatedAtMs: Long? = null,
    private val segmentedMode: Boolean = true,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val finalizedChunks = mutableListOf<ParsedRecognitionChunk>()
    private var latestSegmentPartial: ParsedRecognitionChunk? = null
    private var latestOverallPartial: ParsedRecognitionChunk? = null
    private var speechStarted = false
    private var speechEnded = false
    private var sawSegmentedCallback = false
    private var deferredEmptyResults = 0

    fun onBeginningOfSpeech() {
        speechStarted = true
        speechEnded = false
    }

    fun onEndOfSpeech() {
        speechEnded = true
    }

    fun onPartialResults(chunk: ParsedRecognitionChunk?): VoiceRecognitionAction {
        if (chunk != null && chunk.text.isNotBlank()) {
            speechStarted = true
            latestSegmentPartial = chunk
            latestOverallPartial = chunk
        }
        return VoiceRecognitionAction.Continue
    }

    fun onSegmentResults(chunk: ParsedRecognitionChunk?): VoiceRecognitionAction {
        sawSegmentedCallback = true
        if (chunk != null && chunk.text.isNotBlank()) {
            appendFinalizedChunk(chunk)
            latestSegmentPartial = null
        } else {
            promotePendingPartial()
        }
        return VoiceRecognitionAction.Continue
    }

    fun onEndOfSegmentedSession(): VoiceRecognitionAction {
        sawSegmentedCallback = true
        return finishOrFail(IllegalStateException("Empty recognition result"))
    }

    fun onResults(chunk: ParsedRecognitionChunk?): VoiceRecognitionAction {
        if (chunk != null && chunk.text.isNotBlank()) {
            appendFinalizedChunk(chunk, deduplicate = true)
            latestSegmentPartial = null
            return VoiceRecognitionAction.Complete(buildMetadata())
        }
        if (!hasCapturedSpeech() && shouldDeferEmptyResult()) {
            deferredEmptyResults++
            return VoiceRecognitionAction.DeferEmptyResult
        }
        return finishOrFail(IllegalStateException("Empty recognition result"))
    }

    fun onEmptyResultGraceElapsed(): VoiceRecognitionAction =
        finishOrFail(IllegalStateException("Empty recognition result"))

    fun onError(errorCode: Int): VoiceRecognitionAction {
        val recoverableEofError =
            errorCode == SpeechRecognizer.ERROR_NO_MATCH ||
                errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        if (recoverableEofError && hasCapturedSpeech()) {
            return finishOrFail(IllegalStateException("On-device STT failed (code=$errorCode)"))
        }
        return VoiceRecognitionAction.Fail(
            IllegalStateException("On-device STT failed (code=$errorCode)")
        )
    }

    private fun shouldDeferEmptyResult(): Boolean =
        deferredEmptyResults == 0 &&
            (!speechStarted || (segmentedMode && !sawSegmentedCallback && !speechEnded))

    private fun hasCapturedSpeech(): Boolean =
        finalizedChunks.isNotEmpty() || latestSegmentPartial != null || latestOverallPartial != null

    private fun appendFinalizedChunk(chunk: ParsedRecognitionChunk, deduplicate: Boolean = false) {
        val trimmed = chunk.text.trim()
        if (trimmed.isEmpty()) return
        if (deduplicate) {
            val matchesLast =
                finalizedChunks.lastOrNull()?.text?.equals(trimmed, ignoreCase = true) == true
            val matchesCombined =
                finalizedChunks.isNotEmpty() &&
                    finalizedChunks.joinToString(" ") { it.text }.equals(trimmed, ignoreCase = true)
            if (matchesLast || matchesCombined) return
        }
        finalizedChunks += chunk.copy(text = trimmed)
    }

    private fun promotePendingPartial() {
        val pending = latestSegmentPartial ?: return
        latestSegmentPartial = null
        appendFinalizedChunk(pending, deduplicate = true)
    }

    private fun finishOrFail(emptyError: Throwable): VoiceRecognitionAction {
        promotePendingPartial()
        if (finalizedChunks.isEmpty()) {
            latestOverallPartial?.let { appendFinalizedChunk(it) }
        }
        if (finalizedChunks.isEmpty()) {
            return VoiceRecognitionAction.Fail(emptyError)
        }
        return VoiceRecognitionAction.Complete(buildMetadata())
    }

    private fun buildMetadata(): VoiceTranscriptMetadata =
        AndroidOfflineVoiceTranscriber.buildMetadataFromChunks(
            chunks = finalizedChunks,
            localeIdentifier = localeIdentifier,
            languageCode = languageCode,
            audioDurationMs = audioDurationMs,
            truncatedAtMs = truncatedAtMs,
            generatedAtEpochMs = clockMs(),
        )
}
