package co.fallsoft.vipi.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.LocalRoutineException
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.roundToInt

/** The 4 story beats of the Character-Illustrated Etiquette & Rhythm Wizard. */
internal enum class EtiquetteStoryBeat(val index: Int, val label: String, val headline: String) {
    SUN_AND_MOON(0, "Rhythm", "Your Sun & Moon Rhythm"),
    QUIET_HOLDS(1, "Quiet Holds", "Gentle Quiet Holds"),
    WHO_CAN_KNOCK(2, "Knocks", "Who Can Knock Gently"),
    HORIZON_PREVIEW(3, "Preview", "Your Living Horizon Preview");

    fun next(): EtiquetteStoryBeat = entries.getOrNull(index + 1) ?: this

    fun previous(): EtiquetteStoryBeat = entries.getOrNull(index - 1) ?: this

    companion object {
        fun fromIndex(index: Int): EtiquetteStoryBeat =
            entries.firstOrNull { it.index == index } ?: SUN_AND_MOON
    }
}

/** Pure JVM-testable celestial math and persistence projection helpers for the 4-beat wizard. */
internal object CelestialRhythmMath {
    const val MINUTES_PER_DAY = 1440
    const val DEFAULT_WAKE_MIN = 7 * 60
    const val DEFAULT_SLEEP_MIN = 23 * 60

    fun clampMinuteOfDay(minute: Int): Int {
        val mod = minute % MINUTES_PER_DAY
        return if (mod < 0) mod + MINUTES_PER_DAY else mod
    }

    const val MAX_ARC_DRAG_MIN = 1425

    fun snapMinute(minute: Int, stepMinutes: Int = 15): Int {
        val step = stepMinutes.coerceAtLeast(1)
        val clamped = clampMinuteOfDay(minute)
        val snapped = ((clamped.toFloat() / step).roundToInt()) * step
        return clampMinuteOfDay(snapped)
    }

    /** Snaps drag position onto the semicircle without wrapping `23:55` back to `00:00`. */
    fun snapMinuteClamped(minute: Int, stepMinutes: Int = 15): Int {
        val step = stepMinutes.coerceAtLeast(1)
        val safe = minute.coerceIn(0, MAX_ARC_DRAG_MIN)
        return (((safe.toFloat() / step).roundToInt()) * step).coerceIn(0, MAX_ARC_DRAG_MIN)
    }

    /** Maps `0..1439` to a semicircle arch angle in degrees (`180°` midnight left → `0°` right). */
    fun minuteToArcAngleDeg(minute: Int): Float =
        180f - (clampMinuteOfDay(minute).toFloat() / MINUTES_PER_DAY.toFloat()) * 180f

    /**
     * Converts pointer coordinates relative to arc center into `[0f, 1f]` across the upper arch.
     * Supports normalized ellipse coordinates and RTL horizontal mirroring.
     */
    fun arcFractionFromOffset(dx: Float, dy: Float, isRtl: Boolean = false): Float {
        val adjDx = if (isRtl) -dx else dx
        if (dy >= 0f) return if (adjDx <= 0f) 0f else 1f
        val rawRad = atan2((-dy).toDouble(), adjDx.toDouble())
        val deg = Math.toDegrees(rawRad).toFloat().coerceIn(0f, 180f)
        return ((180f - deg) / 180f).coerceIn(0f, 1f)
    }

    /** Daylight warmth blend: `0f` = deep indigo night, `0.5f` = apricot dawn/dusk, `1f` = day. */
    fun skyBlendForMinute(minuteOfDay: Int): Float {
        val m = clampMinuteOfDay(minuteOfDay)
        val hour = m / 60f
        return when {
            hour < 5f || hour >= 22f -> 0f
            hour < 8f -> (hour - 5f) / 3f
            hour < 17f -> 1f
            else -> 1f - ((hour - 17f) / 5f)
        }.coerceIn(0f, 1f)
    }

    fun quietDurationMinutes(sleepStartMin: Int, wakeMin: Int): Int {
        val s = clampMinuteOfDay(sleepStartMin)
        val w = clampMinuteOfDay(wakeMin)
        return if (w >= s) (w - s) else (MINUTES_PER_DAY - s) + w
    }

    fun isMinuteInQuietWindow(minute: Int, sleepStartMin: Int, wakeMin: Int): Boolean {
        val m = clampMinuteOfDay(minute)
        val s = clampMinuteOfDay(sleepStartMin)
        val w = clampMinuteOfDay(wakeMin)
        if (s == w) return false
        return if (s < w) m in s until w else (m >= s || m < w)
    }

    fun formatMinute(
        minuteOfDay: Int,
        locale: Locale = Locale.getDefault(),
        is24Hour: Boolean = false,
    ): String {
        val clamped = clampMinuteOfDay(minuteOfDay)
        val time = LocalTime.of(clamped / 60, clamped % 60)
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        return DateTimeFormatter.ofPattern(pattern, locale).format(time)
    }

    fun buildRoutineSchedule(
        existingBlocks: List<LocalRoutineBlock>,
        sleepStartMin: Int,
        wakeMin: Int,
        downtimeEnabled: Boolean,
        shareRoutineHint: Boolean,
        serverQuietWindowEnabled: Boolean,
        exception: LocalRoutineException?,
        tz: String = ZoneId.systemDefault().id,
    ): LocalRoutineSchedule {
        val s = clampMinuteOfDay(sleepStartMin)
        val w = clampMinuteOfDay(wakeMin)
        val retained = existingBlocks.filterNot { it.kind == RoutineWindowKind.DOWNTIME }
        val blocks =
            if (downtimeEnabled && s != w) {
                retained +
                    LocalRoutineBlock(
                        id = "downtime",
                        kind = RoutineWindowKind.DOWNTIME,
                        zone = VipiTownZone.SLEEPING,
                        vibe = VipiTownVibe.QUIET,
                        days = WeekdayMask.ALL_DAYS,
                        startMin = s,
                        endMin = w,
                    )
            } else {
                retained
            }
        return LocalRoutineSchedule(
            tz = tz,
            blocks = blocks,
            shareRoutineHint = shareRoutineHint,
            serverQuietWindowEnabled = serverQuietWindowEnabled,
            exception = exception,
        )
    }

    fun applyToHorizonRhythm(
        base: MeHorizonRhythmConfig,
        wakeMin: Int,
        sleepMin: Int,
        slowerWeekends: Boolean,
        gentleFriendChimes: Boolean,
    ): MeHorizonRhythmConfig =
        base.copy(
            wakeMinuteOfDay = clampMinuteOfDay(wakeMin),
            sleepStartMinute = clampMinuteOfDay(sleepMin),
            slowerWeekends = slowerWeekends,
            gentleFriendChimes = gentleFriendChimes,
        )
}

internal class EtiquetteWizardState {
    var loaded by mutableStateOf(false)
    var existingBlocks by mutableStateOf<List<LocalRoutineBlock>>(emptyList())
    var wakeMin by mutableIntStateOf(CelestialRhythmMath.DEFAULT_WAKE_MIN)
    var sleepMin by mutableIntStateOf(CelestialRhythmMath.DEFAULT_SLEEP_MIN)
    var downtimeEnabled by mutableStateOf(true)
    var shareRoutineHint by mutableStateOf(true)
    var serverQuietWindow by mutableStateOf(false)
    var urgentKnockEnabled by mutableStateOf(false)
    var slowerWeekends by mutableStateOf(true)
    var gentleFriendChimes by mutableStateOf(true)
    var activeException by mutableStateOf<LocalRoutineException?>(null)
    var saving by mutableStateOf(false)
    var savedBanner by mutableStateOf(false)
    var saveError by mutableStateOf(false)

    fun hydrate(
        schedule: LocalRoutineSchedule,
        urgentKnock: Boolean,
        horizonRhythm: MeHorizonRhythmConfig?,
    ) {
        existingBlocks = schedule.blocks
        shareRoutineHint = schedule.shareRoutineHint
        serverQuietWindow = schedule.serverQuietWindowEnabled
        activeException = schedule.exception
        urgentKnockEnabled = urgentKnock
        val dt = schedule.blocks.firstOrNull { it.kind == RoutineWindowKind.DOWNTIME }
        if (dt != null) {
            downtimeEnabled = true
            sleepMin = CelestialRhythmMath.clampMinuteOfDay(dt.startMin)
            wakeMin = CelestialRhythmMath.clampMinuteOfDay(dt.endMin)
        } else if (horizonRhythm != null) {
            downtimeEnabled = true
            wakeMin = CelestialRhythmMath.clampMinuteOfDay(horizonRhythm.wakeMinuteOfDay)
            sleepMin = CelestialRhythmMath.clampMinuteOfDay(horizonRhythm.sleepStartMinute)
        }
        if (horizonRhythm != null) {
            slowerWeekends = horizonRhythm.slowerWeekends
            gentleFriendChimes = horizonRhythm.gentleFriendChimes
        }
        loaded = true
    }

    fun toSchedule(tz: String = ZoneId.systemDefault().id): LocalRoutineSchedule =
        CelestialRhythmMath.buildRoutineSchedule(
            existingBlocks = existingBlocks,
            sleepStartMin = sleepMin,
            wakeMin = wakeMin,
            downtimeEnabled = downtimeEnabled,
            shareRoutineHint = shareRoutineHint,
            serverQuietWindowEnabled = serverQuietWindow,
            exception = activeException,
            tz = tz,
        )
}

internal object EtiquetteArtworkPalette {
    val SunGold = Color(0xFFF6B756)
    val DawnPeach = Color(0xFFF3B08E)
    val NoonBlue = Color(0xFFA7CFE8)
    val DuskCoral = Color(0xFFE08C79)
    val NightIndigo = Color(0xFF1F2642)
    val NightDeep = Color(0xFF15192E)
    val LanternGlow = Color(0xFFFFD37A)
    val LanternAmber = Color(0xFFE89843)
    val WarmCream = Color(0xFFFFF7EA)
    val CharacterTerracotta = Color(0xFFD9725B)
    val CharacterHair = Color(0xFF3E2B27)
    val BlanketTeal = Color(0xFF3A5A6E)
}

internal fun DrawScope.drawHorizonMound(path: Path, color: Color, yRatio: Float) {
    path.reset()
    path.moveTo(0f, size.height)
    path.lineTo(0f, size.height * yRatio)
    path.quadraticTo(
        size.width * 0.5f,
        size.height * (yRatio - 0.14f),
        size.width,
        size.height * yRatio,
    )
    path.lineTo(size.width, size.height)
    path.close()
    drawPath(path, color = color)
}

internal fun DrawScope.drawMorningVipiCharacter(base: Offset, cupPath: Path) {
    val p = EtiquetteArtworkPalette
    drawCircle(p.CharacterTerracotta, radius = 16f, center = Offset(base.x, base.y - 4f))
    drawCircle(p.WarmCream, radius = 12f, center = Offset(base.x, base.y - 26f))
    drawArc(p.CharacterHair, 190f, 160f, false, Offset(base.x - 13f, base.y - 40f), Size(26f, 20f))
    drawLine(
        p.WarmCream,
        Offset(base.x - 10f, base.y - 10f),
        Offset(base.x - 24f, base.y - 34f),
        6f,
        StrokeCap.Round,
    )
    drawRoundRect(
        p.WarmCream,
        Offset(base.x + 12f, base.y - 22f),
        Size(14f, 16f),
        CornerRadius(3f, 3f),
    )
    cupPath.reset()
    cupPath.moveTo(base.x + 16f, base.y - 26f)
    cupPath.quadraticTo(base.x + 21f, base.y - 33f, base.x + 18f, base.y - 39f)
    drawPath(
        cupPath,
        p.WarmCream.copy(alpha = 0.7f),
        style = Stroke(width = 2.5f, cap = StrokeCap.Round),
    )
}

internal fun DrawScope.drawEveningVipiCharacter(base: Offset) {
    val p = EtiquetteArtworkPalette
    drawCircle(p.BlanketTeal, radius = 16f, center = Offset(base.x, base.y - 4f))
    drawCircle(p.WarmCream, radius = 12f, center = Offset(base.x, base.y - 25f))
    drawArc(p.CharacterHair, 185f, 170f, false, Offset(base.x - 13f, base.y - 39f), Size(26f, 18f))
    drawCircle(p.LanternGlow.copy(alpha = 0.35f), 14f, Offset(base.x - 18f, base.y - 10f))
    drawRoundRect(
        p.LanternAmber,
        Offset(base.x - 23f, base.y - 15f),
        Size(10f, 12f),
        CornerRadius(4f, 4f),
    )
}

internal fun DrawScope.drawSleepingVipiCharacter(base: Offset, blanketPath: Path) {
    val p = EtiquetteArtworkPalette
    drawRoundRect(
        p.WarmCream.copy(alpha = 0.85f),
        Offset(base.x - 42f, base.y - 26f),
        Size(38f, 24f),
        CornerRadius(12f, 12f),
    )
    drawCircle(p.WarmCream, radius = 16f, center = Offset(base.x - 18f, base.y - 22f))
    drawArc(p.CharacterHair, 170f, 175f, false, Offset(base.x - 34f, base.y - 39f), Size(32f, 24f))
    blanketPath.reset()
    blanketPath.moveTo(base.x - 10f, base.y - 16f)
    blanketPath.quadraticTo(base.x + 28f, base.y - 42f, base.x + 68f, base.y - 10f)
    blanketPath.lineTo(base.x + 68f, base.y + 12f)
    blanketPath.lineTo(base.x - 28f, base.y + 12f)
    blanketPath.close()
    drawPath(blanketPath, p.BlanketTeal)
    drawCircle(p.LanternGlow.copy(alpha = 0.7f), 2.5f, Offset(base.x + 14f, base.y - 14f))
    drawCircle(p.LanternGlow.copy(alpha = 0.6f), 2f, Offset(base.x + 36f, base.y - 6f))
    drawCircle(p.LanternGlow.copy(alpha = 0.55f), 2.5f, Offset(base.x + 50f, base.y - 14f))
}

internal fun DrawScope.drawDoorwayVipiCharacter(base: Offset) {
    val p = EtiquetteArtworkPalette
    drawCircle(p.CharacterTerracotta, radius = 18f, center = Offset(base.x, base.y - 4f))
    drawCircle(p.WarmCream, radius = 14f, center = Offset(base.x + 2f, base.y - 28f))
    drawArc(p.CharacterHair, 180f, 170f, false, Offset(base.x - 13f, base.y - 43f), Size(30f, 22f))
    drawCircle(p.CharacterHair, 2.2f, Offset(base.x + 9f, base.y - 29f))
    drawArc(
        p.CharacterHair,
        10f,
        140f,
        false,
        Offset(base.x + 3f, base.y - 24f),
        Size(10f, 7f),
        style = Stroke(2f),
    )
}
