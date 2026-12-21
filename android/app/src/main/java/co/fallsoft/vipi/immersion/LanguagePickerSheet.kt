package co.fallsoft.vipi.immersion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.text.Normalizer
import java.util.Locale

private val COMBINING_MARKS_REGEX = Regex("\\p{M}+")

internal fun normalizeLanguageSearchText(raw: String): String {
    val nfd = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
    return COMBINING_MARKS_REGEX.replace(nfd, "").lowercase(Locale.ROOT)
}

internal data class PreparedLanguageOption(
    val language: VipiLanguage,
    val primaryText: String,
    val codeUpper: String,
    val localizedKey: String,
    val englishKey: String,
    val nativeKey: String,
    val codeKey: String,
)

internal fun prepareLanguageOptions(
    options: List<VipiLanguage>,
    displayName: (String) -> String = ::languageName,
    label: ((VipiLanguage) -> String)? = null,
): List<PreparedLanguageOption> = options.map { language ->
    val localized = displayName(language.code)
    val primary =
        label?.invoke(language)
            ?: if (localized.equals(language.localName, ignoreCase = true)) {
                localized
            } else {
                "$localized · ${language.localName}"
            }
    PreparedLanguageOption(
        language = language,
        primaryText = primary,
        codeUpper = language.code.uppercase(Locale.ROOT),
        localizedKey = normalizeLanguageSearchText(localized),
        englishKey = normalizeLanguageSearchText(language.name),
        nativeKey = normalizeLanguageSearchText(language.localName),
        codeKey = normalizeLanguageSearchText(language.code),
    )
}

internal fun filterPreparedLanguages(
    prepared: List<PreparedLanguageOption>,
    query: String,
): List<PreparedLanguageOption> {
    val needle = normalizeLanguageSearchText(query)
    if (needle.isEmpty()) return prepared
    data class Ranked(val option: PreparedLanguageOption, val rank: Int)
    return prepared
        .mapNotNull { option ->
            val rank =
                when {
                    option.codeKey == needle ||
                        option.localizedKey == needle ||
                        option.englishKey == needle ||
                        option.nativeKey == needle -> 0
                    option.codeKey.startsWith(needle) ||
                        option.localizedKey.startsWith(needle) ||
                        option.englishKey.startsWith(needle) ||
                        option.nativeKey.startsWith(needle) -> 1
                    option.localizedKey.contains(needle) ||
                        option.englishKey.contains(needle) ||
                        option.nativeKey.contains(needle) ||
                        option.codeKey.contains(needle) -> 2
                    else -> return@mapNotNull null
                }
            Ranked(option, rank)
        }
        .sortedBy { it.rank }
        .map { it.option }
}

/**
 * Pure searchable filter over the 59+ supported languages matching diacritic-folded localized
 * display name, English canonical name, native name, and ISO code (case-insensitive, trimmed).
 * Exact matches rank first, then prefixes, then substrings while keeping list order stable.
 */
internal fun filterLanguages(
    options: List<VipiLanguage>,
    query: String,
    displayName: (String) -> String = ::languageName,
): List<VipiLanguage> =
    filterPreparedLanguages(prepareLanguageOptions(options, displayName), query).map { it.language }

/**
 * Searchable [ModalBottomSheet] language picker replacing long flat dropdown menus across all 59+
 * supported languages. Relies on `ModalBottomSheet`'s built-in window insets (avoiding double IME
 * padding on edge-to-edge devices) and keeps a vertical scroll column so Compose `performScrollTo`
 * stays compatible across existing instrumented journeys.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LanguagePickerSheet(
    current: String,
    options: List<VipiLanguage>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    confirmCurrent: Boolean = false,
    title: String = stringResource(R.string.language_picker_title),
    defaultActionLabel: String? = null,
    defaultActionTag: String? = null,
    onSelectDefault: (() -> Unit)? = null,
    rowTestTag: ((VipiLanguage) -> String)? = null,
    label: ((VipiLanguage) -> String)? = null,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    var query by remember { mutableStateOf("") }
    val prepared = remember(options, label) { prepareLanguageOptions(options, label = label) }
    val filtered = remember(prepared, query) { filterPreparedLanguages(prepared, query) }
    val view = LocalView.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.cancel_action))
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.language_picker_search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.cancel_action),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = vipiTextFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("language-picker-search"),
            )
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
            ) {
                if (defaultActionLabel != null && onSelectDefault != null && query.isBlank()) {
                    TextButton(
                        onClick = {
                            VipiHaptics.selectionTick(view)
                            onDismiss()
                            onSelectDefault()
                        },
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .then(defaultActionTag?.let { Modifier.testTag(it) } ?: Modifier),
                    ) {
                        Text(
                            text = defaultActionLabel,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Start,
                        )
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                }
                if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(R.string.language_picker_empty, query.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier =
                            Modifier.fillMaxWidth().padding(vertical = 24.dp).semantics {
                                liveRegion = LiveRegionMode.Polite
                            },
                    )
                } else {
                    filtered.forEach { option ->
                        val language = option.language
                        val active = language.code == current
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .then(
                                        rowTestTag?.invoke(language)?.let { Modifier.testTag(it) }
                                            ?: Modifier
                                    )
                                    .selectable(selected = active, role = Role.RadioButton) {
                                        VipiHaptics.selectionTick(view)
                                        onDismiss()
                                        if (confirmCurrent || current != language.code) {
                                            onSelect(language.code)
                                        }
                                    }
                                    .semantics { selected = active }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = option.primaryText,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Start,
                            )
                            Text(
                                text = option.codeUpper,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (active) {
                                Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
