package co.fallsoft.vipi.mebot

import androidx.annotation.StringRes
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

private data class DirectoryBentoTileSpec(
    val destination: MeDirectoryDestination,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val accent: Color,
)

@Composable
internal fun MeSpaceDirectorySheetContent(
    colors: MeThemeResolvedColors,
    undoDepth: Int = 0,
    onUndo: () -> Unit = {},
    onReturnToChats: (() -> Unit)? = null,
    onPick: (MeDirectoryDestination) -> Unit,
) {
    val studioTiles =
        listOf(
            DirectoryBentoTileSpec(
                destination = MeDirectoryDestination.SETUP_WIZARD,
                labelRes = R.string.me_wizard_directory_item,
                icon = Icons.Outlined.AutoAwesome,
                accent = Color(0xFFF6B756),
            ),
            DirectoryBentoTileSpec(
                destination = MeDirectoryDestination.APP_THEMES,
                labelRes = R.string.me_space_themes_title,
                icon = Icons.Outlined.Palette,
                accent = Color(0xFFE08C79),
            ),
            DirectoryBentoTileSpec(
                destination = MeDirectoryDestination.MIRROR,
                labelRes = R.string.mirror_studio_title,
                icon = Icons.Outlined.Face,
                accent = Color(0xFF7FA8C9),
            ),
            DirectoryBentoTileSpec(
                destination = MeDirectoryDestination.ALONE_TIME,
                labelRes = R.string.me_space_step_alone_time,
                icon = Icons.Outlined.SelfImprovement,
                accent = Color(0xFF6B9C88),
            ),
            DirectoryBentoTileSpec(
                destination = MeDirectoryDestination.ROUTINE_AND_ETIQUETTE,
                labelRes = R.string.me_directory_routine,
                icon = Icons.Outlined.Bedtime,
                accent = Color(0xFF8B7DB8),
            ),
            DirectoryBentoTileSpec(
                destination = MeDirectoryDestination.CUSTOM_SOUNDS,
                labelRes = R.string.me_directory_sounds,
                icon = Icons.Outlined.GraphicEq,
                accent = Color(0xFFD9725B),
            ),
            DirectoryBentoTileSpec(
                destination = MeDirectoryDestination.LEARNED_PHRASES,
                labelRes = R.string.me_directory_memory,
                icon = Icons.Outlined.Book,
                accent = Color(0xFF5D8AA8),
            ),
            DirectoryBentoTileSpec(
                destination = MeDirectoryDestination.HISTORY_BACKUP,
                labelRes = R.string.me_directory_backup,
                icon = Icons.Outlined.Backup,
                accent = Color(0xFF7C8F6E),
            ),
        )

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .testTag("me-directory-bento-sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.me_directory_title),
                color = colors.ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            if (undoDepth > 0) {
                Surface(
                    shape = CircleShape,
                    color = colors.accentSwatch.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, colors.accentSwatch.copy(alpha = 0.35f)),
                    modifier =
                        Modifier.clickable(role = Role.Button, onClick = onUndo)
                            .testTag("me-directory-undo"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = null,
                            tint = colors.accentSwatch,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.me_space_undo_count, undoDepth),
                            color = colors.accentSwatch,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        if (onReturnToChats != null) {
            Surface(
                color = colors.botCardFill,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, colors.separator),
                modifier =
                    Modifier.fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Button, onClick = onReturnToChats)
                        .testTag("me-directory-return-chats"),
            ) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.me_return_to_chats),
                        color = colors.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = colors.secondaryInk,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // 2-Column Tactile Bento Grid
        studioTiles.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { spec ->
                    DirectoryBentoTile(
                        spec = spec,
                        colors = colors,
                        modifier = Modifier.weight(1f),
                        onClick = { onPick(spec.destination) },
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        // Calm destructive vault capsule tucked safely at the bottom
        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.separator.copy(alpha = 0.75f)),
            modifier =
                Modifier.fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(role = Role.Button) {
                        onPick(MeDirectoryDestination.DELETE_ACCOUNT)
                    }
                    .testTag("me-directory-delete-account"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = colors.accentSwatch,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.me_directory_delete_account),
                        color = colors.accentSwatch,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = null,
                    tint = colors.secondaryInk,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun DirectoryBentoTile(
    spec: DirectoryBentoTileSpec,
    colors: MeThemeResolvedColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, colors.separator),
        modifier =
            modifier
                .defaultMinSize(minHeight = 96.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .testTag("me-directory-tile-${spec.destination.wire}"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier =
                    Modifier.size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(spec.accent.copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    spec.icon,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(spec.labelRes),
                color = colors.ink,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 18.sp,
            )
        }
    }
}
