package co.fallsoft.vipi.groups

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.LearningContextPayload
import co.fallsoft.vipi.chat.formatMemberPracticingTag
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.ui.vipiPalette

internal data class GroupLanguageStat(val code: String, val name: String, val count: Int)

internal fun summarizeGroupLanguages(
    contexts: Collection<LearningContextPayload>
): List<GroupLanguageStat> {
    val counts = linkedMapOf<String, Int>()
    for (ctx in contexts) {
        val code = ctx.practice ?: continue
        counts[code] = (counts[code] ?: 0) + 1
    }
    return counts.entries
        .map { (code, count) -> GroupLanguageStat(code, languageName(code), count) }
        .sortedWith(
            compareByDescending<GroupLanguageStat> { it.count }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                .thenBy { it.code }
        )
}

internal fun formatGroupLanguageSummaryLine(stats: List<GroupLanguageStat>): String =
    stats.joinToString(" · ") { stat -> "${stat.count} practicing ${stat.name}" }

internal fun formatGroupLanguageSummaryLine(
    context: Context,
    stats: List<GroupLanguageStat>,
): String =
    stats.joinToString(" · ") { stat ->
        context.getString(R.string.group_languages_pill, stat.count, stat.name)
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupLanguagesSummaryStrip(stats: List<GroupLanguageStat>) {
    if (stats.isEmpty()) return
    val palette = vipiPalette()
    Column(
        Modifier.fillMaxWidth().testTag("group-languages-summary"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.group_languages_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (stat in stats) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.7f)),
                ) {
                    Text(
                        text = stringResource(R.string.group_languages_pill, stat.count, stat.name),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun GroupMemberLanguageTag(payload: LearningContextPayload?, memberId: String) {
    val context = LocalContext.current
    val tagText = formatMemberPracticingTag(context, payload) ?: return
    Text(
        text = tagText,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("group-member-language-$memberId"),
    )
}

@Composable
internal fun GroupLanguageSharingRow(
    globalSharingEnabled: Boolean,
    groupSharingEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val effective = globalSharingEnabled && groupSharingEnabled
    val detail =
        when {
            !globalSharingEnabled ->
                stringResource(R.string.language_bridge_share_global_off_detail)
            groupSharingEnabled -> stringResource(R.string.language_bridge_group_share_on_detail)
            else -> stringResource(R.string.language_bridge_group_share_paused_detail)
        }
    Row(
        Modifier.fillMaxWidth()
            .testTag("group-share-learning-language")
            .toggleable(
                value = effective,
                enabled = globalSharingEnabled,
                role = Role.Switch,
                onValueChange = onToggle,
            )
            .heightIn(min = 52.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.language_bridge_group_share_toggle),
                style = MaterialTheme.typography.bodyLarge,
                color =
                    if (globalSharingEnabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = effective, onCheckedChange = null, enabled = globalSharingEnabled)
    }
}
