package co.fallsoft.vipi.horizon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.horizon.HorizonBiomeArtwork.drawBiomeBackdrop
import co.fallsoft.vipi.horizon.HorizonBiomeArtwork.drawBiomeGroundPlane
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeThemeResolvedColors

/**
 * Full-bleed illustrated **Home Style** architectural picker (`#35`): every button's entire
 * background renders its matching illustrated Horizon biome backdrop + gouache `drawPackBuilding`
 * silhouette with a high-contrast scrim, crisp title overlay, and active checkmark ring.
 */
@Composable
internal fun MeRhythmHomeStylePicker(
    cfg: MeHorizonRhythmConfig,
    colors: MeThemeResolvedColors,
    onSelectHomeBuilding: (String) -> Unit,
) {
    val homeBuildings = remember { MeRoutinePlacementResolver.availableHomeBuildings() }
    val activeHomeId =
        remember(cfg.homeBuildingId, cfg.primaryPlaceId) {
            MeRoutinePlacementResolver.effectiveHomeBuilding(cfg).first
        }
    val activeBuildingName =
        remember(homeBuildings, activeHomeId) {
            homeBuildings.firstOrNull { it.id == activeHomeId }?.name.orEmpty()
        }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().testTag("me-wizard-step4-home-style-picker"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.me_wizard_rhythm_home_style_label),
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (activeBuildingName.isNotEmpty()) {
                Text(
                    text = activeBuildingName,
                    color = colors.secondaryInk,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(items = homeBuildings, key = { it.id }) { building ->
                val selected = building.id == activeHomeId
                MeHomeStyleMiniatureTile(
                    building = building,
                    selected = selected,
                    colors = colors,
                    onClick = { onSelectHomeBuilding(building.id) },
                )
            }
        }
    }
}

@Composable
private fun MeHomeStyleMiniatureTile(
    building: HorizonPackBuilding,
    selected: Boolean,
    colors: MeThemeResolvedColors,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val artSpec =
        remember(building.id) { VisualHorizonTileCatalog.resolveHomeStyleArtworkSpec(building) }
    val borderColor = if (selected) colors.accentSwatch else Color.White.copy(alpha = 0.24f)

    Surface(
        shape = shape,
        border = BorderStroke(if (selected) 2.5.dp else 1.dp, borderColor),
        shadowElevation = if (selected) 4.dp else 1.dp,
        modifier =
            Modifier.width(136.dp)
                .height(106.dp)
                .defaultMinSize(minWidth = 48.dp, minHeight = 100.dp)
                .clip(shape)
                .clickable(onClick = onClick)
                .semantics { this.selected = selected }
                .testTag("me-home-style-tile-${building.id}"),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val skyTop = if (colors.isDark) Color(0xFF28223A) else Color(artSpec.skyTopArgb)
                val skyHorizon =
                    if (colors.isDark) Color(0xFF47374C) else Color(artSpec.skyHorizonArgb)
                val footY = size.height * 0.72f
                drawRect(
                    brush = Brush.verticalGradient(listOf(skyTop, skyHorizon)),
                    size = Size(size.width, size.height),
                )
                drawBiomeBackdrop(
                    biome = artSpec.biome,
                    groundY = footY,
                    isNight = colors.isDark,
                )
                drawBiomeGroundPlane(
                    biome = artSpec.biome,
                    groundY = footY,
                    curbY = size.height,
                    isNight = colors.isDark,
                )
                drawOval(
                    color = Color.Black.copy(alpha = 0.22f),
                    topLeft = Offset(size.width * 0.16f, footY - 3.dp.toPx()),
                    size = Size(size.width * 0.68f, 6.dp.toPx()),
                )
                drawPackBuilding(
                    building = building,
                    centerX = size.width * 0.5f,
                    baselineY = footY,
                    targetWidth = (size.width * 0.72f).coerceAtMost(84.dp.toPx()),
                    nightGlow = if (selected || colors.isDark) 0.62f else 0.20f,
                )
            }
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.44f to Color.Transparent,
                                1f to Color(0xFF1A1320).copy(alpha = 0.86f),
                            )
                        )
            )
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .padding(7.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(colors.accentSwatch),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Text(
                text = building.name,
                color = Color(0xFFFFFBF5),
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier.align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 9.dp, vertical = 7.dp),
            )
        }
    }
}
