package co.fallsoft.vipi.horizon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeThemeResolvedColors

/**
 * Calm horizontal visual **Home Style** architectural picker inside `"Me"` Beat 4 (`Your Rhythm`).
 * Dynamically lists all `category == "home"` styles from `buildings-pack-v1.json.gz` (plus
 * residential regional fallbacks) as live miniature gouache building tiles.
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
    val shape = RoundedCornerShape(18.dp)
    Surface(
        color = if (selected) colors.accentSwatch.copy(alpha = 0.14f) else colors.surface,
        shape = shape,
        border =
            BorderStroke(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) colors.accentSwatch else colors.separator,
            ),
        modifier =
            Modifier.width(114.dp)
                .defaultMinSize(minWidth = 48.dp, minHeight = 104.dp)
                .clip(shape)
                .clickable(onClick = onClick)
                .testTag("me-home-style-tile-${building.id}"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
        ) {
            Canvas(
                modifier =
                    Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(12.dp))
            ) {
                val skyTop =
                    if (colors.isDark) Color(0xFF28223A) else Color(0xFFF6E7D6)
                val skyHorizon =
                    if (colors.isDark) Color(0xFF47374C) else Color(0xFFFCEFE2)
                val groundCol =
                    if (colors.isDark) Color(0xFF332A34) else Color(0xFFD9C7B4)
                val footY = size.height * 0.86f
                drawRect(
                    brush = Brush.verticalGradient(listOf(skyTop, skyHorizon), 0f, footY),
                    size = Size(size.width, footY),
                )
                drawRect(
                    color = groundCol,
                    topLeft = Offset(0f, footY),
                    size = Size(size.width, size.height - footY),
                )
                drawOval(
                    color = Color.Black.copy(alpha = 0.18f),
                    topLeft = Offset(size.width * 0.18f, footY - 3.dp.toPx()),
                    size = Size(size.width * 0.64f, 6.dp.toPx()),
                )
                drawPackBuilding(
                    building = building,
                    centerX = size.width * 0.5f,
                    baselineY = footY,
                    targetWidth = (size.width * 0.78f).coerceAtMost(74.dp.toPx()),
                    nightGlow = if (selected || colors.isDark) 0.58f else 0.18f,
                )
            }
            Text(
                text = building.name,
                color = if (selected) colors.ink else colors.secondaryInk,
                fontSize = 11.sp,
                lineHeight = 13.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
