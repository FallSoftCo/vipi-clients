package co.fallsoft.vipi.chat

import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Presentation only. Exact per-message times remain available to accessibility. */
internal object MessageTimelineMetadata {
    fun exactTime(time: Long, locale: Locale): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, locale)
            .format(Date(time))
}
