package co.fallsoft.vipi.chat

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.ui.vipiPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal sealed interface TimelineDayEntry<out T> {
    val stableKey: Any

    data class DayDivider(val day: LocalDate, val timestampMs: Long) : TimelineDayEntry<Nothing> {
        override val stableKey: String = "day-$day"
    }

    data class Message<T>(val item: T, val id: Any) : TimelineDayEntry<T> {
        override val stableKey: Any = id
    }
}

internal fun timelineDayKey(
    timestampMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): LocalDate = Instant.ofEpochMilli(timestampMs).atZone(zoneId).toLocalDate()

internal fun <T> buildTimelineEntries(
    items: List<T>,
    timestampMs: (T) -> Long,
    id: (T) -> Any,
    zoneId: ZoneId = ZoneId.systemDefault(),
): List<TimelineDayEntry<T>> {
    if (items.isEmpty()) return emptyList()
    val entries = ArrayList<TimelineDayEntry<T>>(items.size + 4)
    var currentDay: LocalDate? = null
    for (item in items) {
        val created = timestampMs(item)
        val day = timelineDayKey(created, zoneId)
        if (day != currentDay) {
            entries.add(TimelineDayEntry.DayDivider(day, created))
            currentDay = day
        }
        entries.add(TimelineDayEntry.Message(item, id(item)))
    }
    return entries
}

internal fun <T> timelineItemIndexForId(
    entries: List<TimelineDayEntry<T>>,
    targetId: Any,
    leadingItemCount: Int = 0,
): Int {
    val entryIndex = entries.indexOfFirst { it is TimelineDayEntry.Message && it.id == targetId }
    return if (entryIndex >= 0) leadingItemCount + entryIndex else -1
}

internal fun formatTimelineDayLabel(
    context: Context,
    day: LocalDate,
    timestampMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    nowMs: Long = System.currentTimeMillis(),
): String {
    val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
    val daysAgo = ChronoUnit.DAYS.between(day, today)
    return when (daysAgo) {
        0L -> {
            val todayNoon = today.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
            DateUtils.getRelativeTimeSpanString(todayNoon, todayNoon, DateUtils.DAY_IN_MILLIS)
                .toString()
        }
        1L -> {
            val sentNoon = day.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
            val todayNoon = today.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
            DateUtils.getRelativeTimeSpanString(sentNoon, todayNoon, DateUtils.DAY_IN_MILLIS)
                .toString()
        }
        else -> {
            val flags =
                DateUtils.FORMAT_SHOW_DATE or
                    DateUtils.FORMAT_ABBREV_MONTH or
                    if (day.year == today.year) DateUtils.FORMAT_NO_YEAR
                    else DateUtils.FORMAT_SHOW_YEAR
            DateUtils.formatDateTime(context, timestampMs, flags)
        }
    }
}

@Composable
internal fun TimelineDayDivider(
    day: LocalDate,
    timestampMs: Long,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()
    val label =
        remember(day, timestampMs, locale, today) {
            formatTimelineDayLabel(context, day, timestampMs)
        }
    val palette = vipiPalette()
    ConversationTranscriptItem {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = palette.surface.copy(alpha = 0.94f),
                contentColor = palette.secondary,
                border = BorderStroke(0.75.dp, palette.separator),
                shadowElevation = 0.5.dp,
                modifier = Modifier.testTag("timeline-day-$day"),
            ) {
                Text(
                    text = label,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = palette.secondary,
                )
            }
        }
    }
}
