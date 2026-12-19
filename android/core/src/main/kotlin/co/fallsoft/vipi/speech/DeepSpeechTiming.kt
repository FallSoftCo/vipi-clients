package co.fallsoft.vipi.speech

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** UTF-16 ranges in the spoken script, frame offsets in the unmodified PCM. */
data class DeepCue(val frame: Int, val range: IntRange?, val native: Boolean = false)

data class ValidatedSpeechMarks(
    val marks: List<SpeechMark>,
    val rejectedCount: Int,
)

object DeepSpeechTiming {
    private fun hasLetterOrDigit(text: String, start: Int, end: Int): Boolean =
        text.substring(start, end).codePoints().anyMatch(Character::isLetterOrDigit)

    /**
     * Strictly validates engine-reported `onRangeStart` marks against the rendered PCM wave.
     * Rejects the entire list whenever any monotonic/valid-range mark overflows `totalFrames` (OEM
     * byte-offset `2 * frame` bugs) or when marks show UTF-16 character-offset or millisecond unit
     * compression across voiced speech.
     */
    fun validateReportedMarks(
        text: String,
        reported: List<SpeechMark>,
        wave: PcmWave,
    ): ValidatedSpeechMarks {
        if (reported.isEmpty()) return ValidatedSpeechMarks(emptyList(), 0)
        val totalFrames = wave.samples.size / (2 * wave.channels)
        if (totalFrames <= 0) return ValidatedSpeechMarks(emptyList(), reported.size)
        val nonSynthetic = reported.filter { !it.synthetic }
        if (nonSynthetic.isEmpty()) return ValidatedSpeechMarks(emptyList(), reported.size)
        val hasOverflowMark = nonSynthetic.any {
            it.start >= 0 && it.end > it.start && it.end <= text.length && it.frame >= totalFrames
        }
        if (hasOverflowMark) return ValidatedSpeechMarks(emptyList(), reported.size)
        val valid = nonSynthetic.filter {
            it.start >= 0 &&
                it.end > it.start &&
                it.end <= text.length &&
                it.frame in 0 until totalFrames
        }
        if (valid.isEmpty()) return ValidatedSpeechMarks(emptyList(), reported.size)
        val sound = audibleRuns(wave, totalFrames)
        if (!areMarksPlausibleForAudio(text, valid, sound, wave.sampleRate)) {
            return ValidatedSpeechMarks(emptyList(), reported.size)
        }
        return ValidatedSpeechMarks(valid, reported.size - valid.size)
    }

    internal fun areMarksPlausibleForAudio(
        text: String,
        marks: List<SpeechMark>,
        sound: List<IntRange>,
        sampleRate: Int,
    ): Boolean {
        if (marks.isEmpty()) return true
        if (sound.isEmpty()) return false
        val lexicalMarks = marks.filter {
            it.start >= 0 &&
                it.end > it.start &&
                it.end <= text.length &&
                hasLetterOrDigit(text, it.start, it.end)
        }
        if (lexicalMarks.isEmpty()) return false
        val voicedFrames = sound.sumOf { it.last - it.first + 1 }
        val voicedMs = voicedFrames * 1000.0 / sampleRate.coerceAtLeast(1)
        if (lexicalMarks.size >= 3 && voicedMs > 500.0) {
            val sortedByStart = lexicalMarks.sortedBy { it.start }
            val lastMark = sortedByStart.last()
            val maxFrame = lexicalMarks.maxOf { it.frame }
            val lastAudibleRun = sound.last()
            if (maxFrame <= text.length * 2) return false
            if (lastMark.frame < lastAudibleRun.first * 0.35) return false
            val voicedStart = sound.first().first
            val voicedSpan = (lastAudibleRun.last - voicedStart).coerceAtLeast(1)
            if (lastMark.frame < voicedStart + (voicedSpan * 0.15).toInt()) return false
        }
        return true
    }

    private fun isAlignedToAudibleRuns(
        frame: Int,
        sound: List<IntRange>,
        sampleRate: Int,
    ): Boolean {
        val leadIn = (sampleRate * 0.12).toInt()
        return sound.any { run ->
            frame >= (run.first - leadIn).coerceAtLeast(0) && frame <= run.last
        }
    }

    fun cues(text: String, words: List<IntRange>, wave: PcmWave): List<DeepCue> {
        val frames = wave.samples.size / (2 * wave.channels)
        if (words.isEmpty() || frames == 0) return emptyList()
        val sound = audibleRuns(wave, frames)
        if (sound.isEmpty()) return emptyList()
        val validated = validateReportedMarks(text, wave.marks, wave).marks
        val marks = validated.filter {
            it.frame in 0 until frames &&
                it.start in 0 until it.end &&
                it.end <= text.length &&
                hasLetterOrDigit(text, it.start, it.end)
        }
        // Duplicate or reversed offsets cannot serve as independent observations.
        fun ordered(a: SpeechMark, b: SpeechMark) = a.end <= b.start && a.frame < b.frame
        val candidates = marks.sortedBy { it.start }
        val orderedAnchors =
            candidates
                .filterIndexed { i, mark ->
                    (i == 0 || ordered(candidates[i - 1], mark)) &&
                        (i == candidates.lastIndex || ordered(mark, candidates[i + 1]))
                }
                .takeIf { kept -> kept.zipWithNext().all { (a, b) -> ordered(a, b) } }
                .orEmpty()
        // Never allow proportional/synthetic or dead-silence marks to bypass voiced-run alignment.
        val allAligned =
            orderedAnchors.isNotEmpty() &&
                orderedAnchors.all { isAlignedToAudibleRuns(it.frame, sound, wave.sampleRate) }
        val anchors = if (allAligned) orderedAnchors else emptyList()
        val complete =
            anchors.isNotEmpty() &&
                !hasLetterOrDigit(text, 0, anchors.first().start) &&
                !hasLetterOrDigit(text, anchors.last().end, text.length) &&
                anchors.zipWithNext().all { (a, b) -> !hasLetterOrDigit(text, a.end, b.start) }
        val result =
            if (complete) anchors.map { DeepCue(it.frame, it.start until it.end, true) }
            else interpolate(text, words, sound, anchors)
        // Clear active ink when the recorded voice is quiet. An engine can
        // place a true word onset just inside the lead-in to a voice segment.
        val changes = result.toMutableList()
        for (run in sound) changes += DeepCue(run.last + 1, null)
        return changes.sortedWith(compareBy<DeepCue> { it.frame }.thenBy { it.range != null })
    }

    private fun interpolate(
        text: String,
        words: List<IntRange>,
        runs: List<IntRange>,
        native: List<SpeechMark>,
    ): List<DeepCue> {
        // Map a fraction onto voiced frames. Long pauses and the WAV's leading
        // and trailing silence consume no share of a word's duration.
        fun position(frame: Int) = runs.sumOf {
            (frame - it.first).coerceIn(0, it.last - it.first + 1)
        }
        fun frameAt(position: Int): Int {
            var left = position
            for (run in runs) {
                val length = run.last - run.first + 1
                if (left < length) return run.first + left
                left -= length
            }
            return runs.last().last
        }
        val weight = DoubleArray(words.size + 1)
        val times = IntArray(words.size + 1) { -1 }
        val measured = BooleanArray(words.size)
        for ((i, range) in words.withIndex()) {
            // A longer word generally takes more time, but not one syllable per letter.
            weight[i + 1] =
                weight[i] + sqrt(text.codePointCount(range.first, range.last + 1).toDouble())
            native
                .singleOrNull { it.start == range.first && it.end <= range.last + 1 }
                ?.let {
                    times[i] = it.frame
                    measured[i] = true
                }
        }
        if (times[0] < 0) times[0] = runs.first().first
        times[words.size] = maxOf(runs.last().last + 1, times.max() + 1)
        val gaps = runs.drop(1).map { it.first }
        val fixed = times.indices.filter { times[it] >= 0 }
        for ((lo, hi) in fixed.zipWithNext()) {
            var start = lo
            fun predict(i: Int): Int {
                val fraction = (weight[i] - weight[start]) / (weight[hi] - weight[start])
                return frameAt(
                    (position(times[start]) +
                            fraction * (position(times[hi]) - position(times[start])))
                        .roundToInt()
                )
            }
            // A material pause near a written clause boundary is stronger
            // evidence for the next word than proportional timing alone.
            for (i in lo + 1 until hi) {
                val punctuation = text.substring(words[i - 1].last + 1, words[i].first)
                if (punctuation.none { it in ".,!?;:،؛。！？、，：；…\n" }) continue
                val predicted = predict(i)
                val gap =
                    gaps
                        .filter { it > times[start] && it < times[hi] }
                        .minByOrNull { abs(it - predicted) } ?: continue
                if (
                    abs(position(gap) - position(predicted)) >
                        (position(times[hi]) - position(times[start])) / 5
                )
                    continue
                val end = position(gap)
                for (j in start + 1 until i) {
                    val share = (weight[j] - weight[start]) / (weight[i] - weight[start])
                    times[j] =
                        frameAt(
                            (position(times[start]) + share * (end - position(times[start])))
                                .roundToInt()
                        )
                }
                times[i] = gap
                start = i
            }
            for (i in start + 1 until hi) times[i] = predict(i)
        }
        return words.indices.map { DeepCue(times[it], words[it], measured[it]) }
    }

    private fun audibleRuns(wave: PcmWave, frames: Int): List<IntRange> {
        val step = maxOf(1, wave.sampleRate / 100) // 10 ms mean absolute amplitude.
        val levels =
            IntArray((frames + step - 1) / step) { block ->
                val first = block * step * wave.channels
                val last = minOf((block + 1) * step, frames) * wave.channels
                var sum = 0L
                for (sample in first until last) {
                    val i = sample * 2
                    sum +=
                        abs(
                            (wave.samples[i + 1].toInt() shl 8) or (wave.samples[i].toInt() and 255)
                        )
                }
                (sum / (last - first)).toInt()
            }
        val peak = levels.max()
        if (peak == 0) return emptyList()
        val threshold = maxOf(1, peak / 45)
        return buildList {
            var first = -1
            var last = -1
            for (i in levels.indices) if (levels[i] >= threshold) {
                if (first < 0) first = i
                else if (i - last > 16) {
                    add(first * step until (last + 1) * step)
                    first = i
                }
                last = i
            }
            add(first * step until minOf((last + 1) * step, frames))
        }
    }
}
