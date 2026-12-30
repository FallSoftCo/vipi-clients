package co.fallsoft.vipi.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.horizon.MiniHorizonSceneStrip
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.sounds.CustomSoundGlobalPolicy
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.ThemeMiniPreviewGrid
import co.fallsoft.vipi.ui.VipiThemePalettes

@Composable
internal fun UndergroundFloorHeader(
    floorBadge: String,
    title: String,
    subtitle: String,
    colors: MeThemeResolvedColors,
    ascendLabel: String,
    onAscend: () -> Unit,
    descendLabel: String?,
    onDescend: (() -> Unit)?,
    onBackToChats: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onBackToChats != null) {
                    Surface(
                        shape = CircleShape,
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.separator),
                        modifier =
                            Modifier.size(40.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onBackToChats),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.nav_chats),
                                tint = colors.ink,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = colors.botCardFill,
                    border = BorderStroke(1.dp, colors.separator),
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onAscend),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Outlined.ArrowUpward,
                            null,
                            tint = colors.ink,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            ascendLabel,
                            color = colors.ink,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (descendLabel != null && onDescend != null) {
                Surface(
                    shape = CircleShape,
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.separator),
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onDescend),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            descendLabel,
                            color = colors.secondaryInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                        Icon(
                            Icons.Outlined.ArrowDownward,
                            null,
                            tint = colors.secondaryInk,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                color = colors.ink,
                fontFamily = FontFamily.Serif,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            Surface(
                shape = CircleShape,
                color = colors.accentSwatch.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, colors.accentSwatch.copy(alpha = 0.35f)),
            ) {
                Text(
                    floorBadge,
                    color = colors.accentSwatch,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
        Text(text = subtitle, color = colors.secondaryInk, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

@Composable
internal fun SetYourRoutineHeroCard(
    rhythmLabel: String,
    quietActive: Boolean,
    enabled: Boolean,
    colors: MeThemeResolvedColors,
    onClick: () -> Unit,
) {
    val plumInk = Color(0xFF2B1B24)
    val warmSun = Color(0xFFF6B756)
    val dawnPeach = Color(0xFFF7CEB4)
    val warmApricot = Color(0xFFFCEFE2)
    Surface(
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, colors.separator),
        shadowElevation = 2.dp,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 138.dp)
                .clip(RoundedCornerShape(26.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .testTag("settings-hero-tune-vipi"),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(142.dp)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush =
                        Brush.horizontalGradient(listOf(warmApricot, dawnPeach, Color(0xFF2D3050)))
                )
                drawCircle(
                    warmSun.copy(alpha = 0.35f),
                    54f,
                    Offset(size.width * 0.72f, size.height * 0.34f),
                )
                drawCircle(warmSun, 20f, Offset(size.width * 0.72f, size.height * 0.34f))
                drawCircle(Color(0xFFFFF8EE), 14f, Offset(size.width * 0.88f, size.height * 0.32f))
                drawCircle(Color(0xFF2D3050), 11f, Offset(size.width * 0.895f, size.height * 0.29f))
            }
            Column(
                modifier = Modifier.align(Alignment.CenterStart).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (quietActive) {
                    Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.78f)) {
                        Text(
                            "Quiet hours on",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = plumInk,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.routine_wizard_title),
                    fontFamily = FontFamily.Serif,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = plumInk,
                )
                Text(
                    text = rhythmLabel,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = plumInk.copy(alpha = 0.82f),
                )
            }
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.86f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp).size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = plumInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun UndergroundSoundCard(
    policy: CustomSoundGlobalPolicy,
    enabled: Boolean,
    colors: MeThemeResolvedColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val barHeights = remember { floatArrayOf(0.32f, 0.72f, 0.50f, 0.96f, 0.62f, 0.84f, 0.42f) }
    val policyText =
        when (policy) {
            CustomSoundGlobalPolicy.ALLOW_TRUSTED_FRIENDS -> "Friends enabled"
            CustomSoundGlobalPolicy.ASK_PER_FRIEND -> "Ask first"
            CustomSoundGlobalPolicy.ALWAYS_DEFAULT -> "Default chime"
        }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.separator),
        modifier =
            modifier
                .heightIn(min = 148.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .testTag("settings-bento-sounds"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Custom Sounds",
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    Icons.Outlined.GraphicEq,
                    null,
                    tint = colors.accentSwatch,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                val step = size.width / barHeights.size
                val barW = step * 0.52f
                barHeights.forEachIndexed { idx, frac ->
                    val h = size.height * frac
                    drawRoundRect(
                        color = if (idx % 2 == 0) colors.accentSwatch else Color(0xFFF6B756),
                        topLeft = Offset(idx * step + (step - barW) / 2f, (size.height - h) / 2f),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(policyText, color = colors.secondaryInk, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun UndergroundPlaceCard(
    placeId: String,
    placeName: String,
    buildingName: String,
    colors: MeThemeResolvedColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, colors.separator),
        modifier =
            modifier
                .heightIn(min = 148.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .testTag("settings-bento-place"),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(148.dp)) {
            MiniHorizonSceneStrip(placeId = placeId, modifier = Modifier.fillMaxSize())
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.35f to Color(0xFF1A1320).copy(alpha = 0.25f),
                                1f to Color(0xFF1A1320).copy(alpha = 0.84f),
                            )
                        )
            )
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    "Horizon & Place",
                    color = Color(0xFFFFFBF5).copy(alpha = 0.82f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    placeName,
                    color = Color(0xFFFFFBF5),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildingName,
                    color = Color(0xFFFFFBF5).copy(alpha = 0.84f),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun UndergroundAlertsCard(
    allowed: Boolean,
    previewsOn: Boolean,
    colors: MeThemeResolvedColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val dotColor = if (allowed) Color(0xFF5D9482) else Color(0xFFE08C79)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.separator),
        modifier =
            modifier
                .heightIn(min = 122.dp)
                .clip(RoundedCornerShape(22.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .testTag("settings-bento-notifications"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Notifications",
                    color = colors.ink,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor))
            }
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Outlined.NotificationsActive,
                    null,
                    tint = dotColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    if (allowed) "Active" else "Off",
                    color = colors.ink,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                if (previewsOn) "Previews shown" else "Private lockscreen",
                color = colors.secondaryInk,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun UndergroundLanguagesCard(
    mode: ImmersionMode,
    packCount: Int?,
    colors: MeThemeResolvedColors,
    modifier: Modifier = Modifier,
    onOpenPacks: () -> Unit,
    onFlipLens: () -> Unit,
) {
    val isDeep = mode == ImmersionMode.FULL_MESSAGES
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.separator),
        modifier =
            modifier
                .heightIn(min = 122.dp)
                .clip(RoundedCornerShape(22.dp))
                .clickable(role = Role.Button, onClick = onOpenPacks)
                .testTag("language-settings-link"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Languages",
                    color = colors.ink,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    Icons.Outlined.Translate,
                    null,
                    tint = Color(0xFF5D8AA8),
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = CircleShape,
                color = colors.accentSwatch.copy(alpha = 0.14f),
                modifier = Modifier.clip(CircleShape).clickable(onClick = onFlipLens),
            ) {
                Text(
                    if (isDeep) "Deep" else "Shallow",
                    color = colors.ink,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (packCount == null) "Checking packs…" else "$packCount offline packs",
                color = colors.secondaryInk,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun UndergroundThemeStudioCard(
    activeTheme: MeSpaceAppTheme,
    appearance: Appearance,
    dark: Boolean,
    animateBackground: Boolean,
    colors: MeThemeResolvedColors,
    onSelectTheme: (MeSpaceAppTheme) -> Unit,
    onOpenWallpaperStudio: () -> Unit,
    onOpenAppearance: () -> Unit,
    onToggleMotion: (Boolean) -> Unit,
) {
    val appearanceLabel =
        when (appearance) {
            Appearance.SYSTEM -> R.string.appearance_system
            Appearance.LIGHT -> R.string.appearance_light
            Appearance.DARK -> R.string.appearance_dark
        }
    val hostPalette =
        remember(activeTheme, dark) { VipiThemePalettes.resolve(activeTheme.themeId, dark) }
    UndergroundEditorialCard(
        title = stringResource(R.string.me_wizard_step5_title),
        colors = colors,
    ) {
        Text(
            text = stringResource(R.string.theme_picker_subtitle),
            color = colors.secondaryInk,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        ThemeMiniPreviewGrid(
            activeThemeId = activeTheme.themeId,
            dark = dark,
            hostPalette = hostPalette,
            onSelectTheme = { chosen -> onSelectTheme(MeSpaceAppTheme.fromThemeId(chosen)) },
            modifier = Modifier.padding(vertical = 4.dp),
        )
        Spacer(Modifier.height(6.dp))
        SettingsAction(
            stringResource(R.string.wallpaper_picker_title),
            modifier = Modifier.testTag("settings-customize-wallpaper"),
            value = stringResource(R.string.theme_customize_wallpaper),
        ) {
            onOpenWallpaperStudio()
        }
        SettingsAction(
            stringResource(R.string.settings_theme),
            value = stringResource(appearanceLabel),
        ) {
            onOpenAppearance()
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings-conversation-motion"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(R.string.animate_conversation_background),
                color = colors.ink,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = animateBackground, onCheckedChange = onToggleMotion)
        }
    }
}

@Composable
internal fun UndergroundEditorialCard(
    title: String,
    colors: MeThemeResolvedColors,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            co.fallsoft.vipi.ui.VipiBrandText(
                text = title,
                color = colors.secondaryInk,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 2.dp).semantics { heading() },
            )
            content()
        }
    }
}

@Composable
internal fun UndergroundScrollStepCue(
    label: String,
    isUp: Boolean,
    colors: MeThemeResolvedColors,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = colors.botCardFill,
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth().clip(CircleShape).clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (isUp) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward,
                null,
                tint = colors.secondaryInk,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                color = colors.secondaryInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
