package co.fallsoft.vipi.mebot

import java.io.ByteArrayOutputStream
import java.text.Normalizer
import java.util.Locale
import java.util.zip.GZIPInputStream

enum class MeWizardStep(val stepIndex: Int, val wire: String) {
    JUST_YOURS(0, "just_yours"),
    YOUR_LOOK(1, "your_look"),
    PLACE_HORIZON(2, "place_horizon"),
    YOUR_RHYTHM(3, "your_rhythm"),
    YOUR_FEEL(4, "your_feel");

    fun next(): MeWizardStep = entries.getOrElse(stepIndex + 1) { YOUR_FEEL }

    fun previous(): MeWizardStep = entries.getOrElse(stepIndex - 1) { JUST_YOURS }

    companion object {
        fun fromWire(raw: String?): MeWizardStep =
            entries.firstOrNull { it.wire == raw } ?: JUST_YOURS
    }
}

enum class MeMorningVibe(val wire: String) {
    HOME("home"),
    COFFEE_RUN("coffee_run"),
    MORNING_WALK("morning_walk");

    companion object {
        fun fromWire(raw: String?): MeMorningVibe =
            entries.firstOrNull { it.wire == raw } ?: COFFEE_RUN
    }
}

enum class MeCommuteMode(val wire: String) {
    NONE("none"),
    WALK("walk"),
    BIKE("bike"),
    TRAIN_SUBWAY("train_subway"),
    DRIVE("drive");

    companion object {
        fun fromWire(raw: String?): MeCommuteMode = entries.firstOrNull { it.wire == raw } ?: WALK
    }
}

enum class MeDaytimeAnchor(val wire: String) {
    WORK_FROM_HOME("work_from_home"),
    OFFICE("office"),
    SCHOOL_CAMPUS("school_campus"),
    STUDIO_WORKSHOP("studio_workshop"),
    CAFE("cafe"),
    CLINIC_SHIFT("clinic_shift"),
    OUTDOORS("outdoors");

    companion object {
        fun fromWire(raw: String?): MeDaytimeAnchor =
            entries.firstOrNull { it.wire == raw } ?: STUDIO_WORKSHOP
    }
}

enum class MeEveningAnchor(val wire: String) {
    GYM_RUN("gym_run"),
    COOKING_DINNER("cooking_dinner"),
    PARK_WALK("park_walk"),
    READING_WIND_DOWN("reading_wind_down"),
    LATE_STUDIO("late_studio");

    companion object {
        fun fromWire(raw: String?): MeEveningAnchor? = entries.firstOrNull { it.wire == raw }
    }
}

enum class MeRoutineSlotKind(val wire: String) {
    MORNING_START("morning_start"),
    COMMUTE_OUT("commute_out"),
    DAYTIME_ANCHOR("daytime_anchor"),
    EVENING_ANCHOR("evening_anchor"),
    SLEEP_QUIET("sleep_quiet"),
}

enum class MeDayScrubStop(val minuteOfDay: Int, val clockLabel: String) {
    MORNING_0800(480, "08:00"),
    MIDDAY_1300(780, "13:00"),
    EVENING_1830(1110, "18:30"),
    NIGHT_2300(1380, "23:00"),
}

data class MeHorizonRhythmConfig(
    val primaryPlaceId: String? = null,
    val gpsAutoUpdateOptIn: Boolean = false,
    val wakeMinuteOfDay: Int = 450,
    val morningVibe: MeMorningVibe = MeMorningVibe.COFFEE_RUN,
    val commuteMode: MeCommuteMode = MeCommuteMode.WALK,
    val daytimeAnchor: MeDaytimeAnchor = MeDaytimeAnchor.STUDIO_WORKSHOP,
    val daytimeStartMinute: Int = 570,
    val daytimeEndMinute: Int = 1050,
    val secondaryDaytimePlaceId: String? = null,
    val eveningAnchors: List<MeEveningAnchor> =
        listOf(MeEveningAnchor.COOKING_DINNER, MeEveningAnchor.READING_WIND_DOWN),
    val slowerWeekends: Boolean = true,
    val sleepStartMinute: Int = 1350,
    val gentleFriendChimes: Boolean = true,
    val homeBuildingId: String = "",
) {
    fun toggleEveningAnchor(anchor: MeEveningAnchor): MeHorizonRhythmConfig {
        val next =
            if (anchor in eveningAnchors) {
                if (eveningAnchors.size > 1) eveningAnchors - anchor else eveningAnchors
            } else {
                (eveningAnchors + anchor).distinct()
            }
        return copy(eveningAnchors = next)
    }
}

data class MeDailyOverride(
    val placeIdOverride: String? = null,
    val daytimeAnchorOverride: MeDaytimeAnchor? = null,
    val eveningAnchorOverride: MeEveningAnchor? = null,
    val summaryLabel: String = "",
    val expiresAtMs: Long = 0L,
) {
    fun isActiveAt(nowMs: Long): Boolean = nowMs < expiresAtMs
}

/**
 * Zero-LLM, zero-subsystem-back-edge natural language Horizon place & rhythm override parser for
 * `"Me"` turns (e.g. `"I'm in Williamsburg"`, `"working from a cafe today"`).
 */
object MeZeroLlmOverrideParser {
    const val DEFAULT_PREVIEW_PLACE_ID = "us/nyc/brooklyn/williamsburg"
    const val DAILY_OVERRIDE_TTL_MS = 16L * 3_600_000L

    data class PlaceEntry(
        val id: String,
        val name: String,
        val foldedName: String,
        val tier: Int,
    )

    private val narrativePastMarkers =
        setOf(
            "yesterday",
            "last",
            "remember",
            "dreamed",
            "couldnt",
            "missed",
            "ago",
            "when",
            "used",
        )

    private val prefixCues = listOf("im in ", "i am in ", "staying in ", "visiting ")

    private val substringCues =
        listOf(
            "working from ",
            "wfh today",
            "at a cafe",
            "at the cafe",
            "at the studio",
            "at the office",
            "park walk tonight",
            "at the gym",
            "late studio tonight",
        )

    private val placeEntries: List<PlaceEntry> by lazy { loadOfflineGeoEntries() }

    fun placeNameForId(placeId: String?): String? = placeId?.let { target ->
        placeEntries.firstOrNull { it.id == target }?.name
    }

    fun parse(
        rawText: String,
        nowMs: Long,
        customPlaces: List<PlaceEntry>? = null,
    ): MeDailyOverride? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty() || trimmed.length > 96 || isProtectedNote(trimmed)) return null
        val folded = foldToken(trimmed)
        val words = folded.split(' ').filter { it.isNotEmpty() }
        if (words.size !in 2..10 || words.any { it in narrativePastMarkers }) return null
        if (!hasExplicitOverrideCue(folded)) return null

        val dayAnchor = matchDayAnchorPhrase(folded)
        val eveAnchor = matchEveningAnchorPhrase(folded)
        val place = matchPlaceInUtterance(folded, customPlaces ?: placeEntries)
        if (place == null && dayAnchor == null && eveAnchor == null) return null

        val parts = buildList {
            if (place != null) add(place.name)
            if (dayAnchor != null) add(dayAnchorShortLabel(dayAnchor))
            if (eveAnchor != null) add(eveningAnchorShortLabel(eveAnchor))
        }
        return MeDailyOverride(
            placeIdOverride = place?.id,
            daytimeAnchorOverride = dayAnchor,
            eveningAnchorOverride = eveAnchor,
            summaryLabel = parts.joinToString(" · "),
            expiresAtMs = nowMs + DAILY_OVERRIDE_TTL_MS,
        )
    }

    private fun isProtectedNote(trimmed: String): Boolean =
        trimmed.startsWith("note:", ignoreCase = true) || '#' in trimmed || '@' in trimmed

    private fun hasExplicitOverrideCue(folded: String): Boolean {
        if (prefixCues.any { folded.startsWith(it) }) return true
        if (folded.startsWith("in ") && (" today" in folded || " tonight" in folded)) return true
        return substringCues.any { it in folded }
    }

    private fun matchDayAnchorPhrase(folded: String): MeDaytimeAnchor? =
        when {
            "cafe" in folded || "coffee shop" in folded -> MeDaytimeAnchor.CAFE
            "work from home" in folded || "working from home" in folded || "wfh" in folded ->
                MeDaytimeAnchor.WORK_FROM_HOME
            "late studio" !in folded && ("studio" in folded || "workshop" in folded) ->
                MeDaytimeAnchor.STUDIO_WORKSHOP
            "office" in folded -> MeDaytimeAnchor.OFFICE
            "campus" in folded || "library" in folded -> MeDaytimeAnchor.SCHOOL_CAMPUS
            "clinic" in folded || "hospital" in folded -> MeDaytimeAnchor.CLINIC_SHIFT
            "outdoors" in folded -> MeDaytimeAnchor.OUTDOORS
            else -> null
        }

    private fun matchEveningAnchorPhrase(folded: String): MeEveningAnchor? =
        when {
            "late studio" in folded -> MeEveningAnchor.LATE_STUDIO
            "park walk" in folded -> MeEveningAnchor.PARK_WALK
            "at the gym" in folded || "gym tonight" in folded -> MeEveningAnchor.GYM_RUN
            else -> null
        }

    private fun matchPlaceInUtterance(
        foldedUtterance: String,
        entries: List<PlaceEntry>,
    ): PlaceEntry? {
        val padded = " $foldedUtterance "
        return entries.firstOrNull { " ${it.foldedName} " in padded }
    }

    private fun dayAnchorShortLabel(anchor: MeDaytimeAnchor): String =
        when (anchor) {
            MeDaytimeAnchor.WORK_FROM_HOME -> "Work from Home"
            MeDaytimeAnchor.OFFICE -> "Office"
            MeDaytimeAnchor.SCHOOL_CAMPUS -> "Campus"
            MeDaytimeAnchor.STUDIO_WORKSHOP -> "Studio"
            MeDaytimeAnchor.CAFE -> "Cafe"
            MeDaytimeAnchor.CLINIC_SHIFT -> "Clinic"
            MeDaytimeAnchor.OUTDOORS -> "Outdoors"
        }

    private fun eveningAnchorShortLabel(anchor: MeEveningAnchor): String =
        when (anchor) {
            MeEveningAnchor.GYM_RUN -> "Gym"
            MeEveningAnchor.COOKING_DINNER -> "Dinner"
            MeEveningAnchor.PARK_WALK -> "Park Walk"
            MeEveningAnchor.READING_WIND_DOWN -> "Reading"
            MeEveningAnchor.LATE_STUDIO -> "Late Studio"
        }

    fun foldToken(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace("’", "")
            .replace("'", "")
            .replace(Regex("[^a-z0-9\\s]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun loadOfflineGeoEntries(): List<PlaceEntry> {
        val stream =
            MeZeroLlmOverrideParser::class
                .java
                .classLoader
                ?.getResourceAsStream("horizon/world-geo-biomes-v1.json.gz")
                ?: return fallbackEntries()
        val json =
            try {
                GZIPInputStream(stream).use { gz ->
                    val out = ByteArrayOutputStream()
                    gz.copyTo(out)
                    out.toString(Charsets.UTF_8.name())
                }
            } catch (_: Exception) {
                return fallbackEntries()
            }
        val regex =
            Regex(
                "\"id\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"name\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"tier\"\\s*:\\s*(\\d+)"
            )
        val parsed =
            regex
                .findAll(json)
                .mapNotNull { m ->
                    val id = m.groupValues[1]
                    val name = m.groupValues[2]
                    val tier = m.groupValues[3].toIntOrNull() ?: 0
                    val folded = foldToken(name)
                    if (tier >= 1 && folded.length >= 4) PlaceEntry(id, name, folded, tier)
                    else null
                }
                .sortedWith(
                    compareByDescending<PlaceEntry> { it.foldedName.length }
                        .thenByDescending { it.tier }
                )
                .toList()
        return parsed.ifEmpty { fallbackEntries() }
    }

    private fun fallbackEntries(): List<PlaceEntry> =
        listOf(
            PlaceEntry("us/nyc/brooklyn/williamsburg", "Williamsburg", "williamsburg", 3),
            PlaceEntry("us/nyc/brooklyn/park_slope", "Park Slope", "park slope", 3),
            PlaceEntry("us/nyc/manhattan/midtown", "Midtown", "midtown", 3),
            PlaceEntry("jp/kyoto/higashiyama/gion", "Gion", "gion", 3),
            PlaceEntry("jp/kyoto", "Kyoto", "kyoto", 1),
            PlaceEntry("ma/marrakech/medina/jemaa", "Marrakech", "marrakech", 1),
        )
}
