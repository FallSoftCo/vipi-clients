package co.fallsoft.vipi.speech

import co.fallsoft.vipi.readings.ChineseReadings
import java.text.Normalizer
import java.util.Locale

/**
 * Encodes an ordered sequence of multi-character Piper phoneme tokens (for example Mandarin pinyin
 * initials, finals, tones, and punctuation) with BOS (`^`), interleaved PAD (`_`), and EOS (`$`).
 */
internal fun piperTokenIds(
    tokens: List<String>,
    phonemeIdMap: Map<String, List<Int>>,
): LongArray {
    val bos = phonemeIdMap["^"] ?: listOf(1)
    val eos = phonemeIdMap["$"] ?: listOf(2)
    val pad = phonemeIdMap["_"] ?: listOf(0)
    val ids = ArrayList<Long>(tokens.size * 2 + 4)
    bos.forEach { ids.add(it.toLong()) }
    pad.forEach { ids.add(it.toLong()) }
    for (token in tokens) {
        val mapped = phonemeIdMap[token] ?: continue
        mapped.forEach { ids.add(it.toLong()) }
        pad.forEach { ids.add(it.toLong()) }
    }
    eos.forEach { ids.add(it.toLong()) }
    return LongArray(ids.size) { ids[it] }
}

/**
 * Offline phonemization helpers for Piper voices using `pinyin` and `text` phoneme types. Reuses
 * Vipi's bundled MIT-licensed `ChineseReadings` table for Mandarin.
 */
internal object PiperPhonemizer {
    private val pinyinInitials =
        listOf(
            "zh",
            "ch",
            "sh",
            "b",
            "p",
            "m",
            "f",
            "d",
            "t",
            "n",
            "l",
            "g",
            "k",
            "h",
            "j",
            "q",
            "x",
            "r",
            "z",
            "c",
            "s",
            "y",
            "w",
        )

    private val mandarinDigits = charArrayOf('零', '一', '二', '三', '四', '五', '六', '七', '八', '九')

    private val sentenceTerminators = setOf('。', '？', '！', '.', '?', '!', '।', '॥', '\n')

    private val pauseTokens = setOf(" ", "，", ",", "、", "：", ":", "；", ";", "—", "…")

    private val pinyinPunctuation =
        setOf("。", ".", "？", "?", "！", "!", "—", "…", "、", "，", ",", "：", ":", "；", ";", " ")

    internal fun expandMandarinDigits(text: String): String {
        if (text.none { it in '0'..'9' }) return text
        return buildString(text.length) {
            for (ch in text) {
                if (ch in '0'..'9') append(mandarinDigits[ch - '0']) else append(ch)
            }
        }
    }

    internal fun splitSentenceSpans(text: String): List<Pair<IntRange, String>> {
        val out = mutableListOf<Pair<IntRange, String>>()
        var start = 0
        fun emitRange(endExclusive: Int) {
            var lo = start
            var hi = endExclusive
            while (lo < hi && text[lo].isWhitespace()) lo++
            while (hi > lo && text[hi - 1].isWhitespace()) hi--
            if (lo < hi) {
                out.add((lo until hi) to text.substring(lo, hi))
            }
        }
        for (i in text.indices) {
            val ch = text[i]
            if (ch == '\n') {
                emitRange(i)
                start = i + 1
                continue
            }
            if (ch in sentenceTerminators) {
                emitRange(i + 1)
                start = i + 1
            }
        }
        emitRange(text.length)
        return out
    }

    internal fun splitSentences(text: String): List<String> =
        splitSentenceSpans(text).map { it.second }

    /**
     * Decomposes a tone-marked Mandarin pinyin syllable (e.g. `nǐ`, `lǜ`, `lüè`, `ài`, `ér`) into
     * the 3-token `[initial, final, tone]` sequence expected by Piper `phoneme_type: "pinyin"`
     * models (`zh_CN-chaowen-medium`), using `Ø` for zero-initial syllables and `1`–`5` for tones.
     */
    internal fun splitPinyinSyllable(markedPinyin: String): List<String> {
        val nfd =
            Normalizer.normalize(markedPinyin.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        if (nfd.isEmpty()) return emptyList()
        var tone = "5"
        val plainBuilder = StringBuilder(nfd.length)
        var i = 0
        while (i < nfd.length) {
            val ch = nfd[i]
            if (ch == 'u' && i + 1 < nfd.length && nfd[i + 1] == '\u0308') {
                plainBuilder.append('v')
                i += 2
                continue
            }
            when (ch) {
                '\u0304' -> tone = "1"
                '\u0301' -> tone = "2"
                '\u030C' -> tone = "3"
                '\u0300' -> tone = "4"
                '\u0302' -> Unit
                '\u0308' -> {
                    if (plainBuilder.isNotEmpty() && plainBuilder[plainBuilder.length - 1] == 'u') {
                        plainBuilder.setCharAt(plainBuilder.length - 1, 'v')
                    }
                }
                else -> if (ch in 'a'..'z') plainBuilder.append(ch)
            }
            i++
        }
        val plain = plainBuilder.toString()
        if (plain.isEmpty()) return emptyList()
        when (plain) {
            "m" -> return listOf("m", "en", tone)
            "n" -> return listOf("Ø", "en", tone)
            "ng" -> return listOf("Ø", "eng", tone)
            "hm" -> return listOf("h", "en", tone)
            "hng" -> return listOf("h", "eng", tone)
            "zh" -> return listOf("zh", "i", tone)
        }
        var initial = "Ø"
        var finalPart = plain
        for (candidate in pinyinInitials) {
            if (plain.startsWith(candidate) && plain.length > candidate.length) {
                initial = candidate
                finalPart = plain.substring(candidate.length)
                break
            }
        }
        finalPart =
            when (finalPart) {
                "ve" -> "ue"
                "van" -> "uan"
                "vn" -> "un"
                else -> finalPart
            }
        if (finalPart.isEmpty()) return emptyList()
        return listOf(initial, finalPart, tone)
    }

    internal fun pinyinSentenceSpans(
        readings: ChineseReadings,
        text: String,
        phonemeIdMap: Map<String, List<Int>>,
    ): List<Pair<IntRange, List<String>>> {
        val result = mutableListOf<Pair<IntRange, List<String>>>()
        for ((range, sentence) in splitSentenceSpans(text)) {
            val expanded = expandMandarinDigits(sentence)
            if (expanded.isBlank()) continue
            val resolved = readings.resolve(expanded, preserveOpaque = false)
            val tokens = ArrayList<String>(resolved.pieces.size * 3)
            var hasSyllable = false
            for (piece in resolved.pieces) {
                if (piece.converted) {
                    val syllableTokens = splitPinyinSyllable(piece.reading)
                    if (syllableTokens.size == 3 && syllableTokens.all { it in phonemeIdMap }) {
                        tokens.addAll(syllableTokens)
                        hasSyllable = true
                    }
                } else {
                    var offset = 0
                    while (offset < piece.source.length) {
                        val cp = piece.source.codePointAt(offset)
                        val count = Character.charCount(cp)
                        val symbol = piece.source.substring(offset, offset + count)
                        if (symbol in pinyinPunctuation && symbol in phonemeIdMap) {
                            val isPause = symbol in pauseTokens
                            if (
                                !isPause || (tokens.isNotEmpty() && tokens.last() !in pauseTokens)
                            ) {
                                tokens.add(symbol)
                            }
                        }
                        offset += count
                    }
                }
            }
            if (hasSyllable && tokens.isNotEmpty()) {
                result.add(range to tokens)
            }
        }
        return result
    }

    internal fun pinyinSentences(
        readings: ChineseReadings,
        text: String,
        phonemeIdMap: Map<String, List<Int>>,
    ): List<List<String>> = pinyinSentenceSpans(readings, text, phonemeIdMap).map { it.second }
}
