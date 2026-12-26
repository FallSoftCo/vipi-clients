package co.fallsoft.vipi.horizon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mebot.MeCommuteMode
import co.fallsoft.vipi.mebot.MeDayScrubStop
import co.fallsoft.vipi.mebot.MeDaytimeAnchor
import co.fallsoft.vipi.mebot.MeEveningAnchor
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeMorningVibe
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorCatalog
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.ui.VipiHaptics

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MeWizardStep3PlaceHorizon(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    identity: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
) {
    val view = LocalView.current
    val atlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeParentId by rememberSaveable { mutableStateOf<String?>(null) }

    val activePlaceId =
        store.horizonRhythm.primaryPlaceId ?: MeRoutinePlacementResolver.DEFAULT_PREVIEW_PLACE_ID
    val places =
        remember(searchQuery, activeParentId) {
            MeRoutinePlacementResolver.browsePlaces(
                atlas = atlas,
                query = searchQuery,
                parentId = activeParentId,
                limit = 10,
            )
        }
    val parentResolved = remember(activeParentId) { activeParentId?.let { atlas.resolveById(it) } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.me_wizard_step3_title),
            color = colors.ink,
            fontSize = 28.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
        )

        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(156.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, colors.separator, RoundedCornerShape(24.dp))
                    .testTag("me-wizard-step3-horizon-preview")
        ) {
            LivingHorizonCanvas(
                state =
                    LivingHorizonUiState(
                        expandFraction = 0.72f,
                        fullFillHeightDp = 196f,
                        localMinuteOfDay = 1050,
                        showInSpaceBroadcastStrip = false,
                        placeId = activePlaceId,
                        peers =
                            listOf(
                                HorizonPeerPresence(
                                    peerId = "self-preview",
                                    displayName = "You",
                                    zone = HorizonPresenceZone.CAFE,
                                    avatarSlot = 0,
                                )
                            ),
                    ),
                actions = LivingHorizonActions(),
                reduceMotionOverride = true,
                modifier = Modifier.fillMaxSize(),
            )
            MirrorAvatarCanvas(
                identity = identity,
                catalog = catalog,
                surface = MirrorRenderSurface.MIRROR_STUDIO,
                reduceMotion = true,
                stageOptions =
                    MirrorAvatarStageOptions(borderless = true, framing = MirrorFraming.FULL_BODY),
                modifier =
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).size(64.dp),
            )
        }

        Text(
            text = stringResource(R.string.me_wizard_step3_privacy),
            color = colors.secondaryInk,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    stringResource(R.string.me_wizard_step3_search_hint),
                    color = colors.secondaryInk,
                )
            },
            leadingIcon = {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.secondaryInk)
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        if (parentResolved != null && searchQuery.isBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MeTactileChoiceChip(
                    label = stringResource(R.string.me_wizard_step3_all_places),
                    selected = false,
                    colors = colors,
                    onClick = { activeParentId = null },
                )
                MeTactileChoiceChip(
                    label = parentResolved.breadcrumb.joinToString(" → "),
                    selected = true,
                    colors = colors,
                    onClick = {
                        activeParentId = atlas.nodeById(parentResolved.id)?.parentId
                    },
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (place in places) {
                val isSelected = store.horizonRhythm.primaryPlaceId == place.id
                val hasChildren = MeRoutinePlacementResolver.hasChildPlaces(place.id, atlas)
                Surface(
                    color = colors.surface,
                    shape = RoundedCornerShape(16.dp),
                    border =
                        BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) colors.accentSwatch else colors.separator,
                        ),
                    modifier =
                        Modifier.fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                VipiHaptics.selectionTick(view)
                                store.updateHorizonRhythm(
                                    store.horizonRhythm.copy(primaryPlaceId = place.id)
                                )
                                if (hasChildren && searchQuery.isBlank()) {
                                    activeParentId = place.id
                                }
                            },
                ) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = place.name,
                                color = colors.ink,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = place.breadcrumb.joinToString(" → "),
                                color = colors.secondaryInk,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = colors.accentSwatch,
                                modifier = Modifier.size(18.dp),
                            )
                        } else if (hasChildren && searchQuery.isBlank()) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.secondaryInk,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.me_wizard_step3_gps_opt_in),
                color = colors.secondaryInk,
                fontSize = 13.5.sp,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = store.horizonRhythm.gpsAutoUpdateOptIn,
                onCheckedChange = { optIn ->
                    VipiHaptics.selectionTick(view)
                    store.updateHorizonRhythm(store.horizonRhythm.copy(gpsAutoUpdateOptIn = optIn))
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MeWizardStep4YourRhythm(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    identity: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
) {
    val view = LocalView.current
    var scrubStop by remember { mutableStateOf(MeDayScrubStop.MORNING_0800) }
    val cfg = store.horizonRhythm
    val placement =
        remember(cfg, scrubStop) {
            MeRoutinePlacementResolver.resolve(
                config = cfg,
                dayOfWeekIso1To7 = 3,
                localMinuteOfDay = scrubStop.minuteOfDay,
            )
        }
    val packBuilding =
        remember(placement.buildingId) {
            HorizonBuildingPackCodec.BUILDINGS_PACK_V1.byId(placement.buildingId)
        }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = stringResource(R.string.me_wizard_step4_title),
            color = colors.ink,
            fontSize = 28.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
        )

        Text(
            text = stringResource(R.string.me_wizard_step4_body),
            color = colors.secondaryInk,
            fontSize = 14.5.sp,
            lineHeight = 21.sp,
        )

        MeRhythmDayScrubPreviewCard(
            scrubStop = scrubStop,
            placement = placement,
            packBuilding = packBuilding,
            identity = identity,
            catalog = catalog,
            colors = colors,
            onSelectStop = { next ->
                VipiHaptics.selectionTick(view)
                scrubStop = next
            },
        )

        MeRhythmMorningAndCommuteControls(
            cfg = cfg,
            colors = colors,
            onUpdate = { next ->
                VipiHaptics.selectionTick(view)
                store.updateHorizonRhythm(next)
            },
        )

        MeRhythmDaytimeAndEveningControls(
            cfg = cfg,
            colors = colors,
            onUpdate = { next ->
                VipiHaptics.selectionTick(view)
                store.updateHorizonRhythm(next)
            },
        )
    }
}

@Composable
private fun MeRhythmDayScrubPreviewCard(
    scrubStop: MeDayScrubStop,
    placement: MeResolvedRoutinePlacement,
    packBuilding: co.fallsoft.vipi.horizon.HorizonPackBuilding?,
    identity: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    colors: MeThemeResolvedColors,
    onSelectStop: (MeDayScrubStop) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, colors.separator, RoundedCornerShape(22.dp))
                    .testTag("me-wizard-step4-day-scrub-horizon")
        ) {
            LivingHorizonCanvas(
                state =
                    LivingHorizonUiState(
                        expandFraction = 0.68f,
                        fullFillHeightDp = 188f,
                        localMinuteOfDay = scrubStop.minuteOfDay,
                        aloneTimeActive = placement.dimmedLantern,
                        showInSpaceBroadcastStrip = false,
                        placeId = placement.neighborhoodId,
                    ),
                actions = LivingHorizonActions(),
                reduceMotionOverride = true,
                modifier = Modifier.fillMaxSize(),
            )
            if (packBuilding != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawPackBuilding(
                        building = packBuilding,
                        centerX = size.width * 0.62f,
                        baselineY = size.height * 0.86f,
                        targetWidth = 96.dp.toPx(),
                        nightGlow = if (placement.dimmedLantern) 0.92f else 0.12f,
                    )
                }
            }
            MirrorAvatarCanvas(
                identity = identity,
                catalog = catalog,
                surface = MirrorRenderSurface.MIRROR_STUDIO,
                reduceMotion = true,
                stageOptions =
                    MirrorAvatarStageOptions(borderless = true, framing = MirrorFraming.FULL_BODY),
                modifier =
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = 52.dp, bottom = 10.dp)
                        .size(58.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val stopLabels =
                listOf(
                    MeDayScrubStop.MORNING_0800 to R.string.me_wizard_scrub_morning,
                    MeDayScrubStop.MIDDAY_1300 to R.string.me_wizard_scrub_midday,
                    MeDayScrubStop.EVENING_1830 to R.string.me_wizard_scrub_evening,
                    MeDayScrubStop.NIGHT_2300 to R.string.me_wizard_scrub_night,
                )
            for ((stop, labelRes) in stopLabels) {
                val active = stop == scrubStop
                Surface(
                    color = if (active) colors.actionFill else colors.surface,
                    shape = RoundedCornerShape(999.dp),
                    border =
                        BorderStroke(1.dp, if (active) colors.actionFill else colors.separator),
                    modifier =
                        Modifier.weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onSelectStop(stop) },
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(4.dp)) {
                        Text(
                            text = stringResource(labelRes),
                            color = if (active) colors.onAction else colors.ink,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeRhythmMorningAndCommuteControls(
    cfg: MeHorizonRhythmConfig,
    colors: MeThemeResolvedColors,
    onUpdate: (MeHorizonRhythmConfig) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.me_wizard_rhythm_morning_label),
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            MeTactileChoiceChip(
                label = formatWizardClock(cfg.wakeMinuteOfDay),
                selected = false,
                colors = colors,
                onClick = {
                    val nextWake = if (cfg.wakeMinuteOfDay >= 540) 390 else cfg.wakeMinuteOfDay + 30
                    onUpdate(cfg.copy(wakeMinuteOfDay = nextWake))
                },
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val vibes =
                listOf(
                    MeMorningVibe.HOME to R.string.me_wizard_morning_home,
                    MeMorningVibe.COFFEE_RUN to R.string.me_wizard_morning_coffee,
                    MeMorningVibe.MORNING_WALK to R.string.me_wizard_morning_walk,
                )
            for ((vibe, labelRes) in vibes) {
                MeTactileChoiceChip(
                    label = stringResource(labelRes),
                    selected = cfg.morningVibe == vibe,
                    colors = colors,
                    onClick = { onUpdate(cfg.copy(morningVibe = vibe)) },
                )
            }
        }

        Text(
            text = stringResource(R.string.me_wizard_rhythm_commute_label),
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val modes =
                listOf(
                    MeCommuteMode.NONE to R.string.me_wizard_commute_none,
                    MeCommuteMode.WALK to R.string.me_wizard_commute_walk,
                    MeCommuteMode.BIKE to R.string.me_wizard_commute_bike,
                    MeCommuteMode.TRAIN_SUBWAY to R.string.me_wizard_commute_train,
                    MeCommuteMode.DRIVE to R.string.me_wizard_commute_drive,
                )
            for ((mode, labelRes) in modes) {
                MeTactileChoiceChip(
                    label = stringResource(labelRes),
                    selected = cfg.commuteMode == mode,
                    colors = colors,
                    onClick = { onUpdate(cfg.copy(commuteMode = mode)) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeRhythmDaytimeAndEveningControls(
    cfg: MeHorizonRhythmConfig,
    colors: MeThemeResolvedColors,
    onUpdate: (MeHorizonRhythmConfig) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.me_wizard_rhythm_daytime_label),
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text =
                    "${formatWizardClock(cfg.daytimeStartMinute)}–${formatWizardClock(cfg.daytimeEndMinute)}",
                color = colors.secondaryInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val dayOptions =
                listOf(
                    MeDaytimeAnchor.WORK_FROM_HOME to R.string.me_wizard_day_wfh,
                    MeDaytimeAnchor.OFFICE to R.string.me_wizard_day_office,
                    MeDaytimeAnchor.SCHOOL_CAMPUS to R.string.me_wizard_day_school,
                    MeDaytimeAnchor.STUDIO_WORKSHOP to R.string.me_wizard_day_studio,
                    MeDaytimeAnchor.CAFE to R.string.me_wizard_day_cafe,
                    MeDaytimeAnchor.CLINIC_SHIFT to R.string.me_wizard_day_clinic,
                    MeDaytimeAnchor.OUTDOORS to R.string.me_wizard_day_outdoors,
                )
            for ((anchor, labelRes) in dayOptions) {
                MeTactileChoiceChip(
                    label = stringResource(labelRes),
                    selected = cfg.daytimeAnchor == anchor,
                    colors = colors,
                    onClick = { onUpdate(cfg.copy(daytimeAnchor = anchor)) },
                )
            }
        }

        val secondLabel =
            cfg.secondaryDaytimePlaceId?.let {
                HorizonGeoBiomeAtlas.WORLD_ATLAS_V1.resolveById(it)?.name
            } ?: stringResource(R.string.me_wizard_day_second_place)
        MeTactileChoiceChip(
            label = secondLabel,
            selected = cfg.secondaryDaytimePlaceId != null,
            colors = colors,
            onClick = {
                val cycle =
                    listOf(
                        null,
                        "us/nyc/manhattan/midtown",
                        "us/nyc/brooklyn/park_slope",
                        "jp/kyoto/higashiyama/gion",
                    )
                val nextIdx = (cycle.indexOf(cfg.secondaryDaytimePlaceId) + 1) % cycle.size
                onUpdate(cfg.copy(secondaryDaytimePlaceId = cycle[nextIdx]))
            },
        )

        Text(
            text = stringResource(R.string.me_wizard_rhythm_evening_label),
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val eveOptions =
                listOf(
                    MeEveningAnchor.GYM_RUN to R.string.me_wizard_eve_gym,
                    MeEveningAnchor.COOKING_DINNER to R.string.me_wizard_eve_dinner,
                    MeEveningAnchor.PARK_WALK to R.string.me_wizard_eve_park,
                    MeEveningAnchor.READING_WIND_DOWN to R.string.me_wizard_eve_reading,
                    MeEveningAnchor.LATE_STUDIO to R.string.me_wizard_eve_studio,
                )
            for ((anchor, labelRes) in eveOptions) {
                MeTactileChoiceChip(
                    label = stringResource(labelRes),
                    selected = anchor in cfg.eveningAnchors,
                    colors = colors,
                    onClick = { onUpdate(cfg.toggleEveningAnchor(anchor)) },
                )
            }
        }

        MeTactileChoiceChip(
            label = stringResource(R.string.me_wizard_weekend_slower),
            selected = cfg.slowerWeekends,
            colors = colors,
            onClick = { onUpdate(cfg.copy(slowerWeekends = !cfg.slowerWeekends)) },
        )

        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.me_wizard_sleep_quiet_label),
                color = colors.ink,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            MeTactileChoiceChip(
                label =
                    "${formatWizardClock(cfg.sleepStartMinute)}–${formatWizardClock(cfg.wakeMinuteOfDay)}",
                selected = true,
                colors = colors,
                onClick = {
                    val nextSleep =
                        if (cfg.sleepStartMinute >= 1410) 1290 else cfg.sleepStartMinute + 30
                    onUpdate(cfg.copy(sleepStartMinute = nextSleep))
                },
            )
        }
    }
}

@Composable
internal fun MeTactileChoiceChip(
    label: String,
    selected: Boolean,
    colors: MeThemeResolvedColors,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) colors.accentSwatch.copy(alpha = 0.16f) else colors.surface,
        shape = RoundedCornerShape(999.dp),
        border =
            BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) colors.accentSwatch else colors.separator,
            ),
        modifier =
            Modifier.defaultMinSize(minHeight = 44.dp)
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = label,
                color = if (selected) colors.ink else colors.secondaryInk,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}

private fun formatWizardClock(totalMinutes: Int): String {
    val norm = ((totalMinutes % 1440) + 1440) % 1440
    return "%02d:%02d".format(norm / 60, norm % 60)
}
