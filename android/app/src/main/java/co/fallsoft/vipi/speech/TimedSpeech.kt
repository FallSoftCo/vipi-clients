package co.fallsoft.vipi.speech

import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.HumanSpeechStitcher
import co.fallsoft.vipi.immersion.OggOpusDecoder
import java.util.ArrayDeque
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.SendChannel

internal data class WordCue(val frame: Int, val word: PlayingWord?)

internal data class TimedPcm(val wave: PcmWave, val cues: List<WordCue>)

internal class PlaybackWords {
    private val changes = ArrayDeque<Pair<Long, PlayingWord?>>()
    private var written = 0L
    private var current: PlayingWord? = null

    @Synchronized
    fun append(piece: TimedPcm) {
        changes.addLast(written to null)
        for (cue in piece.cues) changes.addLast((written + cue.frame) to cue.word)
        written += piece.wave.samples.size / (2 * piece.wave.channels)
        changes.addLast(written to null)
    }

    @Synchronized
    fun at(frame: Long): PlayingWord? {
        while (changes.isNotEmpty() && changes.first.first <= frame) current =
            changes.removeFirst().second
        return current
    }
}

/**
 * The same PCM heard by the listener owns its highlights. Deep never renders individual words to
 * manufacture timings missing from a sentence.
 */
internal class TimedSpeech(
    private val pair: LocalSpeechPair,
    private val language: String,
    projection: SpeechProjection?,
    private val fullUtterance: Boolean = false,
    private val speechRate: Float = SpeechCadencePolicy.NORMAL_RATE,
    private val onFirstRender: (RenderedSpeech) -> Unit = {},
    private val projectionProvider: (suspend () -> SpeechProjection?)? = projection?.let { { it } },
) {

    private var first = true
    private var resolvedProjection: SpeechProjection? = null
    private var projectionLoaded = false

    private suspend fun projection(): SpeechProjection? {
        if (!projectionLoaded) {
            resolvedProjection = projectionProvider?.invoke()
            projectionLoaded = true
        }
        return resolvedProjection
    }

    private suspend fun render(text: String): PcmWave {
        val rendered = pair.renderWave(listOf(SpeechSpan(text, language)), speechRate)
        if (first) {
            first = false
            onFirstRender(rendered.speech)
        }
        return rendered.wave
    }

    suspend fun enqueue(piece: SpeechPiece, output: SendChannel<TimedPcm>) {
        if (piece.pauseBefore) {
            val silence = PcmWave(24_000, 1, ByteArray(24_000 * MessageSpeech.GAP_MS / 1000 * 2))
            output.send(TimedPcm(silence, emptyList()))
        }
        val wave = render(piece.text)
        val activeProjection = projection()
        val words =
            if (activeProjection == null) emptyList()
            else MessageSpeech.lexicalRanges(piece.text, language)
        if (words.isEmpty()) {
            output.send(TimedPcm(wave, emptyList()))
            return
        }
        fun word(range: IntRange) =
            activeProjection!!.word(piece.start + range.first..piece.start + range.last)
        val frames = wave.samples.size / (wave.channels * 2)
        val marks =
            wave.marks.filter {
                it.frame in 0 until frames &&
                    it.start >= 0 &&
                    it.end <= piece.text.length &&
                    it.start < it.end
            }
        if (fullUtterance) {
            val cues =
                DeepSpeechTiming.cues(piece.text, words, wave).map {
                    WordCue(it.frame, it.range?.let(::word))
                }
            output.send(TimedPcm(wave, cues))
            return
        }
        val firstFrames = words.map { range ->
            marks.firstOrNull { it.start in range || range.first in it.start until it.end }?.frame
        }
        val timestamps = firstFrames.filterNotNull()
        if (timestamps.size == words.size && timestamps.zipWithNext().all { (a, b) -> a < b }) {
            output.send(
                TimedPcm(wave, words.mapIndexed { i, range -> WordCue(timestamps[i], word(range)) })
            )
            return
        }
        for ((index, range) in words.withIndex()) {
            val start = if (index == 0) 0 else range.first
            val end = words.getOrNull(index + 1)?.first ?: piece.text.length
            val single = if (words.size == 1) wave else render(piece.text.substring(start, end))
            output.send(TimedPcm(single, listOf(WordCue(0, word(range)))))
        }
    }
}

/**
 * Streams [chunks] into [queue], synthesizing human recordings via [pronunciationBridge] when
 * [planned] selects a human mode and falling back seamlessly to [neuralRenderer] when available.
 * Returns `true` if at least one human clip was emitted.
 */
internal suspend fun enqueuePlannedSpeechChunks(
    chunks: List<SpeechPiece>,
    planned: HumanPronunciationBridge.PlannedUtterance?,
    pronunciationBridge: HumanPronunciationBridge,
    pair: LocalSpeechPair,
    hasNeuralTts: Boolean,
    neuralRenderer: TimedSpeech?,
    projectionProvider: (suspend () -> SpeechProjection?)?,
    queue: SendChannel<TimedPcm>,
    onRenderedSourceCounts: (humanWords: Int, studioWords: Int) -> Unit = { _, _ -> },
): Boolean {
    if (planned != null && planned.decision.isRecordedMode) {
        var emittedHuman = false
        var totalHumanWords = 0
        var totalStudioWords = 0
        var planCursor = 0
        val activeProjection = projectionProvider?.invoke()
        for (chunk in chunks) {
            if (chunk.text.isBlank()) continue
            val piecePlan = planned.piecePlans.getOrNull(planCursor++)
            val human =
                if (piecePlan != null) {
                    pronunciationBridge.synthesizePiece(
                        plan = piecePlan,
                        decision = planned.decision,
                        renderNeuralFallbackWave = { wordText, lang ->
                            if (!hasNeuralTts) return@synthesizePiece null
                            try {
                                pair
                                    .renderWave(
                                        listOf(SpeechSpan(wordText, lang)),
                                        SpeechCadencePolicy.NORMAL_RATE,
                                    )
                                    .wave
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                null
                            }
                        },
                    )
                } else null
            if (human != null) {
                if (chunk.pauseBefore) {
                    val gap =
                        HumanSpeechStitcher.generateFilteredRoomTone(
                            HumanSpeechStitcher.msToSamples(MessageSpeech.GAP_MS)
                        )
                    queue.send(
                        TimedPcm(
                            PcmWave(
                                HumanSpeechStitcher.SAMPLE_RATE,
                                1,
                                OggOpusDecoder.pcm16ShortsToBytes(gap),
                            ),
                            emptyList(),
                        )
                    )
                }
                val cues =
                    if (activeProjection == null) emptyList()
                    else
                        buildList {
                            for (tw in human.timedWords) {
                                if (tw.endUtf16 <= tw.startUtf16) continue
                                val range =
                                    (chunk.start + tw.startUtf16) until (chunk.start + tw.endUtf16)
                                add(WordCue(tw.startFrame, activeProjection.word(range)))
                                add(WordCue(tw.endFrame, null))
                            }
                        }
                queue.send(TimedPcm(human.wave, cues))
                totalHumanWords += human.humanWordCount
                totalStudioWords += human.studioWordCount
                onRenderedSourceCounts(totalHumanWords, totalStudioWords)
                emittedHuman = true
            } else if (neuralRenderer != null) {
                neuralRenderer.enqueue(chunk, queue)
            }
        }
        return emittedHuman
    }
    if (neuralRenderer != null) {
        for (chunk in chunks) neuralRenderer.enqueue(chunk, queue)
    }
    return false
}
