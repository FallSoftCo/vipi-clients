package co.fallsoft.vipi.chat

import android.content.Context
import android.icu.text.DateFormat as IcuDateFormat
import android.icu.text.DisplayContext
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.TimeZone as IcuTimeZone
import android.icu.util.ULocale
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import co.fallsoft.vipi.immersion.AmbientChromeLocale
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

internal sealed interface TimelineDayEntry<out T> {
    val stableKey: Any
    val contentType: String

    data class DayDivider(
        val day: LocalDate,
        val timestampMs: Long,
        val occurrence: Int = 0,
    ) : TimelineDayEntry<Nothing> {
        override val stableKey: String = if (occurrence == 0) "day-$day" else "day-$day#$occurrence"
        override val contentType: String = "day-divider"
    }

    data class UnreadDigestEntry(val digest: UnreadDigest) : TimelineDayEntry<Nothing> {
        override val stableKey: String = "unread-digest-${digest.firstUnreadMessageId}"
        override val contentType: String = "unread-digest"
    }

    data class Message<T>(val item: T, val id: Any) : TimelineDayEntry<T> {
        override val stableKey: Any = id
        override val contentType: String = "message"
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
    unreadDigest: UnreadDigest? = null,
): List<TimelineDayEntry<T>> {
    if (items.isEmpty()) return emptyList()
    val entries = ArrayList<TimelineDayEntry<T>>(items.size + 5)
    var currentDay: LocalDate? = null
    val seenDividerCounts = HashMap<LocalDate, Int>()
    val digestTargetId = unreadDigest?.firstUnreadMessageId
    var digestInserted = false
    for (item in items) {
        val created = timestampMs(item)
        val day = timelineDayKey(created, zoneId)
        if (day != currentDay) {
            val occurrence = seenDividerCounts.getOrDefault(day, 0)
            seenDividerCounts[day] = occurrence + 1
            entries.add(TimelineDayEntry.DayDivider(day, created, occurrence))
            currentDay = day
        }
        val itemId = id(item)
        if (unreadDigest != null && !digestInserted && itemId.toString() == digestTargetId) {
            entries.add(TimelineDayEntry.UnreadDigestEntry(unreadDigest))
            digestInserted = true
        }
        entries.add(TimelineDayEntry.Message(item, itemId))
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
    context: Context?,
    day: LocalDate,
    timestampMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    nowMs: Long = System.currentTimeMillis(),
    targetLanguage: String? = null,
    showingMeaning: Boolean = false,
    osLocale: Locale = Locale.getDefault(),
): String {
    val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
    val daysAgo = ChronoUnit.DAYS.between(day, today)
    val useTargetLocale = !showingMeaning && !targetLanguage.isNullOrBlank()
    val displayLocale = if (useTargetLocale) Locale.forLanguageTag(targetLanguage) else osLocale
    return when (daysAgo) {
        0L,
        1L -> {
            val direction =
                if (daysAgo == 0L) RelativeDateTimeFormatter.Direction.THIS
                else RelativeDateTimeFormatter.Direction.LAST
            runCatching {
                RelativeDateTimeFormatter.getInstance(
                        ULocale.forLocale(displayLocale),
                        null,
                        RelativeDateTimeFormatter.Style.LONG,
                        DisplayContext.CAPITALIZATION_FOR_STANDALONE,
                    )
                    .format(direction, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
            }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: AmbientChromeLocale.fallbackRelativeDayLabel(
                    displayLocale.toLanguageTag(),
                    daysAgo,
                )
                ?: if (context != null && !useTargetLocale) {
                    val sentNoon = day.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
                    val todayNoon = today.atTime(12, 0).atZone(zoneId).toInstant().toEpochMilli()
                    runCatching {
                        DateUtils.getRelativeTimeSpanString(
                                sentNoon,
                                todayNoon,
                                DateUtils.DAY_IN_MILLIS,
                            )
                            .toString()
                    }
                        .getOrNull()
                } else {
                    null
                }
                ?: if (daysAgo == 0L) "Today" else "Yesterday"
        }
        else -> {
            val skeleton = if (day.year == today.year) "MMMd" else "yMMMd"
            runCatching {
                val formatter = IcuDateFormat.getInstanceForSkeleton(skeleton, displayLocale)
                formatter.timeZone = IcuTimeZone.getTimeZone(zoneId.id)
                formatter.format(Date(timestampMs))
            }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: run {
                    if (context != null && !useTargetLocale) {
                        val flags =
                            DateUtils.FORMAT_SHOW_DATE or
                                DateUtils.FORMAT_ABBREV_MONTH or
                                if (day.year == today.year) DateUtils.FORMAT_NO_YEAR
                                else DateUtils.FORMAT_SHOW_YEAR
                        runCatching { DateUtils.formatDateTime(context, timestampMs, flags) }
                            .getOrNull()
                    } else null
                }
                ?: DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    .withLocale(displayLocale)
                    .format(Instant.ofEpochMilli(timestampMs).atZone(zoneId))
        }
    }
}

@Composable
internal fun TimelineDayDivider(
    day: LocalDate,
    timestampMs: Long,
    modifier: Modifier = Modifier,
    targetLanguage: String? = null,
    showingMeaning: Boolean = false,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val motionEnabled = rememberVipiMotionEnabled()
    val today = LocalDate.now()
    val label =
        remember(day, timestampMs, locale, today, targetLanguage, showingMeaning) {
            formatTimelineDayLabel(
                context = context,
                day = day,
                timestampMs = timestampMs,
                targetLanguage = targetLanguage,
                showingMeaning = showingMeaning,
                osLocale = locale,
            )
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
                AnimatedContent(
                    targetState = label,
                    transitionSpec = {
                        fadeIn(VipiMotion.inkCrossfadeSpec(motionEnabled)) togetherWith
                            fadeOut(VipiMotion.inkCrossfadeSpec(motionEnabled))
                    },
                    label = "timeline-day-label",
                ) { shownLabel ->
                    Text(
                        text = shownLabel,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = palette.secondary,
                    )
                }
            }
        }
    }
}
