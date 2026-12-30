package co.fallsoft.vipi.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.PronunciationAudioAttribution
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.pronunciation.PronunciationCatalogParser
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackCatalogManifest
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.normalizeAttributionBaseUrl
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class AudioLanguageNoticeGroup(
    val languageCode: String,
    val languageDisplayName: String,
    val speakers: List<PronunciationAudioAttribution>,
)

internal data class AudioLanguageLedgerLink(
    val languageCode: String,
    val languageDisplayName: String,
    val url: String,
)

private data class AudioNoticesLoadedState(
    val attributions: List<PronunciationAudioAttribution>,
    val languageLedgers: List<AudioLanguageLedgerLink>,
)

/**
 * Filters [attributions] by speaker name, formatted/raw corpus, language code/name, or SPDX license
 * and groups matches by language for scalable collapsible rendering.
 */
internal fun filterAndGroupAudioAttributions(
    attributions: List<PronunciationAudioAttribution>,
    query: String,
    languageNameResolver: (String) -> String = { code -> code.uppercase(Locale.ROOT) },
): List<AudioLanguageNoticeGroup> {
    if (attributions.isEmpty()) return emptyList()
    val needle = query.trim().lowercase(Locale.ROOT)
    val grouped = LinkedHashMap<String, MutableList<PronunciationAudioAttribution>>()
    val displayNames = HashMap<String, String>()
    for (item in attributions) {
        val displayLang =
            displayNames.getOrPut(item.language) { languageNameResolver(item.language) }
        if (needle.isNotEmpty()) {
            val corpusLabel =
                NativePronunciationStore.formatPronunciationCorpusSource(
                    item.source,
                    item.license,
                    item.baseUrl,
                )
            val matched =
                item.speakerName.lowercase(Locale.ROOT).contains(needle) ||
                    corpusLabel.lowercase(Locale.ROOT).contains(needle) ||
                    item.source.lowercase(Locale.ROOT).contains(needle) ||
                    item.language.lowercase(Locale.ROOT).contains(needle) ||
                    displayLang.lowercase(Locale.ROOT).contains(needle) ||
                    item.license.spdxLabel.lowercase(Locale.ROOT).contains(needle)
            if (!matched) continue
        }
        grouped.getOrPut(item.language) { ArrayList() }.add(item)
    }
    return grouped.entries
        .map { (code, list) ->
            AudioLanguageNoticeGroup(
                languageCode = code,
                languageDisplayName = displayNames[code] ?: code.uppercase(Locale.ROOT),
                speakers = list,
            )
        }
        .sortedWith(
            compareBy<AudioLanguageNoticeGroup> { it.languageDisplayName.lowercase(Locale.ROOT) }
                .thenBy { it.languageCode }
        )
}

internal fun resolveCatalogNoticeLinks(
    catalog: VpackCatalogManifest?,
    relevantLanguages: Set<String>,
    languageNameResolver: (String) -> String = { code -> code.uppercase(Locale.ROOT) },
): List<AudioLanguageLedgerLink> {
    if (relevantLanguages.isEmpty()) return emptyList()
    if (catalog == null) {
        // Cold-start fallback (F-P2-2): synthesize deterministic per-language notices URLs when
        // cachedCatalog has not been loaded yet so Audio Credits links never disappear.
        val base = PronunciationCatalogParser.DEFAULT_CDN_BASE_URL.trimEnd('/')
        return relevantLanguages
            .asSequence()
            .mapNotNull { lang ->
                val code = PronunciationTextNormalizer.canonicalizeLanguage(lang)
                if (!PronunciationCatalogParser.isSafeLanguageCode(code)) return@mapNotNull null
                val safeUrl =
                    normalizeAttributionBaseUrl("$base/v1/$code/THIRD_PARTY_AUDIO_NOTICES.json")
                if (safeUrl.isEmpty()) return@mapNotNull null
                AudioLanguageLedgerLink(
                    languageCode = code,
                    languageDisplayName = languageNameResolver(code),
                    url = safeUrl,
                )
            }
            .distinctBy { it.languageCode }
            .sortedBy { it.languageDisplayName.lowercase(Locale.ROOT) }
            .toList()
    }
    val base = catalog.cdnBaseUrl.trimEnd('/')
    return relevantLanguages
        .asSequence()
        .mapNotNull { lang ->
            val entry = catalog.entry(lang) ?: return@mapNotNull null
            val noticesPath = entry.notices?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val safeUrl = normalizeAttributionBaseUrl("$base/$noticesPath")
            if (safeUrl.isEmpty()) return@mapNotNull null
            AudioLanguageLedgerLink(
                languageCode = entry.language,
                languageDisplayName = languageNameResolver(entry.language),
                url = safeUrl,
            )
        }
        .distinctBy { it.languageCode }
        .sortedBy { it.languageDisplayName.lowercase(Locale.ROOT) }
        .toList()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AudioNoticesSection(
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val revision = NativePronunciationStore.revision
    var query by remember { mutableStateOf("") }
    var linkError by remember { mutableStateOf<String?>(null) }
    val expandedLanguages = remember { mutableStateMapOf<String, Boolean>() }

    val loaded by
        produceState<AudioNoticesLoadedState?>(null, revision) {
            value =
                withContext(Dispatchers.IO) {
                    val attributions = NativePronunciationStore.collectAudioAttributions(context)
                    val installed = NativePronunciationStore.installedLanguages(context)
                    val allLangs = installed + attributions.map { it.language }
                    val ledgers =
                        resolveCatalogNoticeLinks(
                            catalog = NativePronunciationStore.cachedCatalog(context),
                            relevantLanguages = allLangs,
                            languageNameResolver = ::languageName,
                        )
                    AudioNoticesLoadedState(attributions = attributions, languageLedgers = ledgers)
                }
        }

    val groups =
        remember(loaded?.attributions, query) {
            filterAndGroupAudioAttributions(
                attributions = loaded?.attributions.orEmpty(),
                query = query,
                languageNameResolver = ::languageName,
            )
        }

    fun openSafeUri(rawUrl: String) {
        val safeUrl = normalizeAttributionBaseUrl(rawUrl)
        if (safeUrl.isEmpty()) {
            linkError = context.getString(R.string.settings_page_open_failed)
            return
        }
        linkError = null
        runCatching { uriHandler.openUri(safeUrl) }
            .onFailure { linkError = context.getString(R.string.settings_page_open_failed) }
    }

    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = modifier.testTag("audio-notices-list"),
        state = listState,
        contentPadding =
            PaddingValues(start = 24.dp, top = 24.dp, end = 24.dp, bottom = 24.dp + imeBottom),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header-overview") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().testTag("audio-notices-disclosure"),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    co.fallsoft.vipi.ui.VipiBrandText(
                        stringResource(R.string.pronunciation_audio_notices_overview),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.pronunciation_audio_notices_disclosure),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "header-licenses") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.pronunciation_audio_notices_licenses_heading),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (license in VpackLicense.humanLicenses) {
                        OutlinedButton(
                            onClick = { openSafeUri(license.deedUrl) },
                            modifier =
                                Modifier.heightIn(min = 48.dp)
                                    .testTag("audio-license-deed-${license.spdxLabel}"),
                        ) {
                            Text(license.spdxLabel)
                        }
                    }
                }
            }
        }

        item(key = "header-ledgers") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.pronunciation_audio_notices_ledgers_heading),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(
                    onClick = { openSafeUri(NativePronunciationStore.GLOBAL_AUDIO_NOTICES_URL) },
                    modifier =
                        Modifier.heightIn(min = 48.dp).testTag("audio-notices-global-ledger-link"),
                ) {
                    Text(stringResource(R.string.pronunciation_audio_notices_global_ledger))
                }
                for (ledger in loaded?.languageLedgers.orEmpty()) {
                    TextButton(
                        onClick = { openSafeUri(ledger.url) },
                        modifier =
                            Modifier.heightIn(min = 48.dp)
                                .testTag("audio-notices-lang-ledger-${ledger.languageCode}"),
                    ) {
                        Text(
                            stringResource(
                                R.string.pronunciation_audio_notices_lang_ledger,
                                ledger.languageDisplayName,
                            )
                        )
                    }
                }
            }
        }

        linkError?.let { msg ->
            item(key = "header-error") {
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        item(key = "header-search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = {
                    Text(stringResource(R.string.pronunciation_audio_notices_search_placeholder))
                },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Outlined.Clear,
                                contentDescription =
                                    stringResource(
                                        R.string.pronunciation_audio_notices_clear_search
                                    ),
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("audio-notices-search"),
            )
        }

        if (loaded == null) {
            item(key = "loading") { CircularProgressIndicator() }
        } else if (loaded!!.attributions.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.pronunciation_audio_notices_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (groups.isEmpty()) {
            item(key = "no-matches") {
                Text(
                    stringResource(R.string.pronunciation_audio_notices_no_matches),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val defaultExpandSingleSmall = groups.size == 1 && groups[0].speakers.size <= 50
            for (group in groups) {
                val expanded =
                    query.isNotBlank() ||
                        (expandedLanguages[group.languageCode] ?: defaultExpandSingleSmall)
                item(key = "lang-header-${group.languageCode}") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { expandedLanguages[group.languageCode] = !expanded }
                                .testTag("audio-notices-group-${group.languageCode}"),
                    ) {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            val summary =
                                if (group.speakers.size == 1) {
                                    stringResource(
                                        R.string.pronunciation_audio_notices_group_summary_one,
                                        group.languageDisplayName,
                                    )
                                } else {
                                    stringResource(
                                        R.string.pronunciation_audio_notices_group_summary,
                                        group.languageDisplayName,
                                        group.speakers.size,
                                    )
                                }
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector =
                                    if (expanded) Icons.Outlined.ExpandLess
                                    else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                            )
                        }
                    }
                }
                if (expanded) {
                    items(
                        items = group.speakers,
                        key = { item ->
                            "spk-${item.language}|${item.speakerName}|${item.source}|" +
                                "${item.license.id}|${item.baseUrl}"
                        },
                    ) { item ->
                        AudioSpeakerAttributionRow(item = item, onOpenUrl = ::openSafeUri)
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioSpeakerAttributionRow(
    item: PronunciationAudioAttribution,
    onOpenUrl: (String) -> Unit,
) {
    val corpusLabel =
        NativePronunciationStore.formatPronunciationCorpusSource(
            item.source,
            item.license,
            item.baseUrl,
        )
    val safeUrl = normalizeAttributionBaseUrl(item.baseUrl)
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = item.speakerName,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = corpusLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { onOpenUrl(item.license.deedUrl) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(item.license.spdxLabel)
            }
            if (safeUrl.isNotEmpty()) {
                TextButton(
                    onClick = { onOpenUrl(safeUrl) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.pronunciation_audio_notices_source_link))
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    }
}
