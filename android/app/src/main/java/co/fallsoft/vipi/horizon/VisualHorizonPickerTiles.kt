package co.fallsoft.vipi.horizon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.horizon.HorizonBiomeArtwork.drawBiomeBackdrop
import co.fallsoft.vipi.horizon.HorizonBiomeArtwork.drawBiomeGroundPlane
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter.drawPlaceScene
import co.fallsoft.vipi.mebot.MeThemeResolvedColors

/** Pure JVM-testable visual artwork specification for a selectable Horizon Place tile (`#35`). */
internal data class HorizonTileArtworkSpec(
    val placeId: String,
    val normalizedPlaceId: String,
    val biome: HorizonWorldBiome,
    val hasHandCraftedScene: Boolean,
    val skyTopArgb: Long,
    val skyHorizonArgb: Long,
    val isNightTint: Boolean,
)

/** Pure JVM-testable visual artwork specification for a selectable Home Style tile (`#35`). */
internal data class HorizonHomeTileArtworkSpec(
    val buildingId: String,
    val biome: HorizonWorldBiome,
    val skyTopArgb: Long,
    val skyHorizonArgb: Long,
)

/**
 * Pure catalog mapping every selectable Horizon Place, Home Style, and Vibe button to real
 * illustrated Horizon artwork (`HorizonFlattenedWorldPainter` / `HorizonBiomeArtwork` /
 * `drawPackBuilding`), eliminating plain text picker rows.
 */
internal object VisualHorizonTileCatalog {
    fun resolvePlaceArtworkSpec(
        placeId: String,
        atlas: HorizonGeoBiomeAtlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1,
        sceneStore: HorizonPlaceSceneStore = HorizonPlaceSceneStore.DEFAULT,
    ): HorizonTileArtworkSpec {
        val norm = HorizonFlattenedWorldPainter.normalizePlaceId(placeId)
        val scene = HorizonFlattenedWorldPainter.resolvePlaceScene(placeId, sceneStore)
        val resolvedBiome =
            HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(placeId, atlas)?.baseBiome
                ?: inferBiomeFromPlaceId(norm)
        val (skyTop, skyHorizon, isNight) = skyPaletteForBiome(resolvedBiome, norm)
        return HorizonTileArtworkSpec(
            placeId = placeId,
            normalizedPlaceId = norm.ifEmpty { HorizonFlattenedWorldPainter.DEFAULT_PLACE_ID },
            biome = resolvedBiome,
            hasHandCraftedScene = scene != null,
            skyTopArgb = skyTop,
            skyHorizonArgb = skyHorizon,
            isNightTint = isNight,
        )
    }

    private val HOME_STYLE_BIOME_KEYWORDS: List<Pair<List<String>, HorizonWorldBiome>> =
        listOf(
            listOf("alpine", "chalet", "mountain") to HorizonWorldBiome.ALPINE_MOUNTAIN,
            listOf("coastal", "harbor", "santorini", "yali", "beach") to
                HorizonWorldBiome.COASTAL_HARBOR,
            listOf("riad", "desert", "adobe", "oasis") to HorizonWorldBiome.DESERT_OASIS,
            listOf("barn", "farm", "cottage") to HorizonWorldBiome.RURAL_COUNTRYSIDE,
            listOf("bamboo", "tropical", "treehouse") to
                HorizonWorldBiome.TROPICAL_RAINFOREST_VILLAGE,
            listOf("brownstone", "loft", "apartment", "tower") to
                HorizonWorldBiome.DENSE_METROPOLIS,
            listOf("hanok", "machiya", "mews", "azulejo", "oaxaca", "courtyard", "townhouse") to
                HorizonWorldBiome.HISTORIC_OLD_TOWN,
        )

    fun resolveHomeStyleArtworkSpec(building: HorizonPackBuilding): HorizonHomeTileArtworkSpec {
        val id = building.id.lowercase()
        val biome =
            HOME_STYLE_BIOME_KEYWORDS.firstOrNull { (keys, _) -> keys.any { it in id } }?.second
                ?: HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD
        val (skyTop, skyHorizon, _) = skyPaletteForBiome(biome, id)
        return HorizonHomeTileArtworkSpec(
            buildingId = building.id,
            biome = biome,
            skyTopArgb = skyTop,
            skyHorizonArgb = skyHorizon,
        )
    }

    fun resolveVibeArtworkBiome(vibe: PlaceStudioVibe): Pair<HorizonWorldBiome, Pair<Long, Long>> =
        when (vibe) {
            PlaceStudioVibe.HOME ->
                HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD to (0xFFE8BFA4L to 0xFFFBE9D8L)
            PlaceStudioVibe.CAFE ->
                HorizonWorldBiome.HISTORIC_OLD_TOWN to (0xFFD8A088L to 0xFFF4DEC8L)
            PlaceStudioVibe.WALKING ->
                HorizonWorldBiome.RURAL_COUNTRYSIDE to (0xFF96BED6L to 0xFFEAEAD4L)
            PlaceStudioVibe.STUDIO ->
                HorizonWorldBiome.DENSE_METROPOLIS to (0xFF8C7EA6L to 0xFFF0C29EL)
            PlaceStudioVibe.TRAVELING ->
                HorizonWorldBiome.COASTAL_HARBOR to (0xFF5D94B8L to 0xFFDDEEF4L)
        }

    fun allCatalogEntriesHaveArtwork(
        places: List<HorizonResolvedPlaceBiome>,
        homeBuildings: List<HorizonPackBuilding>,
    ): Boolean {
        if (places.isEmpty() || homeBuildings.isEmpty()) return false
        val placesOk = places.all { place ->
            val spec = resolvePlaceArtworkSpec(place.id)
            spec.normalizedPlaceId.isNotEmpty() && spec.skyTopArgb != 0L
        }
        val homesOk = homeBuildings.all { building ->
            val spec = resolveHomeStyleArtworkSpec(building)
            spec.buildingId.isNotEmpty() && spec.skyTopArgb != 0L
        }
        return placesOk && homesOk
    }

    private fun inferBiomeFromPlaceId(norm: String): HorizonWorldBiome =
        when {
            norm.contains("lauterbrunnen") || norm.contains("alps") || norm.contains("denver") ->
                HorizonWorldBiome.ALPINE_MOUNTAIN
            norm.contains("sydney") ||
                norm.contains("honolulu") ||
                norm.contains("miami") ||
                norm.contains("santa_monica") ||
                norm.contains("venice") -> HorizonWorldBiome.COASTAL_HARBOR
            norm.contains("marrakech") || norm.contains("oasis") -> HorizonWorldBiome.DESERT_OASIS
            norm.contains("napa") || norm.contains("country") -> HorizonWorldBiome.RURAL_COUNTRYSIDE
            norm.contains("kyoto") || norm.contains("lisbon") || norm.contains("roma_norte") ->
                HorizonWorldBiome.HISTORIC_OLD_TOWN
            norm.contains("manhattan") ||
                norm.contains("midtown") ||
                norm.contains("soho") ||
                norm.contains("chicago") -> HorizonWorldBiome.DENSE_METROPOLIS
            else -> HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD
        }

    private fun skyPaletteForBiome(
        biome: HorizonWorldBiome,
        seedKey: String,
    ): Triple<Long, Long, Boolean> {
        val warmVariant = Math.floorMod(seedKey.hashCode(), 3)
        return when (biome) {
            HorizonWorldBiome.ALPINE_MOUNTAIN -> Triple(0xFF7CA4CCL, 0xFFEAF2FAL, false)
            HorizonWorldBiome.COASTAL_HARBOR ->
                if (warmVariant == 0) Triple(0xFF6DA6C9L, 0xFFF4E0C8L, false)
                else Triple(0xFF5694B8L, 0xFFD9EEF2L, false)
            HorizonWorldBiome.DESERT_OASIS -> Triple(0xFFD68D6BL, 0xFFF7D7B2L, false)
            HorizonWorldBiome.RURAL_COUNTRYSIDE -> Triple(0xFF9AC0D2L, 0xFFF5EBD2L, false)
            HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD ->
                if (warmVariant == 1) Triple(0xFFBFA6C4L, 0xFFF8DCC4L, false)
                else Triple(0xFF9DBBD4L, 0xFFF5E8D6L, false)
            HorizonWorldBiome.HISTORIC_OLD_TOWN -> Triple(0xFFC9917EL, 0xFFF6DEC8L, false)
            HorizonWorldBiome.DENSE_METROPOLIS ->
                if (warmVariant == 2) Triple(0xFF3E4568L, 0xFFE09F84L, true)
                else Triple(0xFF788CAAL, 0xFFF0D4C0L, false)
            HorizonWorldBiome.TROPICAL_RAINFOREST_VILLAGE -> Triple(0xFF528C84L, 0xFFCFE6D4L, false)
        }
    }
}

/**
 * Full-bleed illustrated Horizon Place button (`#35`): the ENTIRE button background renders that
 * place's real illustrated scene (`HorizonFlattenedWorldPainter.drawPlaceScene`) or biome backdrop
 * (`HorizonBiomeArtwork`), topped with a high-contrast scrim, crisp label, and active ring.
 */
@Composable
internal fun VisualHorizonPlaceTile(
    place: HorizonResolvedPlaceBiome,
    isSelected: Boolean,
    hasChildren: Boolean,
    colors: MeThemeResolvedColors,
    modifier: Modifier = Modifier,
    height: Dp = 108.dp,
    onClick: () -> Unit,
) {
    val artSpec = remember(place.id) { VisualHorizonTileCatalog.resolvePlaceArtworkSpec(place.id) }
    val scene = remember(place.id) { HorizonFlattenedWorldPainter.resolvePlaceScene(place.id) }
    val shape = RoundedCornerShape(20.dp)
    val accent = if (isSelected) colors.accentSwatch else Color.White.copy(alpha = 0.24f)

    Surface(
        shape = shape,
        border = BorderStroke(if (isSelected) 2.5.dp else 1.dp, accent),
        shadowElevation = if (isSelected) 4.dp else 1.dp,
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .defaultMinSize(minHeight = 96.dp)
                .clip(shape)
                .clickable(onClick = onClick)
                .semantics { selected = isSelected }
                .testTag("visual-horizon-place-tile-${place.id}"),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val skyTop = Color(artSpec.skyTopArgb)
                val skyHorizon = Color(artSpec.skyHorizonArgb)
                val groundY = size.height * 0.72f
                drawRect(
                    brush = Brush.verticalGradient(listOf(skyTop, skyHorizon)),
                    size = Size(size.width, size.height),
                )
                if (scene != null) {
                    drawPlaceScene(
                        scene = scene,
                        nightGlow = if (artSpec.isNightTint) 0.55f else 0.16f,
                        opacity = 1f,
                    )
                } else {
                    drawCircle(
                        color = Color(0xFFFFE09AL).copy(alpha = 0.72f),
                        radius = size.minDimension * 0.18f,
                        center = Offset(size.width * 0.78f, size.height * 0.28f),
                    )
                    drawBiomeBackdrop(
                        biome = artSpec.biome,
                        groundY = groundY,
                        isNight = artSpec.isNightTint,
                    )
                    drawBiomeGroundPlane(
                        biome = artSpec.biome,
                        groundY = groundY,
                        curbY = size.height,
                        isNight = artSpec.isNightTint,
                    )
                }
            }
            // High-contrast bottom scrim guarantees readable text over any horizon brightness
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.34f to Color.Transparent,
                                0.62f to Color(0xFF1A1320).copy(alpha = 0.44f),
                                1f to Color(0xFF1A1320).copy(alpha = 0.90f),
                            )
                        )
            )
            // Corner active checkmark or drill-in chevron with high-contrast backdrop and border
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.88f), CircleShape)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) colors.accentSwatch else Color.Transparent),
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                } else if (hasChildren) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = place.name,
                    color = Color(0xFFFFFBF5),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        place.breadcrumb.dropLast(1).lastOrNull()
                            ?: place.breadcrumb.joinToString(" · "),
                    color = Color(0xFFFFFBF5).copy(alpha = 0.84f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Full-bleed illustrated horizon backdrop used inside [PlaceAndRitualsStudioSheet] vibe tiles so
 * every vibe button carries an atmospheric illustrated landscape behind its crisp label.
 */
@Composable
internal fun VisualHorizonVibeBackdrop(
    vibe: PlaceStudioVibe,
    modifier: Modifier = Modifier,
) {
    val (biome, skyPair) = remember(vibe) { VisualHorizonTileCatalog.resolveVibeArtworkBiome(vibe) }
    Canvas(modifier = modifier) {
        val groundY = size.height * 0.70f
        drawRect(
            brush = Brush.verticalGradient(listOf(Color(skyPair.first), Color(skyPair.second))),
            size = Size(size.width, size.height),
        )
        drawCircle(
            color = Color(0xFFFFE4A8L).copy(alpha = 0.65f),
            radius = size.minDimension * 0.16f,
            center = Offset(size.width * 0.76f, size.height * 0.28f),
        )
        drawBiomeBackdrop(biome = biome, groundY = groundY, isNight = false)
        drawBiomeGroundPlane(biome = biome, groundY = groundY, curbY = size.height, isNight = false)
        drawRect(
            brush =
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.30f to Color(0xFF1A1320).copy(alpha = 0.28f),
                    1f to Color(0xFF1A1320).copy(alpha = 0.80f),
                )
        )
    }
}

/** Compact illustrated preview row used inside Floor `-2` Routine & Sounds studio cards. */
@Composable
internal fun MiniHorizonSceneStrip(
    placeId: String,
    modifier: Modifier = Modifier,
) {
    val artSpec = remember(placeId) { VisualHorizonTileCatalog.resolvePlaceArtworkSpec(placeId) }
    val scene = remember(placeId) { HorizonFlattenedWorldPainter.resolvePlaceScene(placeId) }
    Canvas(modifier = modifier) {
        val groundY = size.height * 0.72f
        drawRect(
            brush =
                Brush.verticalGradient(
                    listOf(Color(artSpec.skyTopArgb), Color(artSpec.skyHorizonArgb))
                ),
            size = size,
        )
        if (scene != null) {
            drawPlaceScene(scene = scene, nightGlow = 0.20f, opacity = 1f)
        } else {
            drawBiomeBackdrop(artSpec.biome, groundY, artSpec.isNightTint)
            drawBiomeGroundPlane(artSpec.biome, groundY, size.height, artSpec.isNightTint)
        }
    }
}
