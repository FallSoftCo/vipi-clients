package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.PhraseStitchSegment
import co.fallsoft.vipi.pronunciation.PronunciationCapabilities
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.pronunciation.PronunciationWordSpan
import co.fallsoft.vipi.pronunciation.VpackClip
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackSpeaker
import co.fallsoft.vipi.pronunciation.VpackTerm
import co.fallsoft.vipi.speech.PcmWave

internal data class ResolvedPronunciationClip(
    val clip: VpackClip,
    val speaker: VpackSpeaker,
    val audioBytes: ByteArray,
    val packKind: VpackPackKind,
    val language: String,
) {
    val isStudioVoice: Boolean
        get() = speaker.license == VpackLicense.STUDIO_VOICE
}

internal data class ResolvedPronunciationTerm(
    val term: VpackTerm,
    val clips: List<ResolvedPronunciationClip>,
    val packKind: VpackPackKind,
    val language: String,
)

internal data class PronunciationAudioAttribution(
    val language: String,
    val packKind: VpackPackKind,
    val speakerName: String,
    val source: String,
    val baseUrl: String,
    val license: VpackLicense,
)

internal sealed interface PronunciationPackState {
    data object Idle : PronunciationPackState

    data class Downloading(val progress: Float) : PronunciationPackState

    data class Installed(val bytes: Long, val termCount: Int, val speakerCount: Int) :
        PronunciationPackState

    data object Unavailable : PronunciationPackState

    data object Failed : PronunciationPackState
}

internal data class TimedWord(
    val token: String,
    val canonicalKey: String,
    val startUtf16: Int,
    val endUtf16: Int,
    val startFrame: Int,
    val endFrame: Int,
    val isHuman: Boolean,
    val speakerName: String?,
    val accentCode: String?,
) {
    val utf16Range: IntRange
        get() = startUtf16 until endUtf16
}

internal data class StitchedHumanSpeech(
    val wave: PcmWave,
    val timedWords: List<TimedWord>,
    val mode: PronunciationPlaybackMode,
    val accentCode: String?,
    val speakerName: String?,
    val humanWordCount: Int,
    val neuralFallbackCount: Int,
    val studioWordCount: Int = 0,
)

internal sealed interface ResolvedSpanAudio {
    data class Exact(val term: ResolvedPronunciationTerm) : ResolvedSpanAudio

    data class CompoundParts(val terms: List<ResolvedPronunciationTerm>) : ResolvedSpanAudio

    data object Missing : ResolvedSpanAudio
}

internal data class UtterancePronunciationPlan(
    val text: String,
    val language: String,
    val spans: List<PronunciationWordSpan>,
    val phraseTerm: ResolvedPronunciationTerm?,
    val wordTerms: List<ResolvedPronunciationTerm?>,
    val spanResolutions: List<ResolvedSpanAudio>,
    val capabilities: PronunciationCapabilities,
    val primaryAnchorSpeakerKey: String?,
    val alternateAnchorSpeakerKey: String?,
    val studioSubPhraseSegments: List<PhraseStitchSegment> = emptyList(),
    val studioSubPhraseTerms: Map<String, ResolvedPronunciationTerm> = emptyMap(),
)
