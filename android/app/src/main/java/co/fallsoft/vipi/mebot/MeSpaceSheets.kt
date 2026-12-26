package co.fallsoft.vipi.mebot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R

@Composable
internal fun MeSpaceThemePickerSheetContent(
    activeTheme: MeSpaceAppTheme,
    colors: MeThemeResolvedColors,
    onSelectTheme: (MeSpaceAppTheme) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.me_space_themes_title),
            color = colors.ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.me_space_themes_subtitle),
            color = colors.secondaryInk,
            fontSize = 14.sp,
        )
        for (theme in MeSpaceAppTheme.entries) {
            val preview = theme.resolveColors(sanctuaryDesaturated = false)
            val isSelected = theme == activeTheme
            Surface(
                color = preview.canvas,
                shape = RoundedCornerShape(16.dp),
                border =
                    BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) preview.accentSwatch else preview.separator,
                    ),
                modifier =
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp).clickable {
                        onSelectTheme(theme)
                    },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(theme.titleRes),
                        color = preview.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier.size(width = 64.dp, height = 24.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                preview.horizonSky.skyTop,
                                                preview.horizonSky.skyMid,
                                                preview.horizonSky.skyHorizon,
                                            )
                                        )
                                    )
                                    .border(1.dp, preview.separator, RoundedCornerShape(12.dp))
                        )
                        Box(
                            modifier =
                                Modifier.size(20.dp)
                                    .clip(CircleShape)
                                    .background(preview.accentSwatch)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun MeSpaceDirectorySheetContent(
    colors: MeThemeResolvedColors,
    undoDepth: Int = 0,
    onUndo: () -> Unit = {},
    onReturnToChats: (() -> Unit)? = null,
    onPick: (MeDirectoryDestination) -> Unit,
) {
    val entries =
        listOf(
            MeDirectoryDestination.SETUP_WIZARD to R.string.me_wizard_directory_item,
            MeDirectoryDestination.APP_THEMES to R.string.me_space_themes_title,
            MeDirectoryDestination.MIRROR to R.string.mirror_studio_title,
            MeDirectoryDestination.ALONE_TIME to R.string.me_space_step_alone_time,
            MeDirectoryDestination.ROUTINE_AND_ETIQUETTE to R.string.me_directory_routine,
            MeDirectoryDestination.CUSTOM_SOUNDS to R.string.me_directory_sounds,
            MeDirectoryDestination.LEARNED_PHRASES to R.string.me_directory_memory,
            MeDirectoryDestination.HISTORY_BACKUP to R.string.me_directory_backup,
            MeDirectoryDestination.DELETE_ACCOUNT to R.string.me_directory_delete_account,
        )
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = stringResource(R.string.me_directory_title),
            color = colors.ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        if (undoDepth > 0) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(onClick = onUndo)
                        .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.me_space_undo_count, undoDepth),
                    color = colors.accentSwatch,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    Icons.AutoMirrored.Outlined.Undo,
                    contentDescription = null,
                    tint = colors.accentSwatch,
                    modifier = Modifier.size(18.dp),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = colors.separator.copy(alpha = 0.55f))
        }

        if (onReturnToChats != null) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(onClick = onReturnToChats)
                        .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.me_return_to_chats),
                    color = colors.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    tint = colors.secondaryInk,
                    modifier = Modifier.size(16.dp),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = colors.separator.copy(alpha = 0.55f))
        }

        entries.forEachIndexed { idx, (dest, labelRes) ->
            val isDestructive = dest == MeDirectoryDestination.DELETE_ACCOUNT
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onPick(dest) }
                        .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(labelRes),
                    color = if (isDestructive) colors.accentSwatch else colors.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    tint = colors.secondaryInk,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (idx < entries.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = colors.separator.copy(alpha = 0.45f))
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}
