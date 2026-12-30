package co.fallsoft.vipi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R

/**
 * Full-screen open-canvas theme & wallpaper studio (zero `ModalBottomSheet` drawer). Lets users
 * pick a full-spectrum theme from a 3-column grid of live mini-chat previews and optionally
 * override their chat wallpaper independently.
 */
@Composable
internal fun ThemeAndWallpaperFullScreen(
    activeThemeId: VipiThemeId,
    activeWallpaper: ConversationWallpaper,
    dark: Boolean,
    appearance: Appearance? = null,
    onSelectAppearance: ((Appearance) -> Unit)? = null,
    onSelectTheme: (VipiThemeId) -> Unit,
    onSelectWallpaper: (ConversationWallpaper) -> Unit,
    onBack: () -> Unit,
    applyStatusBarsPadding: Boolean = true,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val view = LocalView.current
    val palette = remember(activeThemeId, dark) { VipiThemePalettes.resolve(activeThemeId, dark) }
    val scrollState = rememberScrollState()

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(palette.canvas)
                .then(if (applyStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
                .navigationBarsPadding()
                .testTag("theme-wallpaper-fullscreen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal open header
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.separator),
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                VipiHaptics.selectionTick(view)
                                onBack()
                            }
                            .testTag("theme-studio-back"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                            tint = palette.ink,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.me_wizard_step5_title),
                    color = palette.ink,
                    fontFamily = FontFamily.Serif,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
            }

            Column(
                modifier =
                    Modifier.weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text(
                    text = stringResource(R.string.theme_picker_subtitle),
                    color = palette.secondary,
                    fontSize = 14.5.sp,
                    lineHeight = 20.sp,
                )

                if (appearance != null && onSelectAppearance != null) {
                    AppearanceModeSegmentedRow(
                        appearance = appearance,
                        palette = palette,
                        onSelect = { next ->
                            VipiHaptics.selectionTick(view)
                            onSelectAppearance(next)
                        },
                    )
                }

                ThemeMiniPreviewGrid(
                    activeThemeId = activeThemeId,
                    dark = dark,
                    hostPalette = palette,
                    onSelectTheme = { chosen ->
                        VipiHaptics.selectionTick(view)
                        onSelectTheme(chosen)
                    },
                )

                Spacer(Modifier.height(4.dp))

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.wallpaper_picker_title),
                        color = palette.ink,
                        fontFamily = FontFamily.Serif,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(R.string.wallpaper_picker_subtitle),
                        color = palette.secondary,
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                    )
                }

                WallpaperMiniPreviewGrid(
                    activeWallpaper = activeWallpaper,
                    activeThemePalette = palette,
                    onSelectWallpaper = { chosen ->
                        VipiHaptics.selectionTick(view)
                        onSelectWallpaper(chosen)
                    },
                )

                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
internal fun AppearanceModeSegmentedRow(
    appearance: Appearance,
    palette: VipiPalette,
    onSelect: (Appearance) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = palette.subdued,
        border = BorderStroke(1.dp, palette.separator),
        modifier = modifier.fillMaxWidth().testTag("theme-appearance-segmented"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val options =
                listOf(
                    Appearance.SYSTEM to R.string.appearance_system,
                    Appearance.LIGHT to R.string.appearance_light,
                    Appearance.DARK to R.string.appearance_dark,
                )
            for ((option, labelRes) in options) {
                val active = option == appearance
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (active) palette.surface else palette.subdued,
                    border = if (active) BorderStroke(1.dp, palette.separator) else null,
                    modifier =
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(role = Role.RadioButton) { onSelect(option) }
                            .semantics { selected = active },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp),
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            color = if (active) palette.ink else palette.secondary,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * WhatsApp-style **3-column grid of live mini-chat preview tiles** for themes. Each tile renders
 * the real illustrated wallpaper + mini incoming bubble + mini outgoing bubble + waveform dots in
 * that theme's real Light/Dark palette.
 */
@Composable
internal fun ThemeMiniPreviewGrid(
    activeThemeId: VipiThemeId,
    dark: Boolean,
    hostPalette: VipiPalette,
    onSelectTheme: (VipiThemeId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember { VipiThemeId.entries.chunked(3) }
    Column(
        modifier = modifier.fillMaxWidth().testTag("theme-mini-preview-grid"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (row in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (themeId in row) {
                    val previewPalette =
                        remember(themeId, dark) { VipiThemePalettes.resolve(themeId, dark) }
                    val isSelected = themeId == activeThemeId
                    MiniChatPreviewTile(
                        label = stringResource(themeId.titleRes),
                        wallpaper = themeId.defaultWallpaper,
                        previewPalette = previewPalette,
                        hostPalette = hostPalette,
                        isSelected = isSelected,
                        testTag = "theme-tile-${themeId.wireId}",
                        onClick = { onSelectTheme(themeId) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * WhatsApp-style **3-column grid of live mini-chat wallpaper tiles** showing every illustrated
 * wallpaper (including [ConversationWallpaper.PLAIN]) layered behind the user's active theme chat
 * bubbles.
 */
@Composable
internal fun WallpaperMiniPreviewGrid(
    activeWallpaper: ConversationWallpaper,
    activeThemePalette: VipiPalette,
    onSelectWallpaper: (ConversationWallpaper) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember { ConversationWallpaper.entries.chunked(3) }
    Column(
        modifier = modifier.fillMaxWidth().testTag("wallpaper-mini-preview-grid"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (row in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (wallpaper in row) {
                    val isSelected = wallpaper == activeWallpaper
                    MiniChatPreviewTile(
                        label = stringResource(wallpaper.titleRes),
                        wallpaper = wallpaper,
                        previewPalette = activeThemePalette,
                        hostPalette = activeThemePalette,
                        isSelected = isSelected,
                        testTag = "wallpaper-tile-${wallpaper.wireId}",
                        onClick = { onSelectWallpaper(wallpaper) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MiniChatPreviewTile(
    label: String,
    wallpaper: ConversationWallpaper,
    previewPalette: VipiPalette,
    hostPalette: VipiPalette,
    isSelected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(18.dp)
    val outlineColor = if (isSelected) previewPalette.action else hostPalette.separator
    val outlineWidth = if (isSelected) 2.5.dp else 1.dp

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .aspectRatio(0.72f)
                    .clip(tileShape)
                    .border(outlineWidth, outlineColor, tileShape)
                    .clickable(role = Role.RadioButton, onClick = onClick)
                    .semantics { selected = isSelected }
                    .testTag(testTag)
        ) {
            // Real illustrated wallpaper background
            ConversationWallpaperCanvasPreview(
                wallpaper = wallpaper,
                palette = previewPalette,
                modifier = Modifier.fillMaxSize(),
            )

            // Mini header bar tint
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(18.dp)
                        .background(previewPalette.surface.copy(alpha = 0.78f))
                        .align(Alignment.TopCenter)
            ) {
                Box(
                    modifier =
                        Modifier.padding(start = 7.dp)
                            .size(width = 30.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(previewPalette.ink.copy(alpha = 0.35f))
                            .align(Alignment.CenterStart)
                )
            }

            // Mini incoming & outgoing bubbles reflecting exact palette colors + waveform dots
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .align(Alignment.Center)
                        .padding(horizontal = 7.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Mini incoming bubble
                Box(
                    modifier =
                        Modifier.fillMaxWidth(0.74f)
                            .clip(
                                RoundedCornerShape(
                                    topStart = 9.dp,
                                    topEnd = 9.dp,
                                    bottomEnd = 9.dp,
                                    bottomStart = 3.dp,
                                )
                            )
                            .background(previewPalette.incoming)
                            .border(
                                0.6.dp,
                                previewPalette.incomingOutline.copy(alpha = 0.8f),
                                RoundedCornerShape(
                                    topStart = 9.dp,
                                    topEnd = 9.dp,
                                    bottomEnd = 9.dp,
                                    bottomStart = 3.dp,
                                ),
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(
                            Modifier.fillMaxWidth(0.86f)
                                .height(3.5.dp)
                                .clip(CircleShape)
                                .background(previewPalette.ink.copy(alpha = 0.70f))
                        )
                        Box(
                            Modifier.fillMaxWidth(0.55f)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(previewPalette.secondary.copy(alpha = 0.60f))
                        )
                    }
                }

                // Mini outgoing bubble with tiny voice waveform preview
                Box(
                    modifier =
                        Modifier.align(Alignment.End)
                            .fillMaxWidth(0.78f)
                            .clip(
                                RoundedCornerShape(
                                    topStart = 9.dp,
                                    topEnd = 9.dp,
                                    bottomStart = 9.dp,
                                    bottomEnd = 3.dp,
                                )
                            )
                            .background(previewPalette.outgoing)
                            .border(
                                0.6.dp,
                                previewPalette.outgoingOutline.copy(alpha = 0.8f),
                                RoundedCornerShape(
                                    topStart = 9.dp,
                                    topEnd = 9.dp,
                                    bottomStart = 9.dp,
                                    bottomEnd = 3.dp,
                                ),
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            Modifier.size(6.dp)
                                .clip(CircleShape)
                                .background(previewPalette.outgoingWaveformPlayed)
                        )
                        val barHeights = listOf(4.dp, 8.dp, 6.dp, 10.dp, 5.dp, 7.dp, 4.dp)
                        barHeights.forEachIndexed { idx, h ->
                            Box(
                                Modifier.width(2.dp)
                                    .height(h)
                                    .clip(CircleShape)
                                    .background(
                                        if (idx < 4) previewPalette.outgoingWaveformPlayed
                                        else previewPalette.outgoingWaveformUnplayed
                                    )
                            )
                        }
                    }
                }
            }

            // Mini bottom composer pill dot
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier.weight(1f)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(previewPalette.surface.copy(alpha = 0.88f))
                        .border(0.5.dp, previewPalette.separator, CircleShape)
                )
                Box(Modifier.size(9.dp).clip(CircleShape).background(previewPalette.action))
            }

            // Crisp active checkmark badge circle
            if (isSelected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(previewPalette.action)
                            .border(1.5.dp, previewPalette.surface, CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = previewPalette.onAction,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }

        Text(
            text = label,
            color = if (isSelected) hostPalette.ink else hostPalette.secondary,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
