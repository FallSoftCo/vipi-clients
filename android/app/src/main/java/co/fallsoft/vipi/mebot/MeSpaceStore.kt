package co.fallsoft.vipi.mebot

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.ui.ConversationWallpaper
import co.fallsoft.vipi.ui.MamboWallpaperPolicy
import co.fallsoft.vipi.ui.VipiThemeId
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import org.json.JSONObject

/**
 * Local offline-only state & persistence store for Floor `-1` `"Me"`.
 *
 * Backed directly by [MeBotEngine] (`100%` offline, zero LLM, zero network) with 15-step Undo,
 * capture-first Journal & Checklist, free App Themes paired with Horizon watercolor palettes,
 * 5-beat First-Run Setup & Horizon Rhythm, and atomic zero-residue wipe on `AccountDeletion`.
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

    val targetLanguage: String
        get() = engine.targetLanguage

    var activeTheme by mutableStateOf(MeSpaceAppTheme.GUAVA_CREAM)
        private set

    var wallpaperOverride by mutableStateOf<ConversationWallpaper?>(null)
        private set

    internal val activeWallpaper: ConversationWallpaper
        get() =
            MamboWallpaperPolicy.resolveEffectiveWallpaper(
                themeId = activeTheme.themeId,
                wallpaperOverride = wallpaperOverride,
            )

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

    var hasCompletedFirstRunWizard by mutableStateOf(false)
        private set

    var isSetupWizardOpen by mutableStateOf(false)
        private set

    var wizardStep by mutableStateOf(MeWizardStep.JUST_YOURS)
        private set

    var horizonRhythm by mutableStateOf(MeHorizonRhythmConfig())
        private set

    var activeDailyOverride by mutableStateOf<MeDailyOverride?>(null)
        private set

    var lastTurnResult by mutableStateOf<MeBotTurnResult?>(null)
        private set

    val shouldPresentSetupWizard: Boolean
        get() = !hasCompletedFirstRunWizard || isSetupWizardOpen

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

    fun openSetupWizard(initialStep: MeWizardStep = MeWizardStep.JUST_YOURS) {
        wizardStep = initialStep
        isSetupWizardOpen = true
    }

    fun setWizardStepValue(step: MeWizardStep) {
        wizardStep = step
    }

    fun advanceWizardStep() {
        if (wizardStep == MeWizardStep.YOUR_FEEL) {
            completeFirstRunWizard()
        } else {
            wizardStep = wizardStep.next()
        }
    }

    fun stepBackWizard() {
        wizardStep = wizardStep.previous()
    }

    fun skipFirstRunWizard() {
        hasCompletedFirstRunWizard = true
        isSetupWizardOpen = false
        wizardStep = MeWizardStep.JUST_YOURS
        prefs?.edit()?.putBoolean(PREF_WIZARD_COMPLETED, true)?.apply()
        persistToDisk()
    }

    fun completeFirstRunWizard() {
        hasCompletedFirstRunWizard = true
        isSetupWizardOpen = false
        wizardStep = MeWizardStep.JUST_YOURS
        prefs?.edit()?.putBoolean(PREF_WIZARD_COMPLETED, true)?.apply()
        persistToDisk()
    }

    fun updateHorizonRhythm(config: MeHorizonRhythmConfig) {
        horizonRhythm = config
        persistToDisk()
    }

    fun clearDailyOverride() {
        activeDailyOverride = null
        persistToDisk()
    }

    fun effectiveHorizonPlaceId(nowMs: Long = clockMs()): String {
        val ov = activeDailyOverride?.takeIf { it.isActiveAt(nowMs) }
        return ov?.placeIdOverride
            ?: horizonRhythm.primaryPlaceId
            ?: MeZeroLlmOverrideParser.DEFAULT_PREVIEW_PLACE_ID
    }

    fun effectiveHorizonPlaceDisplayName(nowMs: Long = clockMs()): String =
        MeZeroLlmOverrideParser.placeNameForId(effectiveHorizonPlaceId(nowMs)) ?: "Williamsburg"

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
        val changed = activeTheme != theme || wallpaperOverride != null
        activeTheme = theme
        wallpaperOverride = null
        prefs
            ?.edit()
            ?.putString(PREF_ACTIVE_THEME, theme.wireId)
            ?.remove(PREF_WALLPAPER_OVERRIDE)
            ?.apply()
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

    internal fun selectThemeId(
        themeId: VipiThemeId,
        nowMs: Long = clockMs(),
        appendReceipt: Boolean = true,
    ) =
        selectTheme(
            MeSpaceAppTheme.fromThemeId(themeId),
            nowMs = nowMs,
            appendReceipt = appendReceipt,
        )

    internal fun selectWallpaper(wallpaper: ConversationWallpaper) {
        val nextOverride = wallpaper.takeUnless { it == activeTheme.defaultWallpaper }
        wallpaperOverride = nextOverride
        prefs?.edit()?.let { editor ->
            if (nextOverride == null) editor.remove(PREF_WALLPAPER_OVERRIDE)
            else editor.putString(PREF_WALLPAPER_OVERRIDE, nextOverride.wireId)
            editor.apply()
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

        val chatOverride =
            MeZeroLlmOverrideParser.parse(
                rawText = trimmed,
                nowMs = nowMs,
            )
        if (chatOverride != null) {
            activeDailyOverride = chatOverride
            if (horizonRhythm.primaryPlaceId == null && chatOverride.placeIdOverride != null) {
                horizonRhythm = horizonRhythm.copy(primaryPlaceId = chatOverride.placeIdOverride)
            }
            appendEntry(
                MeTimelineEntry(
                    id = nextEntryId(nowMs),
                    timestampMs = nowMs,
                    kind = MeTimelineEntryKind.COMMAND_RECEIPT,
                    text = chatOverride.summaryLabel,
                    intentWire = "horizon_rhythm_override",
                )
            )
            persistToDisk()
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
        timeline = timeline.filterNot { it.id == promptEntryId }
        processTurn("note: ${originalText.trim()}", nowMs = nowMs)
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
            if (restored != null) timeline = restored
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
        return "%02d:%02d".format(norm / 60, norm % 60)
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
        wallpaperOverride = null
        composerMode = MeComposerMode.NOTE
        timeline = emptyList()
        vaultState = engine.vault
        dialogueState = engine.dialogueState
        undoDepth = 0
        isHoldingToReveal = false
        activeSheetId = null
        isDirectoryOpen = false
        isThemePickerOpen = false
        hasCompletedFirstRunWizard = false
        isSetupWizardOpen = false
        wizardStep = MeWizardStep.JUST_YOURS
        horizonRhythm = MeHorizonRhythmConfig()
        activeDailyOverride = null
        lastTurnResult = null
        nextEntrySeq = 1
    }

    private fun stateDirectory(): File = File(noBackupFilesDir, DIR_NAME)

    private fun stateFile(): File = File(stateDirectory(), STATE_FILE_NAME)

    private fun persistToDisk() {
        val dir = stateDirectory()
        if (!dir.exists() && !dir.mkdirs()) return
        val payload =
            JSONObject()
                .put("version", SCHEMA_VERSION)
                .put("active_theme", activeTheme.wireId)
                .put("wallpaper_override", wallpaperOverride?.wireId ?: JSONObject.NULL)
                .put("next_seq", nextEntrySeq)
                .put("wizard_completed", hasCompletedFirstRunWizard)
                .put("horizon_rhythm", MeSpaceJsonCodec.serializeRhythmJson(horizonRhythm))
                .put("daily_override", MeSpaceJsonCodec.serializeOverrideJson(activeDailyOverride))
                .put("vault", MeSpaceJsonCodec.serializeVaultJson(engine.vault))
                .put("timeline", MeSpaceJsonCodec.serializeTimelineJson(timeline))
                .toString()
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
            if (!tmp.renameTo(target)) tmp.delete()
        } catch (_: Exception) {
            tmp.delete()
        }
    }

    private fun loadFromDisk() {
        val prefTheme = prefs?.getString(PREF_ACTIVE_THEME, null)
        if (prefTheme != null) activeTheme = MeSpaceAppTheme.fromWire(prefTheme)
        val hasPrefWallpaper = prefs?.contains(PREF_WALLPAPER_OVERRIDE) == true
        if (hasPrefWallpaper) {
            wallpaperOverride =
                ConversationWallpaper.fromWire(prefs?.getString(PREF_WALLPAPER_OVERRIDE, null))
        }
        if (prefs?.getBoolean(PREF_WIZARD_COMPLETED, false) == true) {
            hasCompletedFirstRunWizard = true
        }
        val file = stateFile()
        if (!file.isFile) return
        val root =
            try {
                JSONObject(file.readText(Charsets.UTF_8))
            } catch (_: Exception) {
                return
            }
        if (root.optInt("version", 0) != SCHEMA_VERSION) return
        if (prefTheme == null) {
            activeTheme = MeSpaceAppTheme.fromWire(root.optString("active_theme", ""))
        }
        if (!hasPrefWallpaper) {
            val rawWallpaper =
                root.optString("wallpaper_override", "").takeIf {
                    it.isNotEmpty() && it != "null"
                }
            wallpaperOverride = ConversationWallpaper.fromWire(rawWallpaper)
        }
        hasCompletedFirstRunWizard =
            hasCompletedFirstRunWizard || root.optBoolean("wizard_completed", false)
        horizonRhythm = MeSpaceJsonCodec.parseRhythmJson(root.optJSONObject("horizon_rhythm"))
        activeDailyOverride =
            MeSpaceJsonCodec.parseOverrideJson(root.optJSONObject("daily_override"))
        nextEntrySeq = root.optInt("next_seq", 1).coerceAtLeast(1)
        timeline = MeSpaceJsonCodec.parseTimelineJson(root.optJSONArray("timeline"))
        val loadedVault = MeSpaceJsonCodec.parseVaultJson(root.optJSONObject("vault"))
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

    companion object {
        const val DIR_NAME = "me-space"
        const val STATE_FILE_NAME = "me-space-state-v1.json"
        const val PREFS_NAME = "me_space_prefs"
        const val PREF_ACTIVE_THEME = "active_theme"
        const val PREF_WALLPAPER_OVERRIDE = "wallpaper_override"
        const val PREF_WIZARD_COMPLETED = "wizard_completed_v1"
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

        fun activeInstanceOrNull(): MeSpaceStore? =
            synchronized(registryLock) {
                liveStores.removeAll { it.get() == null }
                liveStores.lastOrNull()?.get()
            }

        fun clearForAccountDeletion(context: Context) {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            clearForAccountDeletion(appCtx.noBackupFilesDir, prefs)
            val dataDir = appCtx.filesDir?.parentFile
            if (dataDir != null) {
                val sharedPrefsXml = File(dataDir, "shared_prefs/$PREFS_NAME.xml")
                if (sharedPrefsXml.exists()) sharedPrefsXml.delete()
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
