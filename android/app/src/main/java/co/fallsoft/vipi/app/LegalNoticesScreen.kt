package co.fallsoft.vipi.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.ui.VipiBrandText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val CLIENT_SOURCE_URL = "https://github.com/FallSoftCo/vipi-clients/releases"

private data class LicenseEntry(
    val title: String,
    val assets: List<String>,
    val isAudioNotices: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LegalNoticesScreen(initialAudioNotices: Boolean = false, back: () -> Unit) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    var selected by remember { mutableStateOf<LicenseEntry?>(null) }
    var showAudioNotices by remember(initialAudioNotices) { mutableStateOf(initialAudioNotices) }
    val catalogScroll = rememberLazyListState()
    val documentScroll = remember(selected) { LazyListState() }
    val audioScroll = remember(showAudioNotices) { LazyListState() }
    var error by remember { mutableStateOf<String?>(null) }
    val entries by
        produceState<List<LicenseEntry>?>(null, showAudioNotices) {
            if (showAudioNotices && value == null) return@produceState
            if (value != null) return@produceState
            value =
                withContext(Dispatchers.IO) {
                    suspendRunCatching {
                        val audioNoticesEntry =
                            LicenseEntry(
                                title =
                                    context.getString(R.string.pronunciation_audio_notices_title),
                                assets = emptyList(),
                                isAudioNotices = true,
                            )
                        val result =
                            mutableListOf(
                                LicenseEntry(
                                    "Vipi client · AGPL-3.0-only",
                                    listOf("licenses/vipi/NOTICE", "licenses/vipi/LICENSE"),
                                ),
                                audioNoticesEntry,
                            )
                        val upstream =
                            JSONObject(
                                    context.assets
                                        .open("legal/upstream/index.json")
                                        .bufferedReader()
                                        .use { it.readText() }
                                )
                                .getJSONArray("licenses")
                        for (index in 0 until upstream.length()) upstream
                            .getJSONObject(index)
                            .let { row ->
                                result.add(
                                    LicenseEntry(
                                        row.getString("coordinate"),
                                        listOf(row.getString("asset")),
                                    )
                                )
                            }
                        val bundled =
                            JSONObject(
                                    context.assets
                                        .open("legal/third-party/index.json")
                                        .bufferedReader()
                                        .use { it.readText() }
                                )
                                .getJSONArray("packages")
                        val grouped = sortedMapOf<String, MutableSet<String>>()
                        for (index in 0 until bundled.length()) {
                            val row = bundled.getJSONObject(index)
                            val notices = row.getJSONArray("notices")
                            for (notice in 0 until notices.length()) {
                                val item = notices.getJSONObject(notice)
                                if (!item.getString("original_path").endsWith(".json"))
                                    grouped
                                        .getOrPut(row.getString("coordinate")) { linkedSetOf() }
                                        .add(item.getString("asset"))
                            }
                        }
                        result + grouped.map { LicenseEntry(it.key, it.value.toList()) }
                    }
                        .getOrElse {
                            error = context.getString(R.string.licenses_open_failed)
                            emptyList()
                        }
                }
        }
    val paragraphs by
        produceState<List<String>?>(null, selected) {
            value = selected?.let { entry ->
                withContext(Dispatchers.IO) {
                    suspendRunCatching {
                        entry.assets.flatMap { asset ->
                            require(
                                asset.startsWith("legal/") || asset.startsWith("licenses/vipi/")
                            )
                            context.assets
                                .open(asset)
                                .bufferedReader()
                                .use { it.readText() }
                                .split("\n\n")
                                .flatMap { it.chunked(4000) }
                        }
                    }
                        .getOrElse { listOf(context.getString(R.string.licenses_open_failed)) }
                }
            }
        }
    fun goBack() {
        when {
            selected != null -> selected = null
            showAudioNotices && !initialAudioNotices -> showAudioNotices = false
            else -> back()
        }
    }
    BackHandler(enabled = selected != null || (showAudioNotices && !initialAudioNotices)) {
        goBack()
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            showAudioNotices ->
                                stringResource(R.string.pronunciation_audio_notices_title)
                            selected == null -> stringResource(R.string.licenses_title)
                            else -> stringResource(R.string.licenses_section_license)
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = ::goBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            stringResource(R.string.nav_back),
                        )
                    }
                },
            )
        }
    ) { padding ->
        if (showAudioNotices) {
            AudioNoticesSection(
                modifier = Modifier.fillMaxSize().padding(padding),
                listState = audioScroll,
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                state = if (selected == null) catalogScroll else documentScroll,
                contentPadding = PaddingValues(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (selected == null) {
                    item { VipiBrandText(stringResource(R.string.licenses_agpl_summary)) }
                    error?.let { item { Text(it) } }
                    items(entries.orEmpty(), key = { it.title }) { entry ->
                        VipiBrandText(
                            entry.title,
                            Modifier.fillMaxWidth()
                                .clickable {
                                    if (entry.isAudioNotices) showAudioNotices = true
                                    else selected = entry
                                }
                                .padding(vertical = 10.dp),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    if (entries == null) item { CircularProgressIndicator() }
                } else {
                    item { Text(selected!!.title, style = MaterialTheme.typography.titleMedium) }
                    items(paragraphs.orEmpty()) { paragraph ->
                        if (paragraph.trim() == CLIENT_SOURCE_URL) {
                            TextButton(
                                onClick = {
                                    runCatching { uri.openUri(CLIENT_SOURCE_URL) }
                                        .onFailure {
                                            error =
                                                context.getString(
                                                    R.string.settings_page_open_failed
                                                )
                                        }
                                },
                                modifier =
                                    Modifier.heightIn(min = 48.dp)
                                        .testTag("licenses-client-source"),
                            ) {
                                VipiBrandText(
                                    stringResource(R.string.licenses_client_source),
                                    useBrandTint = false,
                                )
                            }
                        } else Text(paragraph, style = MaterialTheme.typography.bodyLarge)
                    }
                    error?.let { item { Text(it) } }
                    if (paragraphs == null) item { CircularProgressIndicator() }
                }
            }
        }
    }
}
