package co.fallsoft.vipi.speech

import android.content.Context
import android.icu.text.BreakIterator
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.PronunciationWordTokenizer
import co.fallsoft.vipi.immersion.WordReplacement
import co.fallsoft.vipi.pronunciation.StudioPhraseResolver
import co.fallsoft.vipi.readings.FullMessageReadings
import co.fallsoft.vipi.readings.LexicalWordSegmentation
import java.util.Locale

internal typealias PlayingWord = co.fallsoft.vipi.readings.PlayingWord

internal data class SpeechPiece(val text: String, val start: Int, val pauseBefore: Boolean = false)

enum class SpeechState {
    PREPARING,
    READY,
    RENDERING,
    PLAYING,
    UNAVAILABLE,
}

/**
 * Small playback boundary for ownership/error tests; production always uses SpeechPlayback with the
 * actual local voice and PCM player.
 */
internal interface ConversationSpeech {
    val state: SpeechState
    val error: String?
    val activeMessage: String?
    val interruption: Long
    val playingWord: PlayingWord?
        get() = null

    val activePronunciationLabel: String?
        get() = null

    val activePronunciationMessageId: String?
        get() = activeMessage

    fun toggle(message: String, spans: List<SpeechSpan>)

    fun toggleTranslation(message: String, value: FullMessageTranslation) {
        val text =
            value.words?.takeIf { it.isNotEmpty() }?.joinToString(" ") { it.target }
                ?: value.practiceText
        toggle(message, listOf(SpeechSpan(text, value.practiceLanguage)))
    }

    fun toggleTranslation(message: String, value: FullMessageTranslation, focusedWordIndex: Int?) {
        val focusedTarget = MessageSpeech.focusedTargetText(value, focusedWordIndex)
        if (focusedTarget == null) {
            toggleTranslation(message, value)
        } else {
            toggle(message, listOf(SpeechSpan(focusedTarget, value.practiceLanguage)))
        }
    }

    fun stop()

    fun stopFromMessageTap(message: String) {
        stop()
    }

    fun resetCadence() = Unit

    fun showMutedVolumeControl()

    fun failureMessage(): String
}

internal object MessageSpeech {
    const val GAP_MS = 160

    fun focusedTargetText(value: FullMessageTranslation, focusedWordIndex: Int?): String? {
        val words = value.words ?: return null
        if (focusedWordIndex == null || focusedWordIndex !in words.indices) return null
        val ranges = WordReplacement.ranges(words, reading = false)
        val run =
            StudioPhraseResolver.resolveFocusedPracticeRun(
                practiceText = value.practiceText,
                wordRangesUtf16 = ranges,
                focusedWordIndex = focusedWordIndex,
                language = value.practiceLanguage,
                wordCounter = ::countPracticeWords,
            ) ?: return words.getOrNull(focusedWordIndex)?.target
        return run.text
    }

    fun pieces(value: FullMessageTranslation, focusedWordIndex: Int? = null): List<SpeechPiece> {
        val words = value.words
        val text = value.practiceText
        if (words == null) return fullMessagePieces(text, value.practiceLanguage)
        if (focusedWordIndex != null && focusedWordIndex in words.indices) {
            val ranges = WordReplacement.ranges(words, reading = false)
            val resolvedRun =
                StudioPhraseResolver.resolveFocusedPracticeRun(
                    practiceText = text,
                    wordRangesUtf16 = ranges,
                    focusedWordIndex = focusedWordIndex,
                    language = value.practiceLanguage,
                    wordCounter = ::countPracticeWords,
                )
            val range =
                if (resolvedRun != null) {
                    resolvedRun.startUtf16 until resolvedRun.endUtf16
                } else {
                    ranges[focusedWordIndex]
                }
            val part = text.substring(range)
            var offset = 0
            return SpeechChunks.plan(listOf(SpeechSpan(part, value.practiceLanguage))).map { spans
                ->
                val chunk = spans.joinToString("") { it.text }
                val start = part.indexOf(chunk, offset)
                offset = start + chunk.length
                SpeechPiece(chunk, range.first + start, pauseBefore = false)
            }
        }
        val runs =
            buildList<IntRange> {
                val ranges = WordReplacement.ranges(words, reading = false)
                for (range in ranges) {
                    val previous = lastOrNull()
                    val separate =
                        previous == null ||
                            text.substring(previous.last + 1, range.first).codePoints().anyMatch {
                                Character.isLetterOrDigit(it) ||
                                    Character.getType(it) == Character.OTHER_SYMBOL.toInt()
                            }
                    if (separate) add(range) else this[lastIndex] = previous.first..range.last
                }
            }
        return runs.flatMapIndexed { index, run ->
            val part = text.substring(run)
            var offset = 0
            SpeechChunks.plan(listOf(SpeechSpan(part, value.practiceLanguage))).map { spans ->
                val chunk = spans.joinToString("") { it.text }
                // SpeechChunks omits whitespace-only chunks on very long messages.
                val start = part.indexOf(chunk, offset)
                offset = start + chunk.length
                SpeechPiece(chunk, run.first + start, index > 0 && start == 0)
            }
        }
    }

    private fun fullMessagePieces(text: String, language: String): List<SpeechPiece> {
        require(text.length <= SpeechChunks.MAX_MESSAGE_UTF16)
        // Bound buffering, cancellation latency and PCM memory on long posts.
        // Ordinary chat turns fit in one render, including their punctuation.
        val limit = 480
        if (text.length <= limit) return listOf(SpeechPiece(text, 0))
        val sentences =
            BreakIterator.getSentenceInstance(Locale.forLanguageTag(language)).apply {
                setText(text)
            }
        val words =
            BreakIterator.getWordInstance(Locale.forLanguageTag(language)).apply { setText(text) }
        return buildList {
            var start = 0
            while (start < text.length) {
                var end = minOf(start + limit, text.length)
                if (end < text.length) {
                    val sentenceEnd = sentences.preceding(end + 1)
                    val wordEnd = if (sentenceEnd > start) sentenceEnd else words.preceding(end + 1)
                    if (wordEnd > start) end = wordEnd
                    else if (Character.isHighSurrogate(text[end - 1])) end--
                }
                val piece = text.substring(start, end)
                if (piece.isNotBlank()) add(SpeechPiece(piece, start))
                start = end
            }
        }
    }

    private fun countPracticeWords(slice: String, language: String): Int =
        PronunciationWordTokenizer.tokenize(slice, language).count { it.canonicalKey.isNotEmpty() }

    fun lexicalRanges(text: String, language: String): List<IntRange> =
        LexicalWordSegmentation.lexicalRanges(text, language)
}

/**
 * Uses offsets supplied by the same reading producers that drew the bubble. A cached reading with a
 * different spelling cannot acquire unrelated offsets.
 */
internal class SpeechProjection(
    private val identity: Boolean,
    private val entries: List<PlayingWord>,
) {
    fun word(range: IntRange): PlayingWord {
        if (identity) return PlayingWord(range, range)
        val found = entries.binarySearch { it.script.last.compareTo(range.first) }
        val index = if (found >= 0) found else -found - 1
        val first = entries.getOrNull(index) ?: return PlayingWord(range, null)
        if (first.script.first > range.last) return PlayingWord(range, null)
        var last = first
        var next = index + 1
        while (next < entries.size && entries[next].script.first <= range.last) last =
            entries[next++]
        val start = first.reading?.first
        val end = last.reading?.last
        return PlayingWord(range, if (start != null && end != null) start..end else null)
    }

    companion object {
        fun build(context: Context, value: FullMessageTranslation): SpeechProjection {
            val guide = value.practiceReading ?: return SpeechProjection(true, emptyList())
            if (guide == value.practiceText) return SpeechProjection(true, emptyList())
            val entries = mutableListOf<PlayingWord>()
            fun align(text: String, reading: String, base: Int, guideBase: Int) {
                val marks =
                    FullMessageReadings.spokenAlignment(
                        context,
                        text,
                        reading,
                        value.practiceLanguage,
                    )
                for (mark in marks) {
                    val r = mark.reading ?: continue
                    entries +=
                        PlayingWord(
                            base + mark.script.first..base + mark.script.last,
                            guideBase + r.first..guideBase + r.last,
                        )
                }
            }
            val words = value.words
            if (words == null) align(value.practiceText, guide, 0, 0)
            else {
                val script = WordReplacement.ranges(words, false)
                val roman = WordReplacement.ranges(words, true)
                for ((i, word) in words.withIndex()) align(
                    word.target,
                    word.reading ?: word.target,
                    script[i].first,
                    roman[i].first,
                )
            }
            return SpeechProjection(false, entries)
        }
    }
}
