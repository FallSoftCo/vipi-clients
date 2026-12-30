package co.fallsoft.vipi.horizon

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mebot.MeDaytimeAnchor
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.mebot.MeWizardStep
import co.fallsoft.vipi.mebot.resolvePersonalFloorLabel
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorIdentityMode
import co.fallsoft.vipi.mirror.MirrorLocalVault
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.mirror.MirrorStudioCatalog
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.ui.ThemeMiniPreviewGrid
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiThemePalettes
import co.fallsoft.vipi.ui.vipiPalette
import java.time.LocalDate
import java.time.LocalTime

/**
 * Interactive 5-beat First-Run Setup Wizard on the personal notes & settings floor (grounded in
 * stoic., Rise, Joi/WHOOP, Headspace, and Duolingo calm tactile onboarding):
 * 1. `Private notes & settings` (Offline clarity — never a public profile or feed)
 * 2. `Your look on friends' Horizons` (Live interactive Mirror stage + quick look spin)
 * 3. `Place your Horizon` (Zero-GPS offline visual neighborhood picker + live `v6.2` streetscape)
 * 4. `Your Rhythm` (Live `08:00 -> 23:00` day-scrub Horizon + `54+` building-backed routine)
 * 5. `Your theme` (Live 4-theme paper/sky swatches + gentle sound & immersion comfort)
 */
@Composable
fun MeFirstRunWizardSurface(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    mirrorVault: MirrorLocalVault?,
    onOpenYourLook: () -> Unit,
    modifier: Modifier = Modifier,
    personalLabel: String = "You",
) {
    val view = LocalView.current
    val step = store.wizardStep
    val resolvedPersonalLabel = remember(personalLabel) { resolvePersonalFloorLabel(personalLabel) }
    val catalog =
        if (mirrorVault != null) {
            val vaultState by mirrorVault.stateFlow.collectAsState()
            remember(vaultState.installedPackIds) { mirrorVault.currentCatalog() }
        } else {
            MirrorV3CatalogCodec.CORE_PACK_V3
        }
    val activeIdentity =
        if (mirrorVault != null) {
            val vaultState by mirrorVault.stateFlow.collectAsState()
            remember(vaultState.activeIdentity) {
                (vaultState.activeIdentity ?: mirrorVault.loadOrDefaultIdentity()).copy(
                    mode = MirrorIdentityMode.AVATAR
                )
            }
        } else {
            remember {
                MirrorIdentityDescriptor(
                    revision = 1L,
                    mode = MirrorIdentityMode.AVATAR,
                    speciesId = "red_fox",
                    parts =
                        mapOf("outfit_outer" to "trench_editorial", "glasses" to "glasses_round"),
                )
            }
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.canvas)
                .navigationBarsPadding()
                .testTag("me-first-run-wizard")
    ) {
        MeWizardTopChrome(
            step = step,
            colors = colors,
            onBack = {
                VipiHaptics.selectionTick(view)
                store.stepBackWizard()
            },
            onSkip = {
                VipiHaptics.selectionTick(view)
                store.skipFirstRunWizard()
            },
        )

        Column(
            modifier =
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (step) {
                MeWizardStep.JUST_YOURS ->
                    MeWizardStep1JustYours(
                        colors = colors,
                        identity = activeIdentity,
                        catalog = catalog,
                    )
                MeWizardStep.YOUR_LOOK ->
                    MeWizardStep2YourLook(
                        colors = colors,
                        identity = activeIdentity,
                        catalog = catalog,
                        onSpinSpecies = { nextIdentity ->
                            VipiHaptics.selectionTick(view)
                            mirrorVault?.saveActiveIdentity(nextIdentity)
                        },
                        onOpenFullWardrobe = {
                            VipiHaptics.selectionTick(view)
                            onOpenYourLook()
                        },
                    )
                MeWizardStep.PLACE_HORIZON ->
                    MeWizardStep3PlaceHorizon(
                        store = store,
                        colors = colors,
                        identity = activeIdentity,
                        catalog = catalog,
                    )
                MeWizardStep.YOUR_RHYTHM ->
                    MeWizardStep4YourRhythm(
                        store = store,
                        colors = colors,
                        identity = activeIdentity,
                        catalog = catalog,
                    )
                MeWizardStep.YOUR_FEEL ->
                    MeWizardStep5YourFeel(
                        store = store,
                        colors = colors,
                        identity = activeIdentity,
                    )
            }
        }

        MeWizardBottomActionBar(
            step = step,
            colors = colors,
            personalLabel = resolvedPersonalLabel,
            onPrimary = {
                VipiHaptics.sendCommit(view)
                store.advanceWizardStep()
            },
        )
    }
}

@Composable
private fun MeWizardTopChrome(
    step: MeWizardStep,
    colors: MeThemeResolvedColors,
    onBack: () -> Unit,
    onSkip: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (step.stepIndex > 0) {
            Surface(
                color = colors.surface.copy(alpha = 0.9f),
                shape = CircleShape,
                border = BorderStroke(1.dp, colors.separator),
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.me_wizard_back),
                        tint = colors.ink,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        } else {
            Spacer(Modifier.size(44.dp))
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (candidate in MeWizardStep.entries) {
                val active = candidate == step
                val passed = candidate.stepIndex < step.stepIndex
                Box(
                    modifier =
                        Modifier.height(6.dp)
                            .width(if (active) 24.dp else 8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                when {
                                    active -> colors.accentSwatch
                                    passed -> colors.accentSwatch.copy(alpha = 0.45f)
                                    else -> colors.separator
                                }
                            )
                )
            }
        }

        TextButton(
            onClick = onSkip,
            modifier = Modifier.defaultMinSize(minHeight = 44.dp).testTag("me-wizard-skip"),
        ) {
            Text(
                text = stringResource(R.string.me_wizard_skip_for_now),
                color = colors.secondaryInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun MeWizardBottomActionBar(
    step: MeWizardStep,
    colors: MeThemeResolvedColors,
    personalLabel: String,
    onPrimary: () -> Unit,
) {
    val ctaLabel =
        if (step == MeWizardStep.YOUR_FEEL)
            stringResource(R.string.me_wizard_open_me, personalLabel)
        else stringResource(R.string.me_wizard_continue)

    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Button(
            onClick = onPrimary,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.actionFill,
                    contentColor = colors.onAction,
                ),
            shape = RoundedCornerShape(999.dp),
            modifier =
                Modifier.fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .testTag("me-wizard-continue"),
        ) {
            Text(
                text = ctaLabel,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeWizardStep1JustYours(
    colors: MeThemeResolvedColors,
    identity: MirrorIdentityDescriptor,
    catalog: co.fallsoft.vipi.mirror.MirrorCatalog,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.fillMaxWidth()
                    .height(244.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.horizonSky.skyTop,
                                colors.horizonSky.skyMid,
                                colors.horizonSky.skyHorizon,
                            )
                        )
                    )
                    .border(1.dp, colors.separator, RoundedCornerShape(28.dp)),
        ) {
            MirrorAvatarCanvas(
                identity = identity,
                catalog = catalog,
                surface = MirrorRenderSurface.MIRROR_STUDIO,
                reduceMotion = true,
                stageOptions =
                    MirrorAvatarStageOptions(
                        borderless = true,
                        framing = MirrorFraming.FULL_BODY,
                    ),
                modifier = Modifier.size(214.dp),
            )
            Surface(
                color = colors.surface.copy(alpha = 0.90f),
                shape = CircleShape,
                border = BorderStroke(1.dp, colors.separator),
                modifier = Modifier.align(Alignment.TopEnd).padding(14.dp).size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = colors.accentSwatch,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Text(
            text = stringResource(R.string.me_wizard_step1_title),
            color = colors.ink,
            fontSize = 32.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
        )

        Text(
            text = stringResource(R.string.me_wizard_step1_body),
            color = colors.secondaryInk,
            fontSize = 16.5.sp,
            fontFamily = FontFamily.Serif,
            lineHeight = 25.sp,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val promises =
                listOf(
                    R.string.me_wizard_step1_pill_offline,
                    R.string.me_wizard_step1_pill_no_profile,
                    R.string.me_wizard_step1_pill_zero_feed,
                )
            for (resId in promises) {
                Surface(
                    color = colors.surface,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, colors.separator),
                ) {
                    Text(
                        text = stringResource(resId),
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MeWizardStep2YourLook(
    colors: MeThemeResolvedColors,
    identity: MirrorIdentityDescriptor,
    catalog: co.fallsoft.vipi.mirror.MirrorCatalog,
    onSpinSpecies: (MirrorIdentityDescriptor) -> Unit,
    onOpenFullWardrobe: () -> Unit,
) {
    var localSeed by remember { mutableIntStateOf(1) }
    var previewIdentity by remember(identity) { mutableIntStateOf(0) }
    val shownIdentity =
        remember(identity, previewIdentity) {
            if (previewIdentity == 0) identity
            else MirrorStudioCatalog.randomizeLook(identity, catalog, seed = previewIdentity)
        }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(R.string.me_wizard_step2_title),
            color = colors.ink,
            fontSize = 28.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
        )

        Text(
            text = stringResource(R.string.me_wizard_step2_body),
            color = colors.secondaryInk,
            fontSize = 15.5.sp,
            lineHeight = 23.sp,
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.fillMaxWidth()
                    .height(256.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.horizonSky.skyTop,
                                colors.horizonSky.skyMid,
                                colors.horizonSky.skyHorizon,
                            )
                        )
                    )
                    .border(1.dp, colors.separator, RoundedCornerShape(28.dp)),
        ) {
            MirrorAvatarCanvas(
                identity = shownIdentity,
                catalog = catalog,
                surface = MirrorRenderSurface.MIRROR_STUDIO,
                reduceMotion = true,
                stageOptions =
                    MirrorAvatarStageOptions(
                        borderless = true,
                        framing = MirrorFraming.FULL_BODY,
                    ),
                modifier = Modifier.size(226.dp),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = colors.surface,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, colors.separator),
                modifier =
                    Modifier.weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable {
                            val nextSeed = localSeed + 1
                            localSeed = nextSeed
                            previewIdentity = nextSeed
                            onSpinSpecies(
                                MirrorStudioCatalog.randomizeLook(
                                    identity,
                                    catalog,
                                    seed = nextSeed,
                                )
                            )
                        },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.me_wizard_step2_spin_species),
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Surface(
                color = colors.surface,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.5.dp, colors.accentSwatch.copy(alpha = 0.65f)),
                modifier =
                    Modifier.weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenFullWardrobe),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.me_wizard_step2_open_wardrobe),
                        color = colors.accentSwatch,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun MeWizardStep5YourFeel(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    identity: MirrorIdentityDescriptor,
) {
    val view = LocalView.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(224.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .border(1.dp, colors.separator, RoundedCornerShape(26.dp))
        ) {
            LivingHorizonCanvas(
                state =
                    LivingHorizonUiState(
                        expandFraction = 0.78f,
                        fullFillHeightDp = 224f,
                        fixedHeightPt = 224f,
                        localMinuteOfDay = 1020,
                        showInSpaceBroadcastStrip = false,
                        placeId =
                            store.horizonRhythm.primaryPlaceId
                                ?: MeRoutinePlacementResolver.DEFAULT_PREVIEW_PLACE_ID,
                        selfMirrorIdentity = identity,
                        forceStudioPlaceScene = true,
                    ),
                actions = LivingHorizonActions(),
                reduceMotionOverride = true,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Text(
            text = stringResource(R.string.me_wizard_step5_title),
            color = colors.ink,
            fontSize = 28.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
        )

        Text(
            text = stringResource(R.string.theme_picker_subtitle),
            color = colors.secondaryInk,
            fontSize = 15.5.sp,
            lineHeight = 23.sp,
        )

        val dark = vipiPalette().canvas.luminance() < 0.5f
        val hostPalette =
            remember(store.activeTheme, dark) {
                VipiThemePalettes.resolve(store.activeTheme.themeId, dark)
            }
        ThemeMiniPreviewGrid(
            activeThemeId = store.activeTheme.themeId,
            dark = dark,
            hostPalette = hostPalette,
            onSelectTheme = { chosen ->
                VipiHaptics.selectionTick(view)
                store.selectThemeId(chosen, appendReceipt = false)
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.me_wizard_gentle_sounds),
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = store.horizonRhythm.gentleFriendChimes,
                onCheckedChange = { enabled ->
                    VipiHaptics.selectionTick(view)
                    store.updateHorizonRhythm(
                        store.horizonRhythm.copy(gentleFriendChimes = enabled)
                    )
                },
            )
        }

        Text(
            text = stringResource(R.string.me_wizard_immersion_comfort),
            color = colors.secondaryInk,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
        )
    }
}

/**
 * Subtle single-pill Horizon Place & Rhythm anchor resting gently below the `Me` top bar once the
 * wizard has dissolved, allowing 1-tap place or rhythm tweaks anytime.
 */
@Composable
internal fun MeHorizonSubtleAnchorChip(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    onTap: () -> Unit,
) {
    val nowTime = LocalTime.now()
    val placement =
        remember(store.horizonRhythm, store.activeDailyOverride, nowTime.hour) {
            MeRoutinePlacementResolver.resolve(
                config = store.horizonRhythm,
                dayOfWeekIso1To7 = LocalDate.now().dayOfWeek.value,
                localMinuteOfDay = nowTime.hour * 60 + nowTime.minute,
                activeOverride = store.activeDailyOverride,
            )
        }
    val placeName =
        remember(placement.neighborhoodId) {
            HorizonGeoBiomeAtlas.WORLD_ATLAS_V1.resolveById(placement.neighborhoodId)?.name
                ?: "Williamsburg"
        }
    val anchorLabel =
        when (store.horizonRhythm.daytimeAnchor) {
            MeDaytimeAnchor.WORK_FROM_HOME -> stringResource(R.string.me_wizard_day_wfh)
            MeDaytimeAnchor.OFFICE -> stringResource(R.string.me_wizard_day_office)
            MeDaytimeAnchor.SCHOOL_CAMPUS -> stringResource(R.string.me_wizard_day_school)
            MeDaytimeAnchor.STUDIO_WORKSHOP -> stringResource(R.string.me_wizard_day_studio)
            MeDaytimeAnchor.CAFE -> stringResource(R.string.me_wizard_day_cafe)
            MeDaytimeAnchor.CLINIC_SHIFT -> stringResource(R.string.me_wizard_day_clinic)
            MeDaytimeAnchor.OUTDOORS -> stringResource(R.string.me_wizard_day_outdoors)
        }
    val chipText =
        if (store.horizonRhythm.primaryPlaceId == null && store.activeDailyOverride == null) {
            stringResource(R.string.me_wizard_step3_title)
        } else {
            stringResource(R.string.me_horizon_chip_format, placeName, anchorLabel)
        }

    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp)) {
        Surface(
            color = colors.surface.copy(alpha = 0.88f),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, colors.separator.copy(alpha = 0.8f)),
            modifier =
                Modifier.defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .testTag("me-horizon-anchor-chip")
                    .clickable(onClick = onTap),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Place,
                    contentDescription = null,
                    tint = colors.accentSwatch,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = chipText,
                    color = colors.secondaryInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
