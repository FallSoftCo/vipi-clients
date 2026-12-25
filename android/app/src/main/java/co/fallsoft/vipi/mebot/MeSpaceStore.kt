package co.fallsoft.vipi.mebot

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.etiquette.ContactEtiquetteOverride
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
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
)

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

    companion object {
        fun fromWire(raw: String?): MeSpaceAppTheme =
            entries.firstOrNull { it.wireId == raw } ?: GUAVA_CREAM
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
        if (tokens.isEmpty() || tokens.size > 6) return null
        if (tokens.none { it in commandVerbs }) return null
        val joined = utterance.foldedText
        return when {
            "guava cream" in joined || ("guava" in tokens && "theme" in tokens) ->
                MeSpaceAppTheme.GUAVA_CREAM
            "warm espresso" in joined || "espresso" in tokens -> MeSpaceAppTheme.WARM_ESPRESSO
            "cedar dusk" in joined || "cedar" in tokens -> MeSpaceAppTheme.CEDAR_DUSK
            "mist paper" in joined || "mist" in tokens -> MeSpaceAppTheme.MIST_PAPER
            else -> null
        }
    }
}

/**
 * Local offline-only state & persistence store for Floor `-1` `"Me"`.
 *
 * Backed directly by [MeBotEngine] (`100%` offline, zero LLM, zero network) with 15-step Undo,
 * capture-first Journal & Checklist, free App Themes paired with Horizon watercolor palettes, and
 * atomic zero-residue wipe on `AccountDeletion`.
 */
class MeSpaceStore(
    private val noBackupFilesDir: File,
    private val prefs: SharedPreferences? = null,
    knownLanguage: String = "en",
    targetLanguage: String = "es",
    initialContacts: List<MeBotContact> = emptyList(),
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    var engine: MeBotEngine =
        MeBotEngine(
            knownLanguage = knownLanguage,
            targetLanguage = targetLanguage,
            initialContacts = initialContacts,
        )
        private set

    var activeTheme by mutableStateOf(MeSpaceAppTheme.GUAVA_CREAM)
        private set

    var composerMode by mutableStateOf(MeComposerMode.NOTE)
        private set

    var timeline by mutableStateOf<List<MeTimelineEntry>>(emptyList())
        private set

    var vaultState by mutableStateOf(engine.vault)
        private set

    var dialogueState by mutableStateOf(engine.dialogueState)
        private set

    var undoDepth by mutableIntStateOf(0)
        private set

    var isHoldingToReveal by mutableStateOf(false)
        private set

    var activeSheetId by mutableStateOf<String?>(null)
        private set

    var isDirectoryOpen by mutableStateOf(false)
        private set

    var isThemePickerOpen by mutableStateOf(false)
        private set

    var lastTurnResult by mutableStateOf<MeBotTurnResult?>(null)
        private set

    private var nextEntrySeq = 1
    private val timelineUndoSnapshots = ArrayDeque<List<MeTimelineEntry>>()

    init {
        registerInstance(this)
        loadFromDisk()
    }

    fun setComposerModeValue(mode: MeComposerMode) {
        composerMode = mode
    }

    fun setHoldingToRevealValue(holding: Boolean) {
        isHoldingToReveal = holding
    }

    fun openDirectory() {
        isDirectoryOpen = true
    }

    fun dismissDirectory() {
        isDirectoryOpen = false
    }

    fun openThemePicker() {
        isThemePickerOpen = true
    }

    fun dismissThemePicker() {
        isThemePickerOpen = false
    }

    fun dismissActiveSheet() {
        activeSheetId = null
    }

    fun resolveChrome(key: String, literalArg: String? = null): String =
        MeBotImmersionRenderer.resolveChromeString(
            key = key,
            knownLanguage = engine.knownLanguage,
            targetLanguage = engine.targetLanguage,
            isHoldingToReveal = isHoldingToReveal,
            literalArg = literalArg,
        )

    fun selectTheme(
        theme: MeSpaceAppTheme,
        nowMs: Long = clockMs(),
        appendReceipt: Boolean = true,
    ) {
        val changed = activeTheme != theme
        activeTheme = theme
        prefs?.edit()?.putString(PREF_ACTIVE_THEME, theme.wireId)?.apply()
        if (changed && appendReceipt) {
            appendEntry(
                MeTimelineEntry(
                    id = nextEntryId(nowMs),
                    timestampMs = nowMs,
                    kind = MeTimelineEntryKind.COMMAND_RECEIPT,
                    text = theme.wireId,
                    intentWire = "app_theme_switch",
                )
            )
        }
        persistToDisk()
    }

    fun processTurn(rawText: String, nowMs: Long = clockMs()): MeBotTurnResult? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null

        val inlineTheme =
            MeThemeCommandParser.detectInlineThemeSwitch(
                rawText = trimmed,
                knownLanguage = engine.knownLanguage,
                targetLanguage = engine.targetLanguage,
                contacts = engine.contacts,
            )
        if (inlineTheme != null) {
            selectTheme(inlineTheme, nowMs = nowMs, appendReceipt = true)
            val synth =
                MeBotTurnResult(
                    intent = MeBotIntent.HELP_OVERVIEW,
                    confidenceBp = 10_000,
                    marginBp = 10_000,
                    dialogueState = MeBotDialogueState.EXECUTED,
                    tier = MeBotPresentationTier.TIER_1_INLINE,
                    slots = MeBotSlots(),
                    undoDepth = engine.undoDepth(),
                )
            lastTurnResult = synth
            return synth
        }

        val preTimeline = timeline
        val preUndoDepth = engine.undoDepth()
        val result =
            engine.processInput(
                rawText = trimmed,
                nowMs = nowMs,
                isHoldingToReveal = isHoldingToReveal,
            )
        applyEngineTurnResult(
            rawText = trimmed,
            result = result,
            preTimeline = preTimeline,
            preUndoDepth = preUndoDepth,
            nowMs = nowMs,
        )
        return result
    }

    fun submitChecklist(rawItems: List<String>, nowMs: Long = clockMs()): MeBotTurnResult? {
        val cleaned = rawItems.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return null
        val preTimeline = timeline
        val preUndoDepth = engine.undoDepth()
        val result =
            engine.handleStructuredChip(
                intent = MeBotIntent.CREATE_CHECKLIST,
                slotPatch = MeBotSlots(checklistItems = cleaned),
                nowMs = nowMs,
            )
        recordUndoTimelineIfPushed(preTimeline, preUndoDepth, result.undoDepth)
        appendEntry(
            MeTimelineEntry(
                id = nextEntryId(nowMs),
                timestampMs = nowMs,
                kind = MeTimelineEntryKind.CHECKLIST,
                text = cleaned.joinToString(", "),
                checklistItems = cleaned.map { MeChecklistEntryItem(text = it, checked = false) },
                intentWire = MeBotIntent.CREATE_CHECKLIST.wire,
            )
        )
        syncFromEngine(result)
        persistToDisk()
        return result
    }

    fun toggleChecklistItem(entryId: String, itemIndex: Int) {
        timeline = timeline.map { entry ->
            if (entry.id != entryId || itemIndex !in entry.checklistItems.indices) {
                entry
            } else {
                val updatedItems =
                    entry.checklistItems.mapIndexed { idx, item ->
                        if (idx == itemIndex) item.copy(checked = !item.checked) else item
                    }
                entry.copy(checklistItems = updatedItems)
            }
        }
        persistToDisk()
    }

    fun confirmStructuredIntent(
        intent: MeBotIntent,
        slotPatch: MeBotSlots = MeBotSlots(),
        nowMs: Long = clockMs(),
    ): MeBotTurnResult {
        val preTimeline = timeline
        val preUndoDepth = engine.undoDepth()
        val result = engine.handleStructuredChip(intent, slotPatch, nowMs)
        applyEngineTurnResult(
            rawText = intent.wire,
            result = result,
            preTimeline = preTimeline,
            preUndoDepth = preUndoDepth,
            nowMs = nowMs,
        )
        return result
    }

    fun keepPromptAsJournalNote(
        promptEntryId: String,
        originalText: String,
        nowMs: Long = clockMs(),
    ) {
        val filtered = timeline.filterNot { it.id == promptEntryId }
        timeline = filtered
        val forcedNote = "note: ${originalText.trim()}"
        processTurn(forcedNote, nowMs = nowMs)
    }

    fun activateCueChip(
        entry: MeTimelineEntry,
        chip: MeBotCueChip,
        nowMs: Long = clockMs(),
        onOpenPeerChat: (String) -> Unit = {},
    ) {
        when (chip.kind) {
            MeBotCueChipKind.MAKE_CHECKLIST -> {
                val items =
                    entry.text.split(Regex("[,;\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }
                submitChecklist(items.ifEmpty { listOf(entry.text) }, nowMs = nowMs)
            }
            MeBotCueChipKind.REMIND_ME -> {
                confirmStructuredIntent(
                    intent = MeBotIntent.SET_REMINDER,
                    slotPatch =
                        MeBotSlots(
                            reminderText = entry.text,
                            reminderWhenBucket = "tonight",
                        ),
                    nowMs = nowMs,
                )
            }
            MeBotCueChipKind.OPEN_CHAT -> {
                if (chip.payload.isNotBlank()) onOpenPeerChat(chip.payload)
            }
            MeBotCueChipKind.LANGUAGE_LOOKUP -> {
                confirmStructuredIntent(
                    intent = MeBotIntent.LANGUAGE_LOOKUP,
                    slotPatch = MeBotSlots(lookupQuery = entry.text),
                    nowMs = nowMs,
                )
            }
        }
    }

    fun undoLast(nowMs: Long = clockMs()): MeBotTurnResult {
        val hadUndo = engine.undoDepth() > 0
        val result = engine.handleStructuredChip(MeBotIntent.UNDO_LAST, nowMs = nowMs)
        if (hadUndo) {
            val restored = timelineUndoSnapshots.removeLastOrNull()
            if (restored != null) {
                timeline = restored
            }
            appendEntry(
                MeTimelineEntry(
                    id = nextEntryId(nowMs),
                    timestampMs = nowMs,
                    kind = MeTimelineEntryKind.COMMAND_RECEIPT,
                    text = MeBotIntent.UNDO_LAST.wire,
                    intentWire = MeBotIntent.UNDO_LAST.wire,
                )
            )
        }
        syncFromEngine(result)
        persistToDisk()
        return result
    }

    private fun applyEngineTurnResult(
        rawText: String,
        result: MeBotTurnResult,
        preTimeline: List<MeTimelineEntry>,
        preUndoDepth: Int,
        nowMs: Long,
    ) {
        if (result.intent == MeBotIntent.UNDO_LAST) {
            if (preUndoDepth > 0) {
                val restored = timelineUndoSnapshots.removeLastOrNull()
                if (restored != null) timeline = restored
            }
            appendEntry(
                MeTimelineEntry(
                    id = nextEntryId(nowMs),
                    timestampMs = nowMs,
                    kind = MeTimelineEntryKind.COMMAND_RECEIPT,
                    text = MeBotIntent.UNDO_LAST.wire,
                    intentWire = MeBotIntent.UNDO_LAST.wire,
                )
            )
            syncFromEngine(result)
            persistToDisk()
            return
        }

        recordUndoTimelineIfPushed(preTimeline, preUndoDepth, result.undoDepth)

        when {
            result.intent == MeBotIntent.JOURNAL_CAPTURE -> {
                appendEntry(
                    MeTimelineEntry(
                        id = nextEntryId(nowMs),
                        timestampMs = nowMs,
                        kind = MeTimelineEntryKind.JOURNAL_NOTE,
                        text = rawText,
                        protectedLiterals =
                            MeBotImmersionRenderer.extractProtectedLiterals(rawText),
                        cueChips = result.cueChips.take(2),
                        intentWire = result.intent.wire,
                        narrativeCaptured = result.narrativeCaptured,
                    )
                )
            }
            result.intent == MeBotIntent.CREATE_CHECKLIST &&
                result.dialogueState == MeBotDialogueState.EXECUTED -> {
                val items = result.slots.checklistItems.ifEmpty { listOf(rawText) }
                appendEntry(
                    MeTimelineEntry(
                        id = nextEntryId(nowMs),
                        timestampMs = nowMs,
                        kind = MeTimelineEntryKind.CHECKLIST,
                        text = items.joinToString(", "),
                        checklistItems = items.map { MeChecklistEntryItem(it, false) },
                        intentWire = result.intent.wire,
                    )
                )
            }
            result.dialogueState == MeBotDialogueState.AWAITING_DISAMBIGUATION ||
                result.dialogueState == MeBotDialogueState.AWAITING_CONFIRM ||
                result.dialogueState == MeBotDialogueState.AWAITING_SLOT -> {
                appendEntry(
                    MeTimelineEntry(
                        id = nextEntryId(nowMs),
                        timestampMs = nowMs,
                        kind = MeTimelineEntryKind.PROMPT_CARD,
                        text = rawText,
                        disambiguationOptions = result.disambiguationOptions,
                        pendingConfirmIntent = result.intent,
                        pendingConfirmSlots = result.slots,
                        intentWire = result.intent.wire,
                    )
                )
            }
            else -> {
                appendEntry(
                    MeTimelineEntry(
                        id = nextEntryId(nowMs),
                        timestampMs = nowMs,
                        kind = MeTimelineEntryKind.COMMAND_RECEIPT,
                        text = formatReceiptSummary(result),
                        intentWire = result.intent.wire,
                    )
                )
            }
        }

        if (result.tier == MeBotPresentationTier.TIER_2_SHEET && result.sheetId != null) {
            activeSheetId = result.sheetId
        }
        syncFromEngine(result)
        persistToDisk()
    }

    private fun recordUndoTimelineIfPushed(
        preTimeline: List<MeTimelineEntry>,
        preUndoDepth: Int,
        postUndoDepth: Int,
    ) {
        if (
            postUndoDepth > preUndoDepth ||
                (preUndoDepth == MeBotEngine.MAX_UNDO_STEPS &&
                    postUndoDepth == MeBotEngine.MAX_UNDO_STEPS)
        ) {
            if (timelineUndoSnapshots.size >= MeBotEngine.MAX_UNDO_STEPS) {
                timelineUndoSnapshots.removeFirst()
            }
            timelineUndoSnapshots.addLast(preTimeline)
        }
    }

    private fun formatReceiptSummary(result: MeBotTurnResult): String {
        if (result.intent == MeBotIntent.SET_ROUTINE_WINDOW) {
            val start = result.slots.startMin
            val end = result.slots.endMin
            if (start != null && end != null) {
                val range = "${formatMinuteClock(start)}–${formatMinuteClock(end)}"
                return resolveChrome("downtime_saved", literalArg = range)
            }
        }
        return result.intent.wire.replace('_', ' ')
    }

    private fun formatMinuteClock(totalMinutes: Int): String {
        val norm = ((totalMinutes % 1440) + 1440) % 1440
        val h = norm / 60
        val m = norm % 60
        return "%02d:%02d".format(h, m)
    }

    private fun syncFromEngine(result: MeBotTurnResult) {
        vaultState = engine.vault
        dialogueState = engine.dialogueState
        undoDepth = engine.undoDepth()
        lastTurnResult = result
    }

    private fun appendEntry(entry: MeTimelineEntry) {
        val capped = if (timeline.size >= MAX_TIMELINE_ENTRIES) timeline.drop(1) else timeline
        timeline = capped + entry
    }

    private fun nextEntryId(nowMs: Long): String = "me-${nowMs}-${nextEntrySeq++}"

    internal fun resetInMemoryForErasure() {
        engine.clearForSignOutOrErasure()
        timelineUndoSnapshots.clear()
        activeTheme = MeSpaceAppTheme.GUAVA_CREAM
        composerMode = MeComposerMode.NOTE
        timeline = emptyList()
        vaultState = engine.vault
        dialogueState = engine.dialogueState
        undoDepth = 0
        isHoldingToReveal = false
        activeSheetId = null
        isDirectoryOpen = false
        isThemePickerOpen = false
        lastTurnResult = null
        nextEntrySeq = 1
    }

    private fun stateDirectory(): File = File(noBackupFilesDir, DIR_NAME)

    private fun stateFile(): File = File(stateDirectory(), STATE_FILE_NAME)

    private fun persistToDisk() {
        val dir = stateDirectory()
        if (!dir.exists() && !dir.mkdirs()) return
        val payload = serializeStateJson().toString()
        val target = stateFile()
        val tmp = File(dir, "$STATE_FILE_NAME.tmp")
        try {
            FileOutputStream(tmp).use { stream ->
                stream.write(payload.toByteArray(Charsets.UTF_8))
                stream.flush()
                stream.fd.sync()
            }
            if (target.exists() && !target.delete()) {
                tmp.delete()
                return
            }
            if (!tmp.renameTo(target)) {
                tmp.delete()
            }
        } catch (err: Exception) {
            tmp.delete()
        }
    }

    private fun loadFromDisk() {
        val prefTheme = prefs?.getString(PREF_ACTIVE_THEME, null)
        if (prefTheme != null) {
            activeTheme = MeSpaceAppTheme.fromWire(prefTheme)
        }
        val file = stateFile()
        if (!file.isFile) return
        val root =
            try {
                JSONObject(file.readText(Charsets.UTF_8))
            } catch (err: Exception) {
                return
            }
        if (root.optInt("version", 0) != SCHEMA_VERSION) return
        if (prefTheme == null) {
            activeTheme = MeSpaceAppTheme.fromWire(root.optString("active_theme", ""))
        }
        nextEntrySeq = root.optInt("next_seq", 1).coerceAtLeast(1)
        restoreTimelineJson(root.optJSONArray("timeline"))
        val loadedVault = parseVaultJson(root.optJSONObject("vault"))
        engine =
            MeBotEngine(
                knownLanguage = engine.knownLanguage,
                targetLanguage = engine.targetLanguage,
                initialContacts = engine.contacts,
                initialVault = loadedVault,
            )
        vaultState = engine.vault
        dialogueState = engine.dialogueState
        undoDepth = engine.undoDepth()
    }

    private fun serializeStateJson(): JSONObject {
        val root = JSONObject()
        root.put("version", SCHEMA_VERSION)
        root.put("active_theme", activeTheme.wireId)
        root.put("next_seq", nextEntrySeq)
        root.put("vault", serializeVaultJson(engine.vault))

        val tlArr = JSONArray()
        for (entry in timeline) {
            val itemObj = JSONObject()
            itemObj.put("id", entry.id)
            itemObj.put("ts", entry.timestampMs)
            itemObj.put("kind", entry.kind.wire)
            itemObj.put("text", entry.text)
            itemObj.put("intent_wire", entry.intentWire ?: JSONObject.NULL)
            itemObj.put("narrative", entry.narrativeCaptured)
            val clArr = JSONArray()
            for (ci in entry.checklistItems) {
                clArr.put(JSONObject().put("text", ci.text).put("checked", ci.checked))
            }
            itemObj.put("checklist", clArr)
            tlArr.put(itemObj)
        }
        root.put("timeline", tlArr)
        return root
    }

    private fun serializeVaultJson(v: MeBotVaultState): JSONObject {
        val vaultObj = JSONObject()
        vaultObj.put("routine_paused_until_ms", v.routinePausedUntilMs ?: -1L)
        vaultObj.put("routine_sharing", v.routineSharingEnabled)
        vaultObj.put("message_previews", v.messagePreviewsEnabled)
        vaultObj.put("practice_language", v.practiceLanguage)
        vaultObj.put("custom_sound_mode", v.customSoundMode)
        vaultObj.put("journal_entries", JSONArray(v.journalEntries))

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
        vaultObj.put("routine_windows", windowsArr)

        val etiquetteObj = JSONObject()
        for ((peerId, ov) in v.contactEtiquette) {
            etiquetteObj.put(peerId, ov.wireName)
        }
        vaultObj.put("contact_etiquette", etiquetteObj)

        val mutedObj = JSONObject()
        for ((peerId, untilMs) in v.mutedContactsUntilMs) {
            mutedObj.put(peerId, untilMs)
        }
        vaultObj.put("muted_contacts", mutedObj)

        val checklistsArr = JSONArray()
        for (list in v.checklists) {
            checklistsArr.put(JSONArray(list))
        }
        vaultObj.put("checklists", checklistsArr)

        val remindersArr = JSONArray()
        for ((text, bucket) in v.reminders) {
            remindersArr.put(JSONObject().put("text", text).put("bucket", bucket))
        }
        vaultObj.put("reminders", remindersArr)
        return vaultObj
    }

    private fun parseVaultJson(vaultObj: JSONObject?): MeBotVaultState {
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
            for (k in eObj.keys()) {
                etiquette[k] = ContactEtiquetteOverride.fromWire(eObj.optString(k, ""))
            }
        }
        val muted = LinkedHashMap<String, Long>()
        val mObj = vaultObj.optJSONObject("muted_contacts")
        if (mObj != null) {
            for (k in mObj.keys()) {
                muted[k] = mObj.optLong(k, 0L)
            }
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

    private fun restoreTimelineJson(arr: JSONArray?) {
        if (arr == null) return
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
        timeline = restored
    }

    companion object {
        const val DIR_NAME = "me-space"
        const val STATE_FILE_NAME = "me-space-state-v1.json"
        const val PREFS_NAME = "me_space_prefs"
        const val PREF_ACTIVE_THEME = "active_theme"
        private const val SCHEMA_VERSION = 1
        private const val MAX_TIMELINE_ENTRIES = 250

        private val registryLock = Any()
        private val liveStores = ArrayList<WeakReference<MeSpaceStore>>()

        fun fromContext(
            context: Context,
            knownLanguage: String = "en",
            targetLanguage: String = "es",
            initialContacts: List<MeBotContact> = emptyList(),
            clockMs: () -> Long = System::currentTimeMillis,
        ): MeSpaceStore {
            val appCtx = context.applicationContext
            return MeSpaceStore(
                noBackupFilesDir = appCtx.noBackupFilesDir,
                prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
                initialContacts = initialContacts,
                clockMs = clockMs,
            )
        }

        private fun registerInstance(store: MeSpaceStore) {
            synchronized(registryLock) {
                liveStores.removeAll { it.get() == null }
                liveStores.add(WeakReference(store))
            }
        }

        fun clearForAccountDeletion(context: Context) {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            clearForAccountDeletion(appCtx.noBackupFilesDir, prefs)
            val dataDir = appCtx.filesDir?.parentFile
            if (dataDir != null) {
                val sharedPrefsXml = File(dataDir, "shared_prefs/$PREFS_NAME.xml")
                if (sharedPrefsXml.exists()) {
                    sharedPrefsXml.delete()
                }
            }
        }

        fun clearForAccountDeletion(noBackupFilesDir: File, prefs: SharedPreferences?) {
            val active =
                synchronized(registryLock) {
                    val list = liveStores.mapNotNull { it.get() }
                    liveStores.removeAll { it.get() == null }
                    list
                }
            for (store in active) {
                if (store.noBackupFilesDir == noBackupFilesDir) {
                    store.resetInMemoryForErasure()
                }
            }
            prefs?.edit()?.clear()?.commit()
            val dir = File(noBackupFilesDir, DIR_NAME)
            if (dir.exists()) {
                check(dir.deleteRecursively()) { "MeSpaceStore local cleanup incomplete" }
            }
        }
    }
}
