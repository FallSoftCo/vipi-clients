package co.fallsoft.vipi.immersion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.speech.NeuralVoiceStore
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val LocalLanguageDownloadScope = staticCompositionLocalOf<CoroutineScope?> { null }
internal val LocalPracticeLanguageSwitcherHost =
    staticCompositionLocalOf<PracticeLanguageSwitcherHost?> { null }

internal class PracticeLanguageSwitcherHost(
    private val appContext: android.content.Context,
    val scope: CoroutineScope,
) {
    private var retained: PracticeLanguageSwitcher? = null

    fun acquire(
        enabled: Boolean,
        sourceProvider: () -> String,
        onReady: () -> Unit,
    ): PracticeLanguageSwitcher {
        val current = retained
        if (current != null && current.enabled == enabled) {
            current.updateCallbacks(sourceProvider, onReady)
            return current
        }
        return PracticeLanguageSwitcher(
                context = appContext,
                scope = scope,
                enabled = enabled,
                sourceProvider = sourceProvider,
                onReady = onReady,
            )
            .also { retained = it }
    }
}

@Composable
internal fun LanguageDownloadsScreen(
    knownLanguage: String,
    targetLanguage: String,
    immersionMode: ImmersionMode,
    downloads: LanguageDownloads,
    onSelectImmersionMode: (ImmersionMode) -> Unit,
    onSelectKnown: (String) -> Unit,
    onOpenAudioCredits: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    BergamotRuntimeContext.init(context)
    var packTarget by
        rememberSaveable(knownLanguage, targetLanguage) {
            mutableStateOf(
                targetLanguage.takeUnless { it == knownLanguage }
                    ?: if (knownLanguage == "es") "en" else "es"
            )
        }
    Text(
        stringResource(R.string.immersion_mode_title),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
    listOf(
            Triple(
                ImmersionMode.NEW_WORD,
                R.string.immersion_mode_words_short,
                stringResource(R.string.mambo_shallow_detail),
            ),
            Triple(
                ImmersionMode.FULL_MESSAGES,
                R.string.immersion_mode_full,
                stringResource(R.string.mambo_deep_detail_generic),
            ),
        )
        .forEach { (mode, label, detail) ->
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = immersionMode == mode,
                        role = Role.RadioButton,
                        onClick = { onSelectImmersionMode(mode) },
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = immersionMode == mode, onClick = null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    LanguageDownloadsContent(
        knownLanguage,
        packTarget,
        onSelectKnown,
        { chosen -> packTarget = chosen },
        downloads,
        onOpenAudioCredits = onOpenAudioCredits,
    )
}

@Composable
internal fun LanguageDownloadsContent(
    source: String,
    target: String,
    onSource: (String) -> Unit,
    onTarget: (String) -> Unit,
    downloads: LanguageDownloads,
    onOpenAudioCredits: (() -> Unit)? = null,
) {
    val voices = rememberPracticeOptions()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(
            stringResource(R.string.languages_section_yours),
            style = MaterialTheme.typography.headlineMedium,
        )
        LanguageChoice(
            stringResource(R.string.already_speak),
            source,
            translationLanguages,
            !downloads.busy,
            onSource,
        )
        LanguageChoice(
            stringResource(R.string.languages_offline_pack_label),
            target,
            voices.targets(source, target),
            !downloads.busy,
            onTarget,
        )
        if (voices.missingVoice(target))
            Text(stringResource(R.string.voice_download_needed, languageName(target)))
        PairDownloadControls(DownloadPair(source, target), downloads)
        HumanPronunciationSettingsCard(target, onOpenAudioCredits = onOpenAudioCredits)
        NeuralVoiceSettingsCard(target)
        PhotoVisionSettingsCard()
    }
}

@Composable
private fun PairDownloadControls(
    pair: DownloadPair,
    downloads: LanguageDownloads,
    title: String = stringResource(R.string.languages_downloads_title),
) {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val mobileDataDescription = stringResource(R.string.languages_allow_mobile_data)
    val checkingDescription = stringResource(R.string.languages_checking_downloads)
    val operationDescription = downloads.operation?.let { stringResource(it.label) }
    val scope = LocalLanguageDownloadScope.current ?: rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var cellular by rememberSaveable { mutableStateOf(true) }
    var confirmRemoval by rememberSaveable(pair.source, pair.target) { mutableStateOf(false) }
    LaunchedEffect(pair, downloads) { downloads.refresh(pair) }
    DisposableEffect(lifecycle, pair, downloads) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) scope.launch { downloads.refresh(pair) }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (!downloads.busy) downloads.invalidate()
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        if (downloads.ready) Icons.Outlined.CheckCircle
                        else Icons.Outlined.Download,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            title,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            when {
                                downloads.busy -> operationDescription!!
                                downloads.checking -> stringResource(R.string.languages_checking)
                                downloads.ready ->
                                    stringResource(
                                        R.string.languages_ready,
                                        languageName(pair.source),
                                        languageName(pair.target),
                                    )
                                downloads.installed == null ->
                                    stringResource(R.string.languages_status_unavailable)
                                else -> stringResource(R.string.languages_download_explanation)
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (downloads.busy || downloads.checking) {
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth().semantics {
                            contentDescription = operationDescription ?: checkingDescription
                        }
                    )
                } else {
                    if (downloads.installed != null && !downloads.ready) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Switch(
                                checked = cellular,
                                onCheckedChange = { cellular = it },
                                modifier =
                                    Modifier.semantics {
                                        contentDescription = mobileDataDescription
                                    },
                            )
                            Text(stringResource(R.string.languages_allow_mobile_data))
                        }
                        Button(
                            onClick = {
                                NativePronunciationStore.autoDownloadIfNeeded(
                                    context,
                                    pair.target,
                                    allowCellular = cellular,
                                )
                                scope.launch {
                                    NeuralVoiceStore.autoDownloadIfNeeded(
                                        context,
                                        pair.target,
                                        allowCellular = cellular,
                                    )
                                }
                                scope.launch { downloads.download(cellular) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.lookup_download))
                        }
                    }
                    TextButton(onClick = { scope.launch { downloads.refresh(pair) } }) {
                        Text(stringResource(R.string.languages_check_downloads_action))
                    }
                }
                downloads.message?.let {
                    Text(
                        stringResource(it.label),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            stringResource(R.string.languages_offline_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!downloads.installed.isNullOrEmpty())
            TextButton(
                onClick = { confirmRemoval = true },
                enabled = !downloads.busy && !downloads.checking,
            ) {
                Text(
                    stringResource(R.string.languages_remove_downloads_action),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        Text(
            stringResource(R.string.languages_google_attribution),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (confirmRemoval)
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text(stringResource(R.string.languages_remove_confirm_title)) },
            text = { Text(stringResource(R.string.languages_remove_confirm_detail)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemoval = false
                        scope.launch { downloads.remove() }
                    }
                ) {
                    Text(
                        stringResource(R.string.action_remove),
                        color = vipiDestructiveTextColor(),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmRemoval = false },
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                ) {
                    Text(stringResource(R.string.languages_keep_downloads_action))
                }
            },
        )
}

@Stable
internal class PracticeLanguageSwitcher(
    private val context: android.content.Context,
    private val scope: kotlinx.coroutines.CoroutineScope,
    internal val enabled: Boolean,
    private var sourceProvider: () -> String,
    private var onReady: () -> Unit,
) {
    internal fun updateCallbacks(sourceProvider: () -> String, onReady: () -> Unit) {
        this.sourceProvider = sourceProvider
        this.onReady = onReady
    }

    private data class Prompt(val models: List<String>, val offline: Boolean)

    var busy by mutableStateOf(false)
        private set

    var downloadingNames by mutableStateOf<String?>(null)
        private set

    var errorNotice by mutableStateOf<String?>(null)
        private set

    private var prompt by mutableStateOf<Prompt?>(null)
    private var activeJob: Job? = null
    private var lastTargetLanguage: String? = null

    fun switchLanguage(
        target: String,
        messageTexts: List<String> = emptyList(),
        applyChoice: () -> Unit,
    ) {
        applyChoice()
        if (!enabled) return
        lastTargetLanguage = target
        NativePronunciationStore.autoDownloadIfNeeded(context, target, allowCellular = false)
        val source = sourceProvider()
        activeJob?.cancel()
        prompt = null
        errorNotice = null
        activeJob = scope.launch {
            val detected = detectLanguagesForTexts(messageTexts)
            requestModels(setOf(source, target) + detected)
        }
    }

    fun requestModels(languages: Set<String>) {
        if (!enabled) return
        activeJob?.cancel()
        prompt = null
        errorNotice = null
        activeJob = scope.launch {
            try {
                val missing = missingTranslationModels(languages, context)
                if (missing.isEmpty()) {
                    onReady()
                    return@launch
                }
                val network = currentPackNetwork(context)
                if (network.wifi) {
                    download(missing, allowCellular = false)
                } else {
                    prompt = Prompt(missing, offline = !network.connected)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                errorNotice = context.getString(R.string.languages_download_failed)
            }
        }
    }

    private suspend fun download(models: List<String>, allowCellular: Boolean) {
        busy = true
        downloadingNames = models.joinToString(", ") { languageName(it) }
        errorNotice = null
        lastTargetLanguage?.let { target ->
            NativePronunciationStore.autoDownloadIfNeeded(
                context,
                target,
                allowCellular = allowCellular,
            )
        }
        try {
            downloadTranslationModels(models, allowCellular, context)
            onReady()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            errorNotice = context.getString(R.string.languages_download_failed)
        } finally {
            busy = false
            downloadingNames = null
        }
    }

    @Composable
    fun DialogHost() {
        val active = prompt ?: return
        val names = active.models.joinToString(", ") { languageName(it) }
        AlertDialog(
            onDismissRequest = { prompt = null },
            title = { Text(stringResource(R.string.download_languages_prompt_title, names)) },
            text = {
                Text(
                    stringResource(
                        if (active.offline) R.string.download_languages_prompt_offline
                        else R.string.download_languages_prompt_cellular,
                        names,
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        prompt = null
                        if (active.offline) requestModels(active.models.toSet())
                        else
                            activeJob = scope.launch {
                                download(active.models, allowCellular = true)
                            }
                    }
                ) {
                    Text(
                        stringResource(
                            if (active.offline) R.string.try_again else R.string.lookup_download
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { prompt = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
internal fun rememberPracticeLanguageSwitcher(
    source: String,
    enabled: Boolean,
    translation: ConversationTranslation? = null,
): PracticeLanguageSwitcher {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val fallbackScope = rememberCoroutineScope()
    val host = LocalPracticeLanguageSwitcherHost.current
    val downloadScope = LocalLanguageDownloadScope.current ?: fallbackScope
    val currentSource by rememberUpdatedState(source)
    val currentTranslation by rememberUpdatedState(translation)
    val switcher =
        if (host != null) {
            host.acquire(
                enabled = enabled,
                sourceProvider = { currentSource },
                onReady = { currentTranslation?.onModelsDownloaded() },
            )
        } else {
            remember(context, enabled, downloadScope) {
                PracticeLanguageSwitcher(
                    context = context,
                    scope = downloadScope,
                    enabled = enabled,
                    sourceProvider = { currentSource },
                    onReady = { currentTranslation?.onModelsDownloaded() },
                )
            }
        }
    val isDownloading = switcher.busy || switcher.downloadingNames != null
    val allowCellular = LocalAllowCellularGrammarDownloads.current
    val prefetchSource = translation?.source ?: source
    val prefetchTarget = translation?.target
    LaunchedEffect(context, prefetchSource, prefetchTarget, enabled, allowCellular) {
        if (
            enabled &&
                prefetchTarget != null &&
                co.fallsoft.vipi.core.slang.SlangTranslationAugmenter.canonicalSlangLanguage(
                    prefetchSource
                ) !=
                    co.fallsoft.vipi.core.slang.SlangTranslationAugmenter.canonicalSlangLanguage(
                        prefetchTarget
                    )
        ) {
            SlangPackStore.prefetchForPairInBackground(
                source = prefetchSource,
                target = prefetchTarget,
                context = context,
                allowCellular = allowCellular,
            )
            co.fallsoft.vipi.speech.PronunciationPackStore.prefetchBestEffort(
                context = context,
                allowCellular = allowCellular,
            )
        }
    }
    LaunchedEffect(translation, isDownloading) {
        translation?.setDownloadingModels(isDownloading)
    }
    DisposableEffect(translation) {
        onDispose { translation?.setDownloadingModels(false) }
    }
    switcher.DialogHost()
    return switcher
}

@Composable
private fun LanguageChoice(
    label: String,
    selected: String,
    options: List<VipiLanguage>,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            ) {
                Text(languageName(selected), Modifier.weight(1f))
                Icon(Icons.Outlined.ExpandMore, null)
            }
            LanguageChoiceMenu(
                expanded && enabled,
                selected,
                options,
                { expanded = false },
                onSelect,
            )
        }
    }
}

@Composable
internal fun LanguageChoiceMenu(
    expanded: Boolean,
    current: String,
    options: List<VipiLanguage>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    confirmCurrent: Boolean = false,
    label: ((VipiLanguage) -> String)? = null,
) {
    if (expanded) {
        LanguagePickerSheet(
            current = current,
            options = options,
            onDismiss = onDismiss,
            onSelect = onSelect,
            confirmCurrent = confirmCurrent,
            label = label,
        )
    }
}

@Composable
internal fun LanguageChoiceItem(
    language: VipiLanguage,
    current: String?,
    modifier: Modifier = Modifier,
    label: ((VipiLanguage) -> String)? = null,
    onClick: () -> Unit,
) {
    val active = language.code == current
    val view = LocalView.current
    val motionEnabled = rememberVipiMotionEnabled()
    DropdownMenuItem(
        text = {
            Text(
                label?.invoke(language) ?: "${languageName(language.code)} · ${language.localName}"
            )
        },
        modifier = modifier.semantics { selected = active },
        trailingIcon = {
            AnimatedVisibility(
                visible = active,
                enter =
                    scaleIn(VipiMotion.bouncyMicroSpec(motionEnabled), initialScale = 0.6f) +
                        fadeIn(VipiMotion.fadeSpec(motionEnabled)),
                exit =
                    scaleOut(VipiMotion.exitFastSpec(motionEnabled), targetScale = 0.6f) +
                        fadeOut(VipiMotion.fadeSpec(motionEnabled)),
            ) {
                Icon(Icons.Outlined.CheckCircle, null)
            }
        },
        onClick = {
            VipiHaptics.selectionTick(view)
            onClick()
        },
    )
}
