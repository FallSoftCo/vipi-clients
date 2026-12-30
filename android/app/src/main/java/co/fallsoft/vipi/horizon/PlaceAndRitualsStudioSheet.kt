package co.fallsoft.vipi.horizon

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mebot.MeCommuteMode
import co.fallsoft.vipi.mebot.MeDaytimeAnchor
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeMorningVibe
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.ui.VipiHaptics
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Current Place / Vibe tiles inside [PlaceAndRitualsStudioSheet] and the top-left Place Pill. */
enum class PlaceStudioVibe(
    val wireId: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    HOME("home", R.string.place_vibe_home, Icons.Outlined.Home),
    CAFE("cafe", R.string.place_vibe_cafe, Icons.Outlined.LocalCafe),
    WALKING("walking", R.string.place_vibe_walking, Icons.Outlined.DirectionsWalk),
    STUDIO("studio", R.string.place_vibe_studio, Icons.Outlined.Palette),
    TRAVELING("traveling", R.string.place_vibe_traveling, Icons.Outlined.Flight);

    fun applyTo(config: MeHorizonRhythmConfig): MeHorizonRhythmConfig =
        when (this) {
            HOME ->
                config.copy(
                    morningVibe = MeMorningVibe.HOME,
                    daytimeAnchor = MeDaytimeAnchor.WORK_FROM_HOME,
                    commuteMode = MeCommuteMode.NONE,
                )
            CAFE ->
                config.copy(
                    morningVibe = MeMorningVibe.COFFEE_RUN,
                    daytimeAnchor = MeDaytimeAnchor.CAFE,
                    commuteMode = MeCommuteMode.WALK,
                )
            WALKING ->
                config.copy(
                    morningVibe = MeMorningVibe.MORNING_WALK,
                    daytimeAnchor = MeDaytimeAnchor.OUTDOORS,
                    commuteMode = MeCommuteMode.WALK,
                )
            STUDIO ->
                config.copy(
                    morningVibe = MeMorningVibe.COFFEE_RUN,
                    daytimeAnchor = MeDaytimeAnchor.STUDIO_WORKSHOP,
                    commuteMode = MeCommuteMode.BIKE,
                )
            TRAVELING ->
                config.copy(
                    morningVibe = MeMorningVibe.MORNING_WALK,
                    daytimeAnchor = MeDaytimeAnchor.OFFICE,
                    commuteMode = MeCommuteMode.TRAIN_SUBWAY,
                )
        }

    companion object {
        fun fromConfig(config: MeHorizonRhythmConfig): PlaceStudioVibe =
            when {
                config.commuteMode == MeCommuteMode.TRAIN_SUBWAY ||
                    config.commuteMode == MeCommuteMode.DRIVE -> TRAVELING
                config.daytimeAnchor == MeDaytimeAnchor.CAFE -> CAFE
                config.daytimeAnchor == MeDaytimeAnchor.OUTDOORS ||
                    config.morningVibe == MeMorningVibe.MORNING_WALK -> WALKING
                config.daytimeAnchor == MeDaytimeAnchor.WORK_FROM_HOME ||
                    config.morningVibe == MeMorningVibe.HOME -> HOME
                else -> STUDIO
            }
    }
}

/**
 * Full-screen open-canvas Studio opened from the top-left live **Place / Sky Pill** (zero drawer
 * wrapper).
 *
 * Includes:
 * 1. Large `232dp` Live Mini-Horizon Preview updating immediately on every selection.
 * 2. Illustrated Visual Horizon Place carousel ([VisualHorizonPlaceTile]).
 * 3. Full-bleed illustrated Home Style Carousel ([MeRhythmHomeStylePicker]).
 * 4. Illustrated Current Place / Vibe Tiles (`Home`, `Cafe`, `Walking`, `Studio`, `Traveling`).
 * 5. Interactive Dawn Sun & Evening Moon Ritual Arc + `"Open Sun/Moon Ritual"` button anchored in
 *    the comfortable lower thumb zone.
 */
@Composable
internal fun PlaceAndRitualsStudioSheet(
    meStore: MeSpaceStore,
    selfMirrorIdentity: MirrorIdentityDescriptor?,
    activeRitualWindow: Boolean,
    isNightRitual: Boolean,
    onRoutineScheduleChanged: (wakeMinuteOfDay: Int, sleepStartMinute: Int) -> Unit,
    onOpenRitual: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cfg = meStore.horizonRhythm
    val colors = remember(meStore.activeTheme) { meStore.activeTheme.resolveColors(false) }
    val view = LocalView.current
    val now = LocalTime.now()
    val today = LocalDate.now()
    val minuteOfDay = now.hour * 60 + now.minute
    val selfRoutine =
        remember(cfg, today, minuteOfDay, meStore.activeDailyOverride) {
            MeRoutinePlacementResolver.resolve(
                config = cfg,
                dayOfWeekIso1To7 = today.dayOfWeek.value,
                localMinuteOfDay = minuteOfDay,
                nowMs = System.currentTimeMillis(),
                activeOverride = meStore.activeDailyOverride,
            )
        }
    val activeVibe = remember(cfg) { PlaceStudioVibe.fromConfig(cfg) }
    val featuredPlaces = remember {
        MeRoutinePlacementResolver.browsePlaces(
            atlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1,
            query = "",
            parentId = null,
            limit = 10,
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect(isDarkHeader = colors.isDark)
        Surface(
            color = colors.canvas,
            contentColor = colors.ink,
            modifier = Modifier.fillMaxSize().testTag("place-rituals-studio-sheet"),
        ) {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.place_studio_title),
                            fontFamily = FontFamily.Serif,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.ink,
                        )
                        Text(
                            text = meStore.effectiveHorizonPlaceDisplayName(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.secondaryInk,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cancel_action),
                            tint = colors.ink,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier =
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 1. Large 232dp Live Horizon Preview
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        border = BorderStroke(1.dp, colors.separator),
                        modifier =
                            Modifier.fillMaxWidth().height(232.dp).clip(RoundedCornerShape(26.dp)),
                    ) {
                        LivingHorizonCanvas(
                            state =
                                LivingHorizonUiState(
                                    expandFraction = 0.72f,
                                    fullFillHeightDp = 232f,
                                    fixedHeightPt = 232f,
                                    localMinuteOfDay = minuteOfDay,
                                    activeRitualWindow = activeRitualWindow,
                                    placeId = selfRoutine.neighborhoodId,
                                    selfActiveBuildingId = selfRoutine.buildingId,
                                    selfMirrorIdentity = selfMirrorIdentity,
                                    forceStudioPlaceScene = true,
                                    enableWrapAroundPan = false,
                                    sessionSeed = today.toEpochDay(),
                                ),
                            actions = LivingHorizonActions(onLampTapped = onOpenRitual),
                            forcePauseAmbient = false,
                        )
                    }

                    // 2. Visual Horizon Place Carousel (every button IS its illustrated horizon)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier.fillMaxWidth().testTag("place-studio-horizon-row"),
                    ) {
                        items(featuredPlaces, key = { it.id }) { place ->
                            VisualHorizonPlaceTile(
                                place = place,
                                isSelected = cfg.primaryPlaceId == place.id,
                                hasChildren = false,
                                colors = colors,
                                height = 100.dp,
                                modifier = Modifier.width(156.dp),
                                onClick = {
                                    VipiHaptics.selectionTick(view)
                                    meStore.updateHorizonRhythm(cfg.copy(primaryPlaceId = place.id))
                                },
                            )
                        }
                    }

                    // 3. Full-bleed illustrated Home Style Carousel
                    MeRhythmHomeStylePicker(
                        cfg = cfg,
                        colors = colors,
                        onSelectHomeBuilding = { buildingId ->
                            VipiHaptics.selectionTick(view)
                            meStore.updateHorizonRhythm(cfg.copy(homeBuildingId = buildingId))
                        },
                    )

                    // 4. Illustrated Current Place / Vibe Tiles
                    PlaceVibeTileStrip(
                        activeVibe = activeVibe,
                        colors = colors,
                        onSelectVibe = { vibe ->
                            VipiHaptics.selectionTick(view)
                            meStore.updateHorizonRhythm(vibe.applyTo(cfg))
                        },
                    )

                    // 5. Interactive Sun & Moon Ritual Arc
                    SunMoonRitualArcCard(
                        wakeMinute = cfg.wakeMinuteOfDay,
                        sleepMinute = cfg.sleepStartMinute,
                        isNightRitual = isNightRitual,
                        colors = colors,
                        onAdjustWake = { delta ->
                            val nextWake = (cfg.wakeMinuteOfDay + delta).coerceIn(240, 660)
                            VipiHaptics.selectionTick(view)
                            meStore.updateHorizonRhythm(cfg.copy(wakeMinuteOfDay = nextWake))
                            onRoutineScheduleChanged(nextWake, cfg.sleepStartMinute)
                        },
                        onAdjustSleep = { delta ->
                            val nextSleep = (cfg.sleepStartMinute + delta).coerceIn(1140, 1410)
                            VipiHaptics.selectionTick(view)
                            meStore.updateHorizonRhythm(cfg.copy(sleepStartMinute = nextSleep))
                            onRoutineScheduleChanged(cfg.wakeMinuteOfDay, nextSleep)
                        },
                        onOpenRitual = {
                            VipiHaptics.selectionTick(view)
                            onOpenRitual()
                        },
                    )
                    Spacer(Modifier.height(14.dp))
                }
            }
        }
    }
}

@Composable
private fun PlaceVibeTileStrip(
    activeVibe: PlaceStudioVibe,
    colors: MeThemeResolvedColors,
    onSelectVibe: (PlaceStudioVibe) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.place_studio_vibe_section),
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier.fillMaxWidth().testTag("place-studio-vibe-row"),
        ) {
            items(PlaceStudioVibe.entries, key = { it.wireId }) { vibe ->
                val selected = vibe == activeVibe
                val shape = RoundedCornerShape(18.dp)
                Surface(
                    shape = shape,
                    border =
                        BorderStroke(
                            width = if (selected) 2.5.dp else 1.dp,
                            color =
                                if (selected) colors.accentSwatch
                                else Color.White.copy(alpha = 0.24f),
                        ),
                    modifier =
                        Modifier.width(104.dp)
                            .height(82.dp)
                            .clip(shape)
                            .clickable { onSelectVibe(vibe) }
                            .testTag("place-vibe-tile-${vibe.wireId}"),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        VisualHorizonVibeBackdrop(
                            vibe = vibe,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Column(
                            modifier = Modifier.align(Alignment.Center).padding(horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = vibe.icon,
                                contentDescription = null,
                                tint = Color(0xFFFFFBF5),
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = stringResource(vibe.labelRes),
                                color = Color(0xFFFFFBF5),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SunMoonRitualArcCard(
    wakeMinute: Int,
    sleepMinute: Int,
    isNightRitual: Boolean,
    colors: MeThemeResolvedColors,
    onAdjustWake: (Int) -> Unit,
    onAdjustSleep: (Int) -> Unit,
    onOpenRitual: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth().testTag("place-studio-ritual-arc-card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.place_studio_ritual_arc_title),
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            RitualArcVisualization(
                wakeMinute = wakeMinute,
                sleepMinute = sleepMinute,
                colors = colors,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RitualTimeStepper(
                    icon = Icons.Outlined.WbSunny,
                    label = stringResource(R.string.place_studio_dawn_label),
                    clock = formatMinuteClock(wakeMinute),
                    tint = Color(0xFFD97C36L),
                    colors = colors,
                    onMinus = { onAdjustWake(-30) },
                    onPlus = { onAdjustWake(30) },
                    modifier = Modifier.weight(1f),
                )
                RitualTimeStepper(
                    icon = Icons.Outlined.NightsStay,
                    label = stringResource(R.string.place_studio_moon_label),
                    clock = formatMinuteClock(sleepMinute),
                    tint = Color(0xFF8B73C7L),
                    colors = colors,
                    onMinus = { onAdjustSleep(-30) },
                    onPlus = { onAdjustSleep(30) },
                    modifier = Modifier.weight(1f),
                )
            }
            Button(
                onClick = onOpenRitual,
                shape = RoundedCornerShape(16.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.accentSwatch,
                        contentColor = Color.White,
                    ),
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("place-studio-open-ritual"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text =
                        stringResource(
                            if (isNightRitual) R.string.place_studio_open_moon_ritual
                            else R.string.place_studio_open_sun_ritual
                        ),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun RitualArcVisualization(
    wakeMinute: Int,
    sleepMinute: Int,
    colors: MeThemeResolvedColors,
) {
    val skyBrush =
        Brush.horizontalGradient(listOf(Color(0xFFF3C68CL), Color(0xFFE7EFF7L), Color(0xFF47375CL)))
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(74.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(skyBrush)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val arcW = size.width * 0.80f
            val arcH = size.height * 1.15f
            val topLeft = Offset((size.width - arcW) * 0.5f, size.height * 0.24f)
            drawArc(
                color = colors.ink.copy(alpha = 0.25f),
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = topLeft,
                size = Size(arcW, arcH),
                style =
                    Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)),
                    ),
            )
            val rx = arcW * 0.5f
            val ry = arcH * 0.5f
            val cx = topLeft.x + rx
            val cy = topLeft.y + ry
            val wakeFrac = ((wakeMinute - 240f) / 1200f).coerceIn(0.05f, 0.45f)
            val sleepFrac = ((sleepMinute - 240f) / 1200f).coerceIn(0.55f, 0.96f)
            val wakeRad = (180f + wakeFrac * 180f) * (PI / 180.0)
            val sleepRad = (180f + sleepFrac * 180f) * (PI / 180.0)
            val sunCenter =
                Offset(cx + cos(wakeRad).toFloat() * rx, cy + sin(wakeRad).toFloat() * ry)
            val moonCenter =
                Offset(cx + cos(sleepRad).toFloat() * rx, cy + sin(sleepRad).toFloat() * ry)
            drawCircle(Color(0xFFFFD885L).copy(alpha = 0.5f), 14.dp.toPx(), sunCenter)
            drawCircle(Color(0xFFFFA94DL), 8.dp.toPx(), sunCenter)
            drawCircle(Color(0xFFF3E2FFL).copy(alpha = 0.45f), 13.dp.toPx(), moonCenter)
            drawCircle(Color(0xFFFDF3D6L), 7.5.dp.toPx(), moonCenter)
        }
    }
}

@Composable
private fun RitualTimeStepper(
    icon: ImageVector,
    label: String,
    clock: String,
    tint: Color,
    colors: MeThemeResolvedColors,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(14.dp))
                .background(colors.canvas.copy(alpha = 0.72f))
                .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Text(label, fontSize = 11.5.sp, color = colors.secondaryInk, maxLines = 1)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            IconButton(onClick = onMinus, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Outlined.Remove,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = clock,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.ink,
            )
            IconButton(onClick = onPlus, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

private fun formatMinuteClock(minuteOfDay: Int): String {
    val norm = Math.floorMod(minuteOfDay, 1440)
    return String.format(Locale.ROOT, "%02d:%02d", norm / 60, norm % 60)
}
