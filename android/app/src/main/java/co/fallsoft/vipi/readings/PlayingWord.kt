package co.fallsoft.vipi.readings

import android.icu.text.BreakIterator
import java.util.Locale

/** Coordinates are UTF-16 offsets into the two actual faces of a message. */
internal data class PlayingWord(val script: IntRange, val reading: IntRange?)

internal object LexicalWordSegmentation {
    fun lexicalRanges(text: String, language: String): List<IntRange> {
        val iterator = BreakIterator.getWordInstance(Locale.forLanguageTag(language))
        iterator.setText(text)
        return buildList {
            var start = iterator.first()
            var end = iterator.next()
            while (end != BreakIterator.DONE) {
                if (text.substring(start, end).codePoints().anyMatch(Character::isLetterOrDigit))
                    add(start until end)
                start = end
                end = iterator.next()
            }
        }
    }
}
