package co.fallsoft.vipi.immersion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val COMMON_GRAMMAR_PRIORITY =
    listOf("es", "fr", "pt", "it", "de", "ja", "ko", "zh", "ar", "hi", "ru", "tr")

private val STUDIO_DEMO_PHRASES: Map<String, String> =
    mapOf(
        "es" to "¿Alcanzaste el último tren? Te guardé cena caliente.",
        "fr" to "Tu as attrapé le dernier train ? Je t’ai gardé un dîner chaud.",
        "pt" to "Você pegou o último trem? Guardei um jantar quentinho para você.",
        "it" to "Hai preso l’ultimo treno? Ti ho tenuto la cena al caldo.",
        "de" to "Hast du den letzten Zug erreicht? Ich habe dir warmes Essen aufgehoben.",
        "ja" to "終電に間に合った？温かい晩ごはんを残しておいたよ。",
        "zh" to "你赶上末班车了吗？我给你留了热饭。",
        "ko" to "막차 탔어? 따뜻한 저녁 남겨 뒀어.",
        "ar" to "هل لحقت بآخر قطار؟ احتفظت لك بعشاء دافئ.",
        "ru" to "Ты успел на последний поезд? Я оставил тебе горячий ужин.",
        "hi" to "क्या तुम्हें आखिरी ट्रेन मिली? मैंने तुम्हारे लिए गरम खाना रखा है।",
        "tr" to "Son trene yetiştin mi? Sana sıcak akşam yemeği ayırdım.",
        "sw" to "Uliwahi treni ya mwisho? Nimekuwekea chakula cha moto.",
        "en" to "Did you catch the last train? I saved you a warm dinner.",
    )

private val RTL_FALLBACK_CODES = setOf("ar", "he", "fa", "ur", "ug")

internal fun grammarPackStudioDemoSentence(
    language: String,
    fallbackPhrase: String? = null,
): String {
    val canonical = GrammarCatalog.canonicalGrammarLanguage(language)
    return STUDIO_DEMO_PHRASES[canonical]
        ?: fallbackPhrase?.trim()?.takeIf { it.isNotEmpty() }
        ?: STUDIO_DEMO_PHRASES.getValue("en")
}

internal fun orderGrammarPackLanguages(
    targetLanguage: String,
    knownLanguage: String,
    installedCodes: Set<String>,
    allSupported: List<String>,
    activeLanguage: String? = null,
): List<String> {
    val supportedSet = allSupported.toSet()
    val result = ArrayList<String>(allSupported.size)
    val seen = LinkedHashSet<String>()

    fun appendIfValid(raw: String?) {
        if (raw.isNullOrBlank()) return
        val canonical = GrammarCatalog.canonicalGrammarLanguage(raw)
        if (canonical in supportedSet && seen.add(canonical)) {
            result += canonical
        }
    }

    appendIfValid(activeLanguage)
    appendIfValid(targetLanguage)
    installedCodes.sorted().forEach(::appendIfValid)
    appendIfValid(knownLanguage)
    COMMON_GRAMMAR_PRIORITY.forEach(::appendIfValid)
    allSupported.forEach(::appendIfValid)
    return result
}

internal fun localizedGrammarLanguageName(code: String): String {
    val canonical = GrammarCatalog.canonicalGrammarLanguage(code)
    val display = Locale.forLanguageTag(canonical).getDisplayLanguage(Locale.getDefault()).trim()
    return if (display.isEmpty() || display.equals(canonical, ignoreCase = true)) {
        canonical.uppercase(Locale.ROOT)
    } else {
        display.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
    }
}

private fun resolveInitialGrammarStudioLang(
    targetLanguage: String,
    knownLanguage: String,
    supportedLangs: List<String>,
): String {
    val targetCanonical = GrammarCatalog.canonicalGrammarLanguage(targetLanguage)
    val knownCanonical = GrammarCatalog.canonicalGrammarLanguage(knownLanguage)
    return when {
        targetCanonical in supportedLangs -> targetCanonical
        knownCanonical in supportedLangs -> knownCanonical
        "es" in supportedLangs -> "es"
        else -> supportedLangs.firstOrNull() ?: "es"
    }
}

private fun resolvePackTileState(
    code: String,
    installedCodes: Set<String>,
    downloadingProgress: Map<String, Float>,
    failedPacks: Map<String, Boolean>,
): GrammarPackTileState =
    when {
        code in installedCodes -> GrammarPackTileState.Installed
        code in downloadingProgress ->
            GrammarPackTileState.Downloading(downloadingProgress[code] ?: 0.05f)
        failedPacks[code] == true -> GrammarPackTileState.Failed
        else -> GrammarPackTileState.Idle
    }

private fun launchGrammarPackDownload(
    scope: kotlinx.coroutines.CoroutineScope,
    context: android.content.Context,
    code: String,
    allowCellular: Boolean,
    downloadingProgress: MutableMap<String, Float>,
    failedPacks: MutableMap<String, Boolean>,
    onInstalledUpdated: (Set<String>) -> Unit,
) {
    if (code in downloadingProgress) return
    failedPacks.remove(code)
    downloadingProgress[code] = 0.04f
    scope.launch {
        try {
            GrammarPackStore.download(
                context = context,
                language = code,
                allowCellular = allowCellular,
            ) { done, total ->
                if (total > 0L) {
                    val progress = (done.toFloat() / total.toFloat()).coerceIn(0.04f, 1f)
                    scope.launch(Dispatchers.Main.immediate) {
                        if (code in downloadingProgress) {
                            downloadingProgress[code] = progress
                        }
                    }
                }
            }
            downloadingProgress.remove(code)
            onInstalledUpdated(
                withContext(Dispatchers.IO) { GrammarPackStore.installedLanguages(context) }
            )
        } catch (cancelled: CancellationException) {
            downloadingProgress.remove(code)
            throw cancelled
        } catch (_: Exception) {
            downloadingProgress.remove(code)
            failedPacks[code] = true
        }
    }
}

private data class StudioCatalogSnapshot(
    val supportedLangs: List<String>,
    val installedCodes: Set<String>,
    val packSizesByCode: Map<String, String>,
    val packRtlByCode: Map<String, Boolean>,
)

private suspend fun loadStudioCatalogSnapshot(
    context: android.content.Context
): StudioCatalogSnapshot =
    withContext(Dispatchers.IO) {
        val supported = GrammarPackStore.supportedLanguages(context)
        val installed = GrammarPackStore.installedLanguages(context)
        val sizes = supported.associateWith { code ->
            GrammarPackStore.specFor(context, code)
                ?.let { GrammarPackStore.formatSizeMiB(it.gzipBytes) }
                .orEmpty()
        }
        val rtl = supported.associateWith { code ->
            GrammarPackStore.specFor(context, code)?.isRtl == true
        }
        StudioCatalogSnapshot(supported, installed, sizes, rtl)
    }

/**
 * Full-screen **Offline Grammar Packs** studio opened from Capability Atlas (`GRAMMAR`). Mirrors
 * iOS `GrammarLabView`: interactive 2-finger pinchable friend message bubble on top (`0× → 1× →
 * 2×`) using inline color-coded POS pills, optional custom sentence sandbox, and a 2-column offline
 * packs grid with 1-tap download progress and removal confirmation.
 */
@Composable
internal fun GrammarPacksStudioScreen(
    targetLanguage: String,
    knownLanguage: String,
    onDismiss: () -> Unit,
    allowCellularDownloads: Boolean = LocalAllowCellularGrammarDownloads.current,
    fallbackPhraseForLang: (String) -> String? = { null },
) {
    val context = LocalContext.current
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    val scope = rememberCoroutineScope()
    var snapshot by
        remember(context) {
            mutableStateOf(StudioCatalogSnapshot(emptyList(), emptySet(), emptyMap(), emptyMap()))
        }
    val downloadingProgress = remember { mutableStateMapOf<String, Float>() }
    val failedPacks = remember { mutableStateMapOf<String, Boolean>() }

    var hasUserSelectedLang by remember { mutableStateOf(false) }
    var selectedLang by
        remember(targetLanguage, knownLanguage) {
            mutableStateOf(GrammarCatalog.canonicalGrammarLanguage(targetLanguage).ifBlank { "es" })
        }
    var customDraft by remember(selectedLang) { mutableStateOf("") }
    var showInlineBreakdown by remember(selectedLang) { mutableStateOf(false) }
    var showCustomInput by remember { mutableStateOf(false) }
    var showAllMenu by remember { mutableStateOf(false) }
    var fullSheetTarget by remember { mutableStateOf<GrammarSheetTarget?>(null) }
    var confirmRemoveCode by remember { mutableStateOf<String?>(null) }
    var previewEpoch by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val loaded = loadStudioCatalogSnapshot(context)
        snapshot = loaded
        if (!hasUserSelectedLang && loaded.supportedLangs.isNotEmpty()) {
            selectedLang =
                resolveInitialGrammarStudioLang(
                    targetLanguage,
                    knownLanguage,
                    loaded.supportedLangs,
                )
        }
    }

    val orderedLangs =
        remember(
            targetLanguage,
            knownLanguage,
            snapshot.installedCodes,
            snapshot.supportedLangs,
            selectedLang,
        ) {
            orderGrammarPackLanguages(
                targetLanguage = targetLanguage,
                knownLanguage = knownLanguage,
                installedCodes = snapshot.installedCodes,
                allSupported = snapshot.supportedLangs,
                activeLanguage = selectedLang,
            )
        }
    val activeSentence =
        remember(selectedLang, customDraft) {
            customDraft.trim().ifEmpty {
                grammarPackStudioDemoSentence(selectedLang, fallbackPhraseForLang(selectedLang))
            }
        }
    val activeIsRtl = snapshot.packRtlByCode[selectedLang] ?: (selectedLang in RTL_FALLBACK_CODES)
    val currentTarget =
        remember(selectedLang, activeSentence, previewEpoch) {
            GrammarSheetTarget(
                messageId = "grammar-studio:$selectedLang",
                text = activeSentence,
                language = selectedLang,
                initialZoomLevel = GrammarZoomLevel.INLINE.value,
                reloadKey = previewEpoch,
            )
        }

    fun selectLanguage(code: String) {
        hasUserSelectedLang = true
        selectedLang = GrammarCatalog.canonicalGrammarLanguage(code)
        showInlineBreakdown = false
        customDraft = ""
    }

    fun refreshInstalledCodes() {
        scope.launch {
            val updated =
                withContext(Dispatchers.IO) { GrammarPackStore.installedLanguages(context) }
            snapshot = snapshot.copy(installedCodes = updated)
        }
    }

    fun startPackDownload(code: String) =
        launchGrammarPackDownload(
            scope = scope,
            context = context,
            code = code,
            allowCellular = allowCellularDownloads,
            downloadingProgress = downloadingProgress,
            failedPacks = failedPacks,
            onInstalledUpdated = { updated -> snapshot = snapshot.copy(installedCodes = updated) },
        )

    val gridState =
        OfflinePacksGridState(
            orderedLangs = orderedLangs,
            activeLang = selectedLang,
            installedCodes = snapshot.installedCodes,
            showAllMenu = showAllMenu,
            tileStateFor = { code ->
                resolvePackTileState(
                    code,
                    snapshot.installedCodes,
                    downloadingProgress,
                    failedPacks,
                )
            },
            sizeLabelFor = { code -> snapshot.packSizesByCode[code].orEmpty() },
        )
    val gridActions =
        OfflinePacksGridActions(
            onToggleAllMenu = { showAllMenu = !showAllMenu },
            onDismissAllMenu = { showAllMenu = false },
            onSelectLanguage = ::selectLanguage,
            onTapPack = { code, tileState ->
                selectLanguage(code)
                if (
                    tileState is GrammarPackTileState.Idle ||
                        tileState is GrammarPackTileState.Failed
                ) {
                    startPackDownload(code)
                }
            },
            onRequestRemove = { code -> confirmRemoveCode = code },
        )

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        GrammarPacksStudioContent(
            state =
                GrammarPacksStudioContentState(
                    selectedLang = selectedLang,
                    activeSentence = activeSentence,
                    activeIsRtl = activeIsRtl,
                    showInlineBreakdown = showInlineBreakdown,
                    showCustomInput = showCustomInput,
                    customDraft = customDraft,
                    motionEnabled = motionEnabled,
                    allowCellularDownloads = allowCellularDownloads,
                    currentTarget = currentTarget,
                    gridState = gridState,
                ),
            actions =
                GrammarPacksStudioContentActions(
                    onDismiss = onDismiss,
                    onToggleInline = { showInlineBreakdown = !showInlineBreakdown },
                    onExpandInline = { showInlineBreakdown = true },
                    onCollapseInline = { showInlineBreakdown = false },
                    onOpenFull = { tokIdx ->
                        fullSheetTarget =
                            currentTarget.copy(
                                initialZoomLevel = GrammarZoomLevel.FULL.value,
                                initialTokIdx = tokIdx,
                            )
                    },
                    onPackInstalled = ::refreshInstalledCodes,
                    onToggleCustomInput = { showCustomInput = !showCustomInput },
                    onCustomDraftChange = { customDraft = it },
                    gridActions = gridActions,
                ),
        )
    }

    fullSheetTarget?.let { target ->
        GrammarOverlayHost(
            target = target,
            allowCellularDownloads = allowCellularDownloads,
            onPackInstalled = ::refreshInstalledCodes,
            onDismiss = { fullSheetTarget = null },
            onShrinkToInline = {
                fullSheetTarget = null
                showInlineBreakdown = true
            },
        )
    }

    confirmRemoveCode?.let { code ->
        ConfirmRemovePackDialog(
            code = code,
            palette = palette,
            onDismiss = { confirmRemoveCode = null },
            onConfirmRemove = {
                confirmRemoveCode = null
                showInlineBreakdown = false
                fullSheetTarget = null
                scope.launch {
                    withContext(Dispatchers.IO) { GrammarPackStore.remove(context, code) }
                    previewEpoch++
                    val updated =
                        withContext(Dispatchers.IO) {
                            GrammarPackStore.installedLanguages(context)
                        }
                    snapshot = snapshot.copy(installedCodes = updated)
                }
            },
        )
    }
}

private data class GrammarPacksStudioContentState(
    val selectedLang: String,
    val activeSentence: String,
    val activeIsRtl: Boolean,
    val showInlineBreakdown: Boolean,
    val showCustomInput: Boolean,
    val customDraft: String,
    val motionEnabled: Boolean,
    val allowCellularDownloads: Boolean,
    val currentTarget: GrammarSheetTarget,
    val gridState: OfflinePacksGridState,
)

private data class GrammarPacksStudioContentActions(
    val onDismiss: () -> Unit,
    val onToggleInline: () -> Unit,
    val onExpandInline: () -> Unit,
    val onCollapseInline: () -> Unit,
    val onOpenFull: (Int) -> Unit,
    val onPackInstalled: () -> Unit,
    val onToggleCustomInput: () -> Unit,
    val onCustomDraftChange: (String) -> Unit,
    val gridActions: OfflinePacksGridActions,
)

@Composable
private fun GrammarPacksStudioContent(
    state: GrammarPacksStudioContentState,
    actions: GrammarPacksStudioContentActions,
) {
    val palette = vipiPalette()
    Surface(
        color = palette.canvas,
        modifier = Modifier.fillMaxSize().testTag("grammar-packs-studio"),
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            StudioTopBar(palette = palette, onDismiss = actions.onDismiss)
            HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
            Column(
                modifier =
                    Modifier.weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                TryAPinchStudioCard(
                    activeLang = state.selectedLang,
                    activeSentence = state.activeSentence,
                    isRtl = state.activeIsRtl,
                    showInlineBreakdown = state.showInlineBreakdown,
                    palette = palette,
                    onToggleInline = actions.onToggleInline,
                    onExpandInline = actions.onExpandInline,
                    onCollapseInline = actions.onCollapseInline,
                    onOpenFull = { actions.onOpenFull(-1) },
                )
                AnimatedVisibility(
                    visible = state.showInlineBreakdown && state.activeSentence.isNotBlank(),
                    enter = if (state.motionEnabled) expandVertically() + fadeIn() else fadeIn(),
                    exit = if (state.motionEnabled) shrinkVertically() + fadeOut() else fadeOut(),
                ) {
                    GrammarZoomInlineSection(
                        target = state.currentTarget,
                        allowCellularDownloads = state.allowCellularDownloads,
                        onPackInstalled = actions.onPackInstalled,
                        onExpandFull = actions.onOpenFull,
                        onCollapse = actions.onCollapseInline,
                    )
                }
                CustomSentenceDisclosureCard(
                    expanded = state.showCustomInput,
                    draft = state.customDraft,
                    isRtl = state.activeIsRtl,
                    palette = palette,
                    onToggle = actions.onToggleCustomInput,
                    onDraftChange = actions.onCustomDraftChange,
                )
                OfflinePacksGridSection(
                    state = state.gridState,
                    actions = actions.gridActions,
                    palette = palette,
                    isDark = isDarkGrammarPalette(palette),
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
