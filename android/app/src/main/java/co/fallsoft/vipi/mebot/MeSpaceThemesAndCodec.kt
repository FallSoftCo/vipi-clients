package co.fallsoft.vipi.mebot

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.etiquette.ContactEtiquetteOverride
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.ui.ConversationWallpaper
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.VipiThemeId
import org.json.JSONArray
import org.json.JSONObject

/** Paired `+0.5` Living Horizon watercolor sky gradient stops for each free App Theme. */
data class HorizonWatercolorPalette(
    val skyTopArgb: Long,
    val skyMidArgb: Long,
    val skyHorizonArgb: Long,
    val sunOrbArgb: Long,
) {
    val skyTop: Color
        get() = Color(skyTopArgb)

    val skyMid: Color
        get() = Color(skyMidArgb)

    val skyHorizon: Color
        get() = Color(skyHorizonArgb)

    val sunOrb: Color
        get() = Color(sunOrbArgb)
}

/** Resolved semantic colors for Floor `-1` surfaces, with optional Sanctuary Mode desaturation. */
data class MeThemeResolvedColors(
    val canvas: Color,
    val surface: Color,
    val accentSwatch: Color,
    val actionFill: Color,
    val onAction: Color,
    val ink: Color,
    val secondaryInk: Color,
    val botCardFill: Color,
    val noteBubbleFill: Color,
    val separator: Color,
    val horizonSky: HorizonWatercolorPalette,
    val isDark: Boolean,
) {
    /** Projects this Floor `-1` theme into a semantic [VipiPalette] for shared immersion views. */
    internal fun toVipiPalette(): VipiPalette =
        VipiPalette(
            canvas = canvas,
            surface = surface,
            incoming = botCardFill,
            outgoing = noteBubbleFill,
            ink = ink,
            secondary = secondaryInk,
            action = actionFill,
            onAction = onAction,
            read = accentSwatch,
            failed = if (isDark) Color(0xFFFFB9A9) else Color(0xFFB3261E),
            focus = accentSwatch,
            outline = separator,
            separator = separator,
            practiceFill = accentSwatch.copy(alpha = 0.14f),
            practiceInk = ink,
            spokenFill = actionFill,
            spokenInk = onAction,
            subdued = botCardFill,
            avatars =
                listOf(botCardFill, noteBubbleFill, separator, accentSwatch.copy(alpha = 0.2f)),
            avatarInk = ink,
        )
}

/**
 * Free-for-everyone App Themes living inside Floor `-1` `"Me"`, paired 1:1 with `+0.5` Living
 * Horizon watercolor sky palettes.
 */
enum class MeSpaceAppTheme(
    val wireId: String,
    @StringRes val titleRes: Int,
    val isDark: Boolean,
    val canvasArgb: Long,
    val surfaceArgb: Long,
    val accentSwatchArgb: Long,
    val actionFillArgb: Long,
    val onActionArgb: Long,
    val inkArgb: Long,
    val secondaryInkArgb: Long,
    val botCardArgb: Long,
    val noteBubbleArgb: Long,
    val separatorArgb: Long,
    val horizonSky: HorizonWatercolorPalette,
) {
    GUAVA_CREAM(
        wireId = "guava_cream",
        titleRes = R.string.me_theme_guava_cream,
        isDark = false,
        canvasArgb = 0xFFFAF7F2,
        surfaceArgb = 0xFFFFFDF9,
        accentSwatchArgb = 0xFFD95B5B,
        actionFillArgb = 0xFFC24141,
        onActionArgb = 0xFFFAF7F2,
        inkArgb = 0xFF1C1917,
        secondaryInkArgb = 0xFF57534E,
        botCardArgb = 0xFFF1EBE3,
        noteBubbleArgb = 0xFFF9E2DC,
        separatorArgb = 0xFFE2D9CE,
        horizonSky =
            HorizonWatercolorPalette(
                skyTopArgb = 0xFFF5C6B8,
                skyMidArgb = 0xFFF9DFD1,
                skyHorizonArgb = 0xFFFAF7F2,
                sunOrbArgb = 0xFFD95B5B,
            ),
    ),
    STUDIO_LINEN(
        wireId = "studio_linen",
        titleRes = R.string.me_theme_studio_linen,
        isDark = false,
        canvasArgb = 0xFFF8F3EA,
        surfaceArgb = 0xFFFFFCF6,
        accentSwatchArgb = 0xFF445747,
        actionFillArgb = 0xFF445747,
        onActionArgb = 0xFFFBF8F2,
        inkArgb = 0xFF2B2520,
        secondaryInkArgb = 0xFF5B5249,
        botCardArgb = 0xFFECE4D6,
        noteBubbleArgb = 0xFFDCE4D9,
        separatorArgb = 0xFFDCD2C2,
        horizonSky =
            HorizonWatercolorPalette(
                skyTopArgb = 0xFFE7DEC9,
                skyMidArgb = 0xFFF2ECE0,
                skyHorizonArgb = 0xFFF8F3EA,
                sunOrbArgb = 0xFFC4A874,
            ),
    ),
    WARM_ESPRESSO(
        wireId = "warm_espresso",
        titleRes = R.string.me_theme_warm_espresso,
        isDark = true,
        canvasArgb = 0xFF1E1916,
        surfaceArgb = 0xFF2A231F,
        accentSwatchArgb = 0xFFE8847C,
        actionFillArgb = 0xFFE8847C,
        onActionArgb = 0xFF1E1916,
        inkArgb = 0xFFF7F1EA,
        secondaryInkArgb = 0xFFC8BBB0,
        botCardArgb = 0xFF332A25,
        noteBubbleArgb = 0xFF4A2E2B,
        separatorArgb = 0xFF473C35,
        horizonSky =
            HorizonWatercolorPalette(
                skyTopArgb = 0xFF231E29,
                skyMidArgb = 0xFF3B2B2D,
                skyHorizonArgb = 0xFF1E1916,
                sunOrbArgb = 0xFFF2B880,
            ),
    ),
    BOTANICAL_MATCHA(
        wireId = "botanical_matcha",
        titleRes = R.string.me_theme_botanical_matcha,
        isDark = false,
        canvasArgb = 0xFFF3F6EE,
        surfaceArgb = 0xFFFAFDF7,
        accentSwatchArgb = 0xFF2E572D,
        actionFillArgb = 0xFF2E572D,
        onActionArgb = 0xFFF5FAF2,
        inkArgb = 0xFF1F2B1D,
        secondaryInkArgb = 0xFF465842,
        botCardArgb = 0xFFE1E8D8,
        noteBubbleArgb = 0xFFC6D8BC,
        separatorArgb = 0xFFCFDBC5,
        horizonSky =
            HorizonWatercolorPalette(
                skyTopArgb = 0xFFD4E4C8,
                skyMidArgb = 0xFFE6EEDC,
                skyHorizonArgb = 0xFFF3F6EE,
                sunOrbArgb = 0xFF83A87A,
            ),
    ),
    CEDAR_DUSK(
        wireId = "cedar_dusk",
        titleRes = R.string.me_theme_cedar_dusk,
        isDark = true,
        canvasArgb = 0xFF231F24,
        surfaceArgb = 0xFF2F2931,
        accentSwatchArgb = 0xFFE59882,
        actionFillArgb = 0xFFE59882,
        onActionArgb = 0xFF231F24,
        inkArgb = 0xFFF6EFEA,
        secondaryInkArgb = 0xFFC9BDC6,
        botCardArgb = 0xFF39313B,
        noteBubbleArgb = 0xFF4D3538,
        separatorArgb = 0xFF4C424F,
        horizonSky =
            HorizonWatercolorPalette(
                skyTopArgb = 0xFF2D2638,
                skyMidArgb = 0xFF4A333B,
                skyHorizonArgb = 0xFF231F24,
                sunOrbArgb = 0xFFE59882,
            ),
    ),
    MIST_PAPER(
        wireId = "mist_paper",
        titleRes = R.string.me_theme_mist_paper,
        isDark = false,
        canvasArgb = 0xFFF3F5F4,
        surfaceArgb = 0xFFFCFDFC,
        accentSwatchArgb = 0xFFB85252,
        actionFillArgb = 0xFFB85252,
        onActionArgb = 0xFFFCFDFC,
        inkArgb = 0xFF1B201E,
        secondaryInkArgb = 0xFF4D5753,
        botCardArgb = 0xFFE5EAE8,
        noteBubbleArgb = 0xFFEFE1DF,
        separatorArgb = 0xFFD3DBD8,
        horizonSky =
            HorizonWatercolorPalette(
                skyTopArgb = 0xFFD8E3DF,
                skyMidArgb = 0xFFEDE3DC,
                skyHorizonArgb = 0xFFF3F5F4,
                sunOrbArgb = 0xFFD95B5B,
            ),
    );

    /** Paired full-spectrum conversation theme ID (light + dark + waveform tokens). */
    internal val themeId: VipiThemeId
        get() = VipiThemeId.fromWire(wireId)

    /** Paired default illustrated wallpaper applied automatically when this theme is chosen. */
    internal val defaultWallpaper: ConversationWallpaper
        get() = themeId.defaultWallpaper

    fun resolveColors(sanctuaryDesaturated: Boolean = false): MeThemeResolvedColors {
        val baseCanvas = Color(canvasArgb)
        val baseSurface = Color(surfaceArgb)
        val baseSwatch = Color(accentSwatchArgb)
        val baseAction = Color(actionFillArgb)
        val baseNote = Color(noteBubbleArgb)
        if (!sanctuaryDesaturated) {
            return MeThemeResolvedColors(
                canvas = baseCanvas,
                surface = baseSurface,
                accentSwatch = baseSwatch,
                actionFill = baseAction,
                onAction = Color(onActionArgb),
                ink = Color(inkArgb),
                secondaryInk = Color(secondaryInkArgb),
                botCardFill = Color(botCardArgb),
                noteBubbleFill = baseNote,
                separator = Color(separatorArgb),
                horizonSky = horizonSky,
                isDark = isDark,
            )
        }
        val anchor = if (isDark) Color(0xFF24201D) else Color(0xFFF4EFE8)
        val calmAccentAnchor = if (isDark) Color(0xFFB59E8D) else Color(0xFF8C6E5D)
        return MeThemeResolvedColors(
            canvas = lerp(baseCanvas, anchor, 0.45f),
            surface = lerp(baseSurface, anchor, 0.30f),
            accentSwatch = lerp(baseSwatch, calmAccentAnchor, 0.40f),
            actionFill = lerp(baseAction, calmAccentAnchor, 0.35f),
            onAction = Color(onActionArgb),
            ink = Color(inkArgb),
            secondaryInk = Color(secondaryInkArgb),
            botCardFill = lerp(Color(botCardArgb), anchor, 0.35f),
            noteBubbleFill = lerp(baseNote, anchor, 0.40f),
            separator = Color(separatorArgb),
            horizonSky =
                HorizonWatercolorPalette(
                    skyTopArgb = 0xFFDCCFC2,
                    skyMidArgb = 0xFFEAE1D7,
                    skyHorizonArgb = if (isDark) 0xFF24201D else 0xFFF4EFE8,
                    sunOrbArgb = 0xFFC59B7B,
                ),
            isDark = isDark,
        )
    }

    /**
     * Resolves this theme for the active app appearance (mirroring iOS
     * `MeSpaceAppTheme.resolvedForAppearance`). Light themes switch to the active dark palette (or
     * [CEDAR_DUSK]) when [darkMode] is `true` so surfaces like the Floor `0` Omnibar never flash
     * bright cream in Dark Mode.
     */
    internal fun resolvedForAppearance(
        darkMode: Boolean,
        palette: VipiPalette? = null,
        sanctuaryDesaturated: Boolean = false,
    ): MeThemeResolvedColors {
        val base = resolveColors(sanctuaryDesaturated = sanctuaryDesaturated)
        if (!darkMode || isDark) return base
        if (palette == null)
            return CEDAR_DUSK.resolveColors(sanctuaryDesaturated = sanctuaryDesaturated)
        return MeThemeResolvedColors(
            canvas = palette.canvas,
            surface = palette.surface,
            accentSwatch = palette.focus,
            actionFill = palette.action,
            onAction = palette.onAction,
            ink = palette.ink,
            secondaryInk = palette.secondary,
            botCardFill = palette.subdued,
            noteBubbleFill = palette.outgoing,
            separator = palette.separator,
            horizonSky = CEDAR_DUSK.horizonSky,
            isDark = true,
        )
    }

    companion object {
        fun fromWire(raw: String?): MeSpaceAppTheme = fromThemeId(VipiThemeId.fromWire(raw))

        internal fun fromThemeId(id: VipiThemeId): MeSpaceAppTheme =
            entries.firstOrNull { it.wireId == id.wireId } ?: GUAVA_CREAM
    }
}

enum class MeComposerMode(val wire: String) {
    NOTE("note"),
    CHECKLIST("checklist"),
}

enum class MeTimelineEntryKind(val wire: String) {
    JOURNAL_NOTE("journal_note"),
    CHECKLIST("checklist"),
    COMMAND_RECEIPT("command_receipt"),
    PROMPT_CARD("prompt_card");

    companion object {
        fun fromWire(raw: String?): MeTimelineEntryKind =
            entries.firstOrNull { it.wire == raw } ?: JOURNAL_NOTE
    }
}

data class MeChecklistEntryItem(
    val text: String,
    val checked: Boolean = false,
)

data class MeTimelineEntry(
    val id: String,
    val timestampMs: Long,
    val kind: MeTimelineEntryKind,
    val text: String,
    val checklistItems: List<MeChecklistEntryItem> = emptyList(),
    val protectedLiterals: List<String> = emptyList(),
    val cueChips: List<MeBotCueChip> = emptyList(),
    val disambiguationOptions: List<MeBotIntent> = emptyList(),
    val pendingConfirmIntent: MeBotIntent? = null,
    val pendingConfirmSlots: MeBotSlots? = null,
    val intentWire: String? = null,
    val narrativeCaptured: Boolean = false,
)

enum class MeDirectoryDestination(val wire: String) {
    SETUP_WIZARD("setup_wizard"),
    APP_THEMES("app_themes"),
    MIRROR("mirror"),
    ALONE_TIME("alone_time"),
    ROUTINE_AND_ETIQUETTE("routine_and_etiquette"),
    CUSTOM_SOUNDS("custom_sounds"),
    HISTORY_BACKUP("history_backup"),
    LEARNED_PHRASES("learned_phrases"),
    DELETE_ACCOUNT("delete_account"),
}

internal object MeThemeCommandParser {
    private val commandVerbs = setOf("theme", "switch", "set", "use", "palette", "apply")

    private val themeKeywords: List<Pair<List<String>, MeSpaceAppTheme>> =
        listOf(
            listOf("guava", "mambo") to MeSpaceAppTheme.GUAVA_CREAM,
            listOf("linen", "studio") to MeSpaceAppTheme.STUDIO_LINEN,
            listOf("espresso", "terracotta", "sunset") to MeSpaceAppTheme.WARM_ESPRESSO,
            listOf("botanical", "matcha") to MeSpaceAppTheme.BOTANICAL_MATCHA,
            listOf("cedar", "starlight", "indigo") to MeSpaceAppTheme.CEDAR_DUSK,
            listOf("mist", "coastal", "tide") to MeSpaceAppTheme.MIST_PAPER,
        )

    private val themePhrases: List<Pair<String, MeSpaceAppTheme>> =
        listOf(
            "guava cream" to MeSpaceAppTheme.GUAVA_CREAM,
            "studio linen" to MeSpaceAppTheme.STUDIO_LINEN,
            "warm espresso" to MeSpaceAppTheme.WARM_ESPRESSO,
            "cedar dusk" to MeSpaceAppTheme.CEDAR_DUSK,
            "mist paper" to MeSpaceAppTheme.MIST_PAPER,
        )

    fun detectInlineThemeSwitch(
        rawText: String,
        knownLanguage: String,
        targetLanguage: String,
        contacts: List<MeBotContact>,
    ): MeSpaceAppTheme? {
        val utterance =
            MeBotNormalizer.normalize(
                rawText = rawText,
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
                learnedTypos = emptyMap(),
                contacts = contacts,
            )
        val narrative =
            MeBotClassifier.evaluateNarrativeGuard(
                utterance = utterance,
                contacts = contacts,
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
                isHoldingToReveal = false,
            )
        if (narrative.forceJournalCapture) return null
        val tokens = utterance.canonicalTokens
        if (tokens.isEmpty() || tokens.size > 6 || tokens.none { it in commandVerbs }) return null
        val joined = utterance.foldedText
        themePhrases
            .firstOrNull { (phrase, _) -> phrase in joined }
            ?.let {
                return it.second
            }
        return themeKeywords
            .firstOrNull { (words, _) ->
                words.any { word ->
                    word in tokens && (word != "guava" || "theme" in tokens)
                }
            }
            ?.second
    }
}

internal object MeSpaceJsonCodec {
    fun serializeRhythmJson(cfg: MeHorizonRhythmConfig): JSONObject =
        JSONObject()
            .put("primary_place_id", cfg.primaryPlaceId ?: JSONObject.NULL)
            .put("gps_auto_update", cfg.gpsAutoUpdateOptIn)
            .put("wake_min", cfg.wakeMinuteOfDay)
            .put("morning_vibe", cfg.morningVibe.wire)
            .put("commute_mode", cfg.commuteMode.wire)
            .put("daytime_anchor", cfg.daytimeAnchor.wire)
            .put("daytime_start_min", cfg.daytimeStartMinute)
            .put("daytime_end_min", cfg.daytimeEndMinute)
            .put("secondary_daytime_place_id", cfg.secondaryDaytimePlaceId ?: JSONObject.NULL)
            .put("evening_anchors", JSONArray(cfg.eveningAnchors.map { it.wire }))
            .put("slower_weekends", cfg.slowerWeekends)
            .put("sleep_start_min", cfg.sleepStartMinute)
            .put("gentle_chimes", cfg.gentleFriendChimes)
            .put("home_building_id", cfg.homeBuildingId)

    fun parseRhythmJson(obj: JSONObject?): MeHorizonRhythmConfig {
        if (obj == null) return MeHorizonRhythmConfig()
        val eveArr = obj.optJSONArray("evening_anchors")
        val eveList = ArrayList<MeEveningAnchor>()
        if (eveArr != null) {
            for (i in 0 until eveArr.length()) {
                MeEveningAnchor.fromWire(eveArr.optString(i, ""))?.let { eveList += it }
            }
        }
        return MeHorizonRhythmConfig(
            primaryPlaceId =
                obj.optString("primary_place_id", "").takeIf { it.isNotEmpty() && it != "null" },
            gpsAutoUpdateOptIn = obj.optBoolean("gps_auto_update", false),
            wakeMinuteOfDay = obj.optInt("wake_min", 450),
            morningVibe = MeMorningVibe.fromWire(obj.optString("morning_vibe", "")),
            commuteMode = MeCommuteMode.fromWire(obj.optString("commute_mode", "")),
            daytimeAnchor = MeDaytimeAnchor.fromWire(obj.optString("daytime_anchor", "")),
            daytimeStartMinute = obj.optInt("daytime_start_min", 570),
            daytimeEndMinute = obj.optInt("daytime_end_min", 1050),
            secondaryDaytimePlaceId =
                obj.optString("secondary_daytime_place_id", "").takeIf {
                    it.isNotEmpty() && it != "null"
                },
            eveningAnchors =
                eveList.ifEmpty {
                    listOf(MeEveningAnchor.COOKING_DINNER, MeEveningAnchor.READING_WIND_DOWN)
                },
            slowerWeekends = obj.optBoolean("slower_weekends", true),
            sleepStartMinute = obj.optInt("sleep_start_min", 1350),
            gentleFriendChimes = obj.optBoolean("gentle_chimes", true),
            homeBuildingId =
                obj.optString("home_building_id", "").takeIf { it != "null" }?.trim().orEmpty(),
        )
    }

    fun serializeOverrideJson(ov: MeDailyOverride?): Any =
        if (ov == null) {
            JSONObject.NULL
        } else {
            JSONObject()
                .put("place_id", ov.placeIdOverride ?: JSONObject.NULL)
                .put("daytime_anchor", ov.daytimeAnchorOverride?.wire ?: JSONObject.NULL)
                .put("evening_anchor", ov.eveningAnchorOverride?.wire ?: JSONObject.NULL)
                .put("summary", ov.summaryLabel)
                .put("expires_at_ms", ov.expiresAtMs)
        }

    fun parseOverrideJson(obj: JSONObject?): MeDailyOverride? {
        if (obj == null) return null
        val place = obj.optString("place_id", "").takeIf { it.isNotEmpty() && it != "null" }
        val dayRaw = obj.optString("daytime_anchor", "").takeIf { it.isNotEmpty() && it != "null" }
        val eveRaw = obj.optString("evening_anchor", "").takeIf { it.isNotEmpty() && it != "null" }
        val day = dayRaw?.let { raw -> MeDaytimeAnchor.entries.firstOrNull { it.wire == raw } }
        val eve = eveRaw?.let { raw -> MeEveningAnchor.fromWire(raw) }
        if (place == null && day == null && eve == null) return null
        return MeDailyOverride(
            placeIdOverride = place,
            daytimeAnchorOverride = day,
            eveningAnchorOverride = eve,
            summaryLabel = obj.optString("summary", ""),
            expiresAtMs = obj.optLong("expires_at_ms", 0L),
        )
    }

    fun serializeTimelineJson(timeline: List<MeTimelineEntry>): JSONArray {
        val tlArr = JSONArray()
        for (entry in timeline) {
            val clArr = JSONArray()
            for (ci in entry.checklistItems) {
                clArr.put(JSONObject().put("text", ci.text).put("checked", ci.checked))
            }
            tlArr.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("ts", entry.timestampMs)
                    .put("kind", entry.kind.wire)
                    .put("text", entry.text)
                    .put("intent_wire", entry.intentWire ?: JSONObject.NULL)
                    .put("narrative", entry.narrativeCaptured)
                    .put("checklist", clArr)
            )
        }
        return tlArr
    }

    fun parseTimelineJson(arr: JSONArray?): List<MeTimelineEntry> {
        if (arr == null) return emptyList()
        val restored = ArrayList<MeTimelineEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val clJson = obj.optJSONArray("checklist")
            val clItems = ArrayList<MeChecklistEntryItem>()
            if (clJson != null) {
                for (j in 0 until clJson.length()) {
                    val cObj = clJson.optJSONObject(j) ?: continue
                    clItems +=
                        MeChecklistEntryItem(
                            text = cObj.optString("text", ""),
                            checked = cObj.optBoolean("checked", false),
                        )
                }
            }
            val rawText = obj.optString("text", "")
            restored +=
                MeTimelineEntry(
                    id = obj.optString("id", "me-restored-$i"),
                    timestampMs = obj.optLong("ts", 0L),
                    kind = MeTimelineEntryKind.fromWire(obj.optString("kind", "")),
                    text = rawText,
                    checklistItems = clItems,
                    protectedLiterals = MeBotImmersionRenderer.extractProtectedLiterals(rawText),
                    intentWire =
                        obj.optString("intent_wire", "").takeIf {
                            it.isNotEmpty() && it != "null"
                        },
                    narrativeCaptured = obj.optBoolean("narrative", false),
                )
        }
        return restored
    }

    fun serializeVaultJson(v: MeBotVaultState): JSONObject {
        val windowsArr = JSONArray()
        for (spec in v.routineWindows.values) {
            windowsArr.put(
                JSONObject()
                    .put("kind", spec.kind.wireName)
                    .put("start_min", spec.startMin)
                    .put("end_min", spec.endMin)
                    .put("days_mask", spec.daysMask)
            )
        }
        val etiquetteObj = JSONObject()
        for ((peerId, ov) in v.contactEtiquette) etiquetteObj.put(peerId, ov.wireName)
        val mutedObj = JSONObject()
        for ((peerId, untilMs) in v.mutedContactsUntilMs) mutedObj.put(peerId, untilMs)
        val checklistsArr = JSONArray()
        for (list in v.checklists) checklistsArr.put(JSONArray(list))
        val remindersArr = JSONArray()
        for ((text, bucket) in v.reminders) {
            remindersArr.put(JSONObject().put("text", text).put("bucket", bucket))
        }
        return JSONObject()
            .put("routine_paused_until_ms", v.routinePausedUntilMs ?: -1L)
            .put("routine_sharing", v.routineSharingEnabled)
            .put("message_previews", v.messagePreviewsEnabled)
            .put("practice_language", v.practiceLanguage)
            .put("custom_sound_mode", v.customSoundMode)
            .put("journal_entries", JSONArray(v.journalEntries))
            .put("routine_windows", windowsArr)
            .put("contact_etiquette", etiquetteObj)
            .put("muted_contacts", mutedObj)
            .put("checklists", checklistsArr)
            .put("reminders", remindersArr)
    }

    fun parseVaultJson(vaultObj: JSONObject?): MeBotVaultState {
        if (vaultObj == null) return MeBotVaultState()
        val windows = LinkedHashMap<RoutineWindowKind, RoutineWindowSpec>()
        val wArr = vaultObj.optJSONArray("routine_windows")
        if (wArr != null) {
            for (i in 0 until wArr.length()) {
                val wObj = wArr.optJSONObject(i) ?: continue
                val kind = RoutineWindowKind.fromWire(wObj.optString("kind", "")) ?: continue
                windows[kind] =
                    RoutineWindowSpec(
                        kind = kind,
                        startMin = wObj.optInt("start_min", 0),
                        endMin = wObj.optInt("end_min", 0),
                        daysMask = wObj.optInt("days_mask", RoutineWindowSpec.ALL_DAYS_MASK),
                    )
            }
        }
        val etiquette = LinkedHashMap<String, ContactEtiquetteOverride>()
        val eObj = vaultObj.optJSONObject("contact_etiquette")
        if (eObj != null) {
            for (k in eObj.keys()) etiquette[k] =
                ContactEtiquetteOverride.fromWire(eObj.optString(k, ""))
        }
        val muted = LinkedHashMap<String, Long>()
        val mObj = vaultObj.optJSONObject("muted_contacts")
        if (mObj != null) {
            for (k in mObj.keys()) muted[k] = mObj.optLong(k, 0L)
        }
        val journals = ArrayList<String>()
        val jArr = vaultObj.optJSONArray("journal_entries")
        if (jArr != null) {
            for (i in 0 until jArr.length()) journals += jArr.optString(i, "")
        }
        val checklists = ArrayList<List<String>>()
        val cArr = vaultObj.optJSONArray("checklists")
        if (cArr != null) {
            for (i in 0 until cArr.length()) {
                val inner = cArr.optJSONArray(i) ?: continue
                val items = ArrayList<String>(inner.length())
                for (j in 0 until inner.length()) items += inner.optString(j, "")
                checklists += items
            }
        }
        val reminders = ArrayList<Pair<String, String>>()
        val rArr = vaultObj.optJSONArray("reminders")
        if (rArr != null) {
            for (i in 0 until rArr.length()) {
                val rObj = rArr.optJSONObject(i) ?: continue
                reminders += rObj.optString("text", "") to rObj.optString("bucket", "tonight")
            }
        }
        return MeBotVaultState(
            routineWindows = windows,
            routinePausedUntilMs =
                vaultObj.optLong("routine_paused_until_ms", -1L).takeIf { it >= 0L },
            routineSharingEnabled = vaultObj.optBoolean("routine_sharing", true),
            messagePreviewsEnabled = vaultObj.optBoolean("message_previews", true),
            practiceLanguage = vaultObj.optString("practice_language", "es"),
            customSoundMode = vaultObj.optString("custom_sound_mode", "default"),
            contactEtiquette = etiquette,
            mutedContactsUntilMs = muted,
            journalEntries = journals,
            checklists = checklists,
            reminders = reminders,
        )
    }
}
