package co.fallsoft.vipi.app

import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChangeUsernameDialog
import co.fallsoft.vipi.chat.EditDisplayNameDialog
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.horizon.rememberHorizonPaperGrain
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.mebot.resolvePersonalFloorLabel
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.LocalVipiPalette
import co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect
import co.fallsoft.vipi.ui.ThemeAndWallpaperFullScreen
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Floor `-2` (`Routine & Sounds`): warm editorial underground studio unifying `"Set your routine"`,
 * Custom Sounds (with animated character vignette), Horizon & Place, Notifications, Languages &
 * Voices, and `"Your theme"` in the exact warm `-1` paper aesthetic.
 */
@Composable
internal fun SpatialFloorMinus2RoutineSoundsStage(
    model: VipiModel,
    coordinator: SpatialShellCoordinator,
    onAscendToMe: () -> Unit = { coordinator.jumpToMe() },
    onDescendToPrivacy: () -> Unit = { coordinator.jumpToPrivacyAndAccount() },
    onBackToChats: (() -> Unit)? = null,
    initialOpenCustomSounds: Boolean = false,
    onConsumedInitialOpenCustomSounds: () -> Unit = {},
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val reduceMotion = !rememberVipiMotionEnabled()
    val chat = model.chat
    val profile = chat?.profile
    val meStore = coordinator.meStore
    val sanctuaryActive = coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive
    val colors =
        remember(meStore.activeTheme, sanctuaryActive) {
            meStore.activeTheme.resolveColors(sanctuaryDesaturated = sanctuaryActive)
        }
    StatusBarHeaderAppearanceEffect(isDarkHeader = colors.isDark)
    val palette = remember(colors) { colors.toVipiPalette() }
    val grainBrush =
        rememberHorizonPaperGrain(
            densityScale = density.density,
            ink = colors.ink,
            darkTheme = colors.isDark,
        )
    val personalLabel =
        remember(profile?.displayName) { resolvePersonalFloorLabel(profile?.displayName) }
    val listState = rememberLazyListState()
    val rhythm = meStore.horizonRhythm
    val isGuest = model.authentication.isGuest || chat?.isGuest == true

    var showEtiquetteWizard by rememberSaveable { mutableStateOf(false) }
    var showPlaceStudio by rememberSaveable { mutableStateOf(false) }
    var showSoundPicker by rememberSaveable { mutableStateOf(false) }
    var showNotificationsSheet by rememberSaveable { mutableStateOf(false) }
    var showThemeStudio by rememberSaveable { mutableStateOf(false) }
    var appearancePicker by rememberSaveable { mutableStateOf(false) }
    val darkTheme =
        model.appearance == Appearance.DARK ||
            (model.appearance == Appearance.SYSTEM && isSystemInDarkTheme())
    var notificationsAllowed by remember(context) { mutableStateOf(PushDelivery.allowed(context)) }
    var packCount by remember { mutableStateOf<Int?>(null) }
    var soundPolicy by remember { mutableStateOf(CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY) }
    var inviteBusy by remember { mutableStateOf(false) }
    var inviteError by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = PushDelivery.allowed(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(initialOpenCustomSounds, chat?.streakVault) {
        if (initialOpenCustomSounds && chat?.streakVault != null) {
            showSoundPicker = true
            onConsumedInitialOpenCustomSounds()
        }
    }
    LaunchedEffect(context) {
        packCount = withContext(Dispatchers.IO) { resolveInstalledPackCount(context) }
    }
    LaunchedEffect(chat?.streakVault, chat?.revision) {
        val vault = chat?.streakVault ?: return@LaunchedEffect
        soundPolicy =
            withContext(Dispatchers.IO) {
                suspendRunCatching { CustomSoundStore.readGlobalPolicy(vault) }
                    .getOrDefault(CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY)
            }
    }

    val nestedConnection =
        rememberFloorMinus2NestedScrollConnection(
            coordinator = coordinator,
            listState = listState,
            reduceMotion = reduceMotion,
            onAscendToMe = onAscendToMe,
            onDescendToPrivacy = onDescendToPrivacy,
            onTick = { VipiHaptics.selectionTick(view) },
        )

    val wakeText = CelestialRhythmMath.formatMinute(rhythm.wakeMinuteOfDay, locale, is24Hour)
    val sleepText = CelestialRhythmMath.formatMinute(rhythm.sleepStartMinute, locale, is24Hour)
    val quietActive =
        chat?.cachedLocalRoutineConfig?.schedule?.blocks?.any {
            it.kind == RoutineWindowKind.DOWNTIME
        } == true
    val vaultEnabled = chat?.streakVault != null
    val placeId = rhythm.primaryPlaceId ?: MeRoutinePlacementResolver.DEFAULT_PREVIEW_PLACE_ID
    val buildingName =
        remember(rhythm.homeBuildingId, rhythm.primaryPlaceId) {
            val id = MeRoutinePlacementResolver.effectiveHomeBuilding(rhythm).first
            MeRoutinePlacementResolver.availableHomeBuildings().firstOrNull { it.id == id }?.name
                ?: "Home"
        }

    CompositionLocalProvider(LocalVipiPalette provides palette) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(colors.canvas)
                    .background(grainBrush)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .testTag("spatial-floor-minus2-routine-sounds")
        ) {
            FloorMinus2RoutineSoundsList(
                state =
                    FloorMinus2ListState(
                        model = model,
                        coordinator = coordinator,
                        chat = chat,
                        profile = profile,
                        colors = colors,
                        listState = listState,
                        nestedConnection = nestedConnection,
                        personalLabel = personalLabel,
                        isGuest = isGuest,
                        wakeText = wakeText,
                        sleepText = sleepText,
                        quietActive = quietActive,
                        vaultEnabled = vaultEnabled,
                        placeId = placeId,
                        buildingName = buildingName,
                        soundPolicy = soundPolicy,
                        notificationsAllowed = notificationsAllowed,
                        packCount = packCount,
                        darkTheme = darkTheme,
                        inviteBusy = inviteBusy,
                        inviteError = inviteError,
                    ),
                actions =
                    FloorMinus2ListActions(
                        onAscendToMe = onAscendToMe,
                        onDescendToPrivacy = onDescendToPrivacy,
                        onBackToChats = onBackToChats,
                        onOpenEtiquette = { showEtiquetteWizard = true },
                        onOpenSounds = { showSoundPicker = true },
                        onOpenPlace = { showPlaceStudio = true },
                        onOpenNotifications = { showNotificationsSheet = true },
                        onOpenThemeStudio = { showThemeStudio = true },
                        onOpenAppearance = { appearancePicker = true },
                        onShareInvite = {
                            if (inviteBusy) return@FloorMinus2ListActions
                            inviteBusy = true
                            scope.launch {
                                try {
                                    val text = model.personalInvitationText(context)
                                    val intent =
                                        Intent(Intent.ACTION_SEND)
                                            .setType("text/plain")
                                            .putExtra(Intent.EXTRA_TEXT, text)
                                    context.startActivity(
                                        Intent.createChooser(
                                            intent,
                                            context.getString(R.string.nav_invite),
                                        )
                                    )
                                    inviteError = false
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    inviteError = true
                                } finally {
                                    inviteBusy = false
                                }
                            }
                        },
                    ),
            )
        }

        FloorMinus2OverlayHosts(
            model = model,
            coordinator = coordinator,
            chat = chat,
            darkTheme = darkTheme,
            showThemeStudio = showThemeStudio,
            appearancePicker = appearancePicker,
            modalState =
                SettingsStudioModalState(
                    showEtiquetteWizard = showEtiquetteWizard,
                    showPlaceStudio = showPlaceStudio,
                    showSoundPicker = showSoundPicker,
                    showNotificationsSheet = showNotificationsSheet,
                ),
            callbacks =
                FloorMinus2OverlayCallbacks(
                    onDismissThemeStudio = { showThemeStudio = false },
                    onDismissAppearance = { appearancePicker = false },
                    onDismissEtiquette = { showEtiquetteWizard = false },
                    onPlaceModalChanged = { showPlaceStudio = it },
                    onOpenEtiquetteFromPlace = {
                        showPlaceStudio = false
                        if (chat?.streakVault != null) showEtiquetteWizard = true
                    },
                    onDismissSounds = { showSoundPicker = false },
                    onDismissNotifications = {
                        showNotificationsSheet = false
                        notificationsAllowed = PushDelivery.allowed(context)
                    },
                ),
        )
    }
}

private data class FloorMinus2OverlayCallbacks(
    val onDismissThemeStudio: () -> Unit,
    val onDismissAppearance: () -> Unit,
    val onDismissEtiquette: () -> Unit,
    val onPlaceModalChanged: (Boolean) -> Unit,
    val onOpenEtiquetteFromPlace: () -> Unit,
    val onDismissSounds: () -> Unit,
    val onDismissNotifications: () -> Unit,
)

@Composable
private fun FloorMinus2OverlayHosts(
    model: VipiModel,
    coordinator: SpatialShellCoordinator,
    chat: co.fallsoft.vipi.chat.ChatSession?,
    darkTheme: Boolean,
    showThemeStudio: Boolean,
    appearancePicker: Boolean,
    modalState: SettingsStudioModalState,
    callbacks: FloorMinus2OverlayCallbacks,
) {
    val meStore = coordinator.meStore
    if (showThemeStudio) {
        ThemeAndWallpaperFullScreen(
            activeThemeId = meStore.activeTheme.themeId,
            activeWallpaper = meStore.activeWallpaper,
            dark = darkTheme,
            appearance = model.appearance,
            onSelectAppearance = model::changeAppearance,
            onSelectTheme = { chosen -> meStore.selectThemeId(chosen) },
            onSelectWallpaper = { chosen -> meStore.selectWallpaper(chosen) },
            onBack = callbacks.onDismissThemeStudio,
            modifier = Modifier.fillMaxSize(),
        )
    }
    if (appearancePicker) {
        UndergroundAppearanceDialog(
            current = model.appearance,
            onSelect = { choice ->
                model.changeAppearance(choice)
                callbacks.onDismissAppearance()
            },
            onDismiss = callbacks.onDismissAppearance,
        )
    }
    SettingsStudioModals(
        model = model,
        chat = chat,
        modalState = modalState,
        aloneTimeStore = coordinator.aloneTimeStore,
        callbacks =
            SettingsStudioModalCallbacks(
                onDismissEtiquette = callbacks.onDismissEtiquette,
                onDismissPlace = { callbacks.onPlaceModalChanged(false) },
                onOpenEtiquetteFromPlace = callbacks.onOpenEtiquetteFromPlace,
                onDismissSounds = callbacks.onDismissSounds,
                onDismissNotifications = callbacks.onDismissNotifications,
            ),
    )
}

private data class FloorMinus2ListState(
    val model: VipiModel,
    val coordinator: SpatialShellCoordinator,
    val chat: co.fallsoft.vipi.chat.ChatSession?,
    val profile: co.fallsoft.vipi.chat.ChatProfile?,
    val colors: co.fallsoft.vipi.mebot.MeThemeResolvedColors,
    val listState: androidx.compose.foundation.lazy.LazyListState,
    val nestedConnection: NestedScrollConnection,
    val personalLabel: String,
    val isGuest: Boolean,
    val wakeText: String,
    val sleepText: String,
    val quietActive: Boolean,
    val vaultEnabled: Boolean,
    val placeId: String,
    val buildingName: String,
    val soundPolicy: co.fallsoft.vipi.sounds.CustomSoundGlobalPolicy,
    val notificationsAllowed: Boolean,
    val packCount: Int?,
    val darkTheme: Boolean,
    val inviteBusy: Boolean,
    val inviteError: Boolean,
)

private data class FloorMinus2ListActions(
    val onAscendToMe: () -> Unit,
    val onDescendToPrivacy: () -> Unit,
    val onBackToChats: (() -> Unit)?,
    val onOpenEtiquette: () -> Unit,
    val onOpenSounds: () -> Unit,
    val onOpenPlace: () -> Unit,
    val onOpenNotifications: () -> Unit,
    val onOpenThemeStudio: () -> Unit,
    val onOpenAppearance: () -> Unit,
    val onShareInvite: () -> Unit,
)

@Composable
private fun rememberFloorMinus2NestedScrollConnection(
    coordinator: SpatialShellCoordinator,
    listState: androidx.compose.foundation.lazy.LazyListState,
    reduceMotion: Boolean,
    onAscendToMe: () -> Unit,
    onDescendToPrivacy: () -> Unit,
    onTick: () -> Unit,
): NestedScrollConnection {
    val density = LocalDensity.current
    return remember(coordinator, listState, density, reduceMotion) {
        createUndergroundNestedScrollConnection(
            isAtTop = {
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 4
            },
            isAtBottom = { !listState.canScrollForward },
            pxToPt = { px -> with(density) { px.toDp().value.roundToInt() } },
            onPullDownAtTop = { pt, vel ->
                if (
                    coordinator.onVerticalPullRelease(
                        pullDistancePt = pt,
                        flingVelocityPtPerSec = vel,
                        gestureStartedAtTop = true,
                        reduceMotion = reduceMotion,
                    )
                ) {
                    onTick()
                } else if (
                    SpatialFloorTransitionEngine.resolveVerticalTransition(
                        currentFloor = SpatialFloor.MINUS_2_ROUTINE_SOUNDS,
                        pullDistancePt = pt,
                        flingVelocityPtPerSec = vel,
                        isAtTop = true,
                        isAtBottom = false,
                    ) == SpatialFloor.MINUS_1_ME
                ) {
                    onTick()
                    onAscendToMe()
                }
            },
            onPullUpAtBottom = { pt, vel ->
                if (
                    SpatialFloorTransitionEngine.resolveVerticalTransition(
                        currentFloor = SpatialFloor.MINUS_2_ROUTINE_SOUNDS,
                        pullDistancePt = -pt,
                        flingVelocityPtPerSec = vel,
                        isAtTop = false,
                        isAtBottom = true,
                    ) == SpatialFloor.MINUS_3_PRIVACY_ACCOUNT
                ) {
                    onTick()
                    onDescendToPrivacy()
                }
            },
        )
    }
}

@Composable
private fun FloorMinus2RoutineSoundsList(
    state: FloorMinus2ListState,
    actions: FloorMinus2ListActions,
) {
    val view = LocalView.current
    val meStore = state.coordinator.meStore
    LazyColumn(
        state = state.listState,
        modifier = Modifier.fillMaxSize().nestedScroll(state.nestedConnection),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "underground-header") {
            UndergroundFloorHeader(
                floorBadge = "−2",
                title = stringResource(R.string.underground_floor2_title),
                subtitle = stringResource(R.string.underground_floor2_subtitle),
                colors = state.colors,
                ascendLabel = state.personalLabel,
                onAscend = {
                    VipiHaptics.selectionTick(view)
                    actions.onAscendToMe()
                },
                descendLabel = stringResource(R.string.underground_floor3_short),
                onDescend = {
                    VipiHaptics.selectionTick(view)
                    actions.onDescendToPrivacy()
                },
                onBackToChats = actions.onBackToChats,
            )
        }
        item(key = "set-routine-hero") {
            SetYourRoutineHeroCard(
                rhythmLabel = "Wake ${state.wakeText} · Sleep ${state.sleepText}",
                quietActive = state.quietActive,
                enabled = state.vaultEnabled,
                colors = state.colors,
                onClick = {
                    if (state.vaultEnabled) {
                        VipiHaptics.selectionTick(view)
                        actions.onOpenEtiquette()
                    }
                },
            )
        }
        item(key = "quiet-time-exceptions") {
            val trustedContacts =
                remember(
                    state.chat?.contacts,
                    state.chat?.acceptedPeers,
                    state.chat?.blockedPeers,
                ) {
                    buildTrustedQuietTimeContacts(state.chat)
                }
            QuietTimeExceptionsCard(
                store = state.coordinator.aloneTimeStore,
                trustedContacts = trustedContacts,
                colors = state.colors,
            )
        }
        item(key = "sounds-and-place") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                UndergroundSoundCard(
                    policy = state.soundPolicy,
                    enabled = state.vaultEnabled,
                    colors = state.colors,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (state.vaultEnabled) {
                            VipiHaptics.selectionTick(view)
                            actions.onOpenSounds()
                        }
                    },
                )
                UndergroundPlaceCard(
                    placeId = state.placeId,
                    placeName = meStore.effectiveHorizonPlaceDisplayName(),
                    buildingName = state.buildingName,
                    colors = state.colors,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        VipiHaptics.selectionTick(view)
                        actions.onOpenPlace()
                    },
                )
            }
        }
        item(key = "alerts-and-languages") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                UndergroundAlertsCard(
                    allowed = state.notificationsAllowed,
                    previewsOn = state.chat?.notificationPreviews ?: true,
                    colors = state.colors,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        VipiHaptics.selectionTick(view)
                        actions.onOpenNotifications()
                    },
                )
                UndergroundLanguagesCard(
                    mode = state.model.immersionMode,
                    packCount = state.packCount,
                    colors = state.colors,
                    modifier = Modifier.weight(1f),
                    onOpenPacks = { state.model.navigate(Screen.LANGUAGE_DOWNLOAD) },
                    onFlipLens = {
                        val next =
                            if (state.model.immersionMode == ImmersionMode.FULL_MESSAGES)
                                ImmersionMode.NEW_WORD
                            else ImmersionMode.FULL_MESSAGES
                        state.model.selectImmersionMode(next)
                    },
                )
            }
        }
        item(key = "your-theme-card") {
            UndergroundThemeStudioCard(
                activeTheme = meStore.activeTheme,
                appearance = state.model.appearance,
                dark = state.darkTheme,
                animateBackground = state.model.animateConversationBackground,
                colors = state.colors,
                onSelectTheme = { chosen ->
                    VipiHaptics.selectionTick(view)
                    meStore.selectTheme(chosen)
                },
                onOpenWallpaperStudio = {
                    VipiHaptics.selectionTick(view)
                    actions.onOpenThemeStudio()
                },
                onOpenAppearance = actions.onOpenAppearance,
                onToggleMotion = state.model::changeConversationAnimation,
            )
        }
        if (state.profile != null) {
            item(key = "invite-card") {
                InviteFriendStudioCard(
                    busy = state.inviteBusy,
                    error = state.inviteError,
                    onShare = actions.onShareInvite,
                )
            }
        }
        item(key = "guide-and-help") {
            FloorMinus2GuideAndHelpCard(
                model = state.model,
                chat = state.chat,
                isGuest = state.isGuest,
                colors = state.colors,
            )
        }
        item(key = "descend-cue") {
            UndergroundScrollStepCue(
                label = stringResource(R.string.underground_scroll_to_privacy),
                isUp = false,
                colors = state.colors,
                onClick = {
                    VipiHaptics.selectionTick(view)
                    actions.onDescendToPrivacy()
                },
            )
        }
    }
}

@Composable
private fun FloorMinus2GuideAndHelpCard(
    model: VipiModel,
    chat: co.fallsoft.vipi.chat.ChatSession?,
    isGuest: Boolean,
    colors: co.fallsoft.vipi.mebot.MeThemeResolvedColors,
) {
    UndergroundEditorialCard(
        title = stringResource(R.string.settings_section_chats),
        colors = colors,
    ) {
        SettingsAction(
            stringResource(R.string.mambo_reentry),
            Modifier.testTag("settings-mambo-guide"),
        ) {
            model.openGuide()
        }
        SettingsAction(stringResource(R.string.nav_help), Modifier.testTag("settings-help")) {
            model.navigate(Screen.HELP)
        }
        if (!isGuest) {
            val quota = chat?.immersionQuota
            if (quota != null) {
                val valueText =
                    if (quota.hasUnlimitedImmersion) stringResource(R.string.quota_settings_active)
                    else quota.prefetchedOffer?.formattedPrice
                SettingsAction(
                    stringResource(R.string.quota_settings_unlimited_title),
                    modifier = Modifier.testTag("settings-unlimited-immersion"),
                    value = valueText,
                ) {
                    quota.openCheckoutSheetManually()
                }
            }
        }
    }
}

@Composable
private fun UndergroundAppearanceDialog(
    current: Appearance,
    onSelect: (Appearance) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_theme)) },
        text = {
            Column {
                Appearance.entries.forEach { choice ->
                    val label =
                        when (choice) {
                            Appearance.SYSTEM -> R.string.appearance_system
                            Appearance.LIGHT -> R.string.appearance_light
                            Appearance.DARK -> R.string.appearance_dark
                        }
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable(role = Role.RadioButton) { onSelect(choice) }
                            .semantics { selected = current == choice }
                            .heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(current == choice, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(label))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

/**
 * Floor `-3` (`Privacy & Account`): warm editorial underground vault hosting Identity, Privacy &
 * E2EE sharing, History Backup, Blocked People, About, Sign Out, and Delete Account.
 */
@Composable
internal fun SpatialFloorMinus3PrivacyAccountStage(
    model: VipiModel,
    coordinator: SpatialShellCoordinator,
    onAscendToRoutine: () -> Unit = { coordinator.jumpToRoutineAndSounds() },
    onBackToChats: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val reduceMotion = !rememberVipiMotionEnabled()
    val chat = model.chat
    val profile = chat?.profile
    val isGuest = model.authentication.isGuest || chat?.isGuest == true
    val sanctuaryActive = coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive
    val colors =
        remember(coordinator.meStore.activeTheme, sanctuaryActive) {
            coordinator.meStore.activeTheme.resolveColors(sanctuaryDesaturated = sanctuaryActive)
        }
    StatusBarHeaderAppearanceEffect(isDarkHeader = colors.isDark)
    val palette = remember(colors) { colors.toVipiPalette() }
    val grainBrush =
        rememberHorizonPaperGrain(
            densityScale = density.density,
            ink = colors.ink,
            darkTheme = colors.isDark,
        )
    val listState = rememberLazyListState()
    var editingDisplayName by rememberSaveable { mutableStateOf(false) }
    var editingUsername by rememberSaveable { mutableStateOf(false) }

    val nestedConnection =
        remember(coordinator, listState, density, reduceMotion) {
            createUndergroundNestedScrollConnection(
                isAtTop = {
                    listState.firstVisibleItemIndex == 0 &&
                        listState.firstVisibleItemScrollOffset <= 4
                },
                isAtBottom = { !listState.canScrollForward },
                pxToPt = { px -> with(density) { px.toDp().value.roundToInt() } },
                onPullDownAtTop = { pt, vel ->
                    if (
                        SpatialFloorTransitionEngine.resolveVerticalTransition(
                            currentFloor = SpatialFloor.MINUS_3_PRIVACY_ACCOUNT,
                            pullDistancePt = pt,
                            flingVelocityPtPerSec = vel,
                            isAtTop = true,
                            isAtBottom = false,
                        ) == SpatialFloor.MINUS_2_ROUTINE_SOUNDS
                    ) {
                        VipiHaptics.selectionTick(view)
                        onAscendToRoutine()
                    }
                },
                onPullUpAtBottom = { _, _ -> Unit },
            )
        }

    CompositionLocalProvider(LocalVipiPalette provides palette) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(colors.canvas)
                    .background(grainBrush)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .testTag("spatial-floor-minus3-privacy-account")
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().nestedScroll(nestedConnection),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "privacy-header") {
                    UndergroundFloorHeader(
                        floorBadge = "−3",
                        title = stringResource(R.string.underground_floor3_title),
                        subtitle = stringResource(R.string.underground_floor3_subtitle),
                        colors = colors,
                        ascendLabel = stringResource(R.string.underground_floor2_short),
                        onAscend = {
                            VipiHaptics.selectionTick(view)
                            onAscendToRoutine()
                        },
                        descendLabel = null,
                        onDescend = null,
                        onBackToChats = onBackToChats,
                    )
                }

                if (profile != null && !isGuest) {
                    item(key = "identity-card") {
                        SettingsIdentityStudioCard(
                            chat = chat,
                            profile = profile,
                            onEditName = { editingDisplayName = true },
                            onEditUsername = { editingUsername = true },
                        )
                    }
                }

                item(key = "backup-card") {
                    PrivacyVaultBentoCard(showBackup = profile != null && !isGuest) {
                        model.navigate(Screen.BACKUP)
                    }
                }

                if (chat != null && chat.blockedPeers.isNotEmpty()) {
                    item(key = "blocked-card") {
                        UndergroundBlockedPeopleCard(chat = chat, colors = colors)
                    }
                }

                chat?.streakVault?.let { vault ->
                    item(key = "privacy-section") {
                        PrivacySettingsSection(
                            chat = chat,
                            vault = vault,
                            includeEtiquette = false,
                            includeCustomSounds = false,
                        )
                    }
                    item(key = "auto-links") {
                        UndergroundAutoLinksCard(vault = vault, colors = colors)
                    }
                }

                item(key = "about-card") {
                    UndergroundAboutCard(model = model, colors = colors)
                }

                item(key = "account-vault") {
                    UndergroundAccountVaultCard(
                        model = model,
                        chat = chat,
                        profile = profile,
                        colors = colors,
                        onSaveAccount = { model.showGuestClaimSheet = true },
                        onLinkFallsoft = { model.beginFallsoftLink(context) },
                        onSignOut = { model.signOutFromOnboarding() },
                        onDeleteAccount = { model.navigate(Screen.DELETE_ACCOUNT) },
                    )
                }
            }
        }

        if (editingDisplayName && chat != null) {
            EditDisplayNameDialog(chat) { editingDisplayName = false }
        }
        if (editingUsername && chat != null) {
            ChangeUsernameDialog(chat) { editingUsername = false }
        }
    }
}

/**
 * Standalone entry rendered for `Screen.SETTINGS` so every deep link, back press, or legacy call to
 * `model.navigate(Screen.SETTINGS)` lands directly inside the warm editorial Underground (`-2` /
 * `-3`) instead of the legacy generic Settings list.
 */
@Composable
internal fun SpatialUndergroundStandaloneScreen(model: VipiModel) {
    val coordinator = model.spatialShell
    var showingPrivacy by rememberSaveable { mutableStateOf(false) }
    val returnHome: () -> Unit = { model.navigate(Screen.HOME) }
    if (showingPrivacy) {
        SpatialFloorMinus3PrivacyAccountStage(
            model = model,
            coordinator = coordinator,
            onAscendToRoutine = { showingPrivacy = false },
            onBackToChats = returnHome,
        )
    } else {
        SpatialFloorMinus2RoutineSoundsStage(
            model = model,
            coordinator = coordinator,
            onAscendToMe = {
                coordinator.jumpToMe()
                model.navigate(Screen.HOME)
            },
            onDescendToPrivacy = { showingPrivacy = true },
            onBackToChats = returnHome,
        )
    }
}

private fun createUndergroundNestedScrollConnection(
    isAtTop: () -> Boolean,
    isAtBottom: () -> Boolean,
    pxToPt: (Float) -> Int,
    onPullDownAtTop: (pullPt: Int, velPt: Int) -> Unit,
    onPullUpAtBottom: (pullPt: Int, velPt: Int) -> Unit,
): NestedScrollConnection =
    object : NestedScrollConnection {
        private var topPullPx = 0f
        private var bottomPullPx = 0f

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            if (topPullPx > 0f && available.y < 0f) {
                val consumed = maxOf(available.y, -topPullPx)
                topPullPx = (topPullPx + consumed).coerceAtLeast(0f)
                return Offset(0f, consumed)
            }
            if (bottomPullPx > 0f && available.y > 0f) {
                val consumed = minOf(available.y, bottomPullPx)
                bottomPullPx = (bottomPullPx - consumed).coerceAtLeast(0f)
                return Offset(0f, consumed)
            }
            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            if (available.y > 0f && isAtTop() && bottomPullPx == 0f) {
                topPullPx += available.y
                return Offset(0f, available.y)
            }
            if (available.y < 0f && isAtBottom() && topPullPx == 0f) {
                bottomPullPx += -available.y
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (topPullPx > 0f) {
                val pt = pxToPt(topPullPx)
                val vel = pxToPt(available.y)
                topPullPx = 0f
                onPullDownAtTop(pt, vel)
                return available
            }
            if (bottomPullPx > 0f) {
                val pt = pxToPt(bottomPullPx)
                val vel = pxToPt(available.y)
                bottomPullPx = 0f
                onPullUpAtBottom(pt, vel)
                return available
            }
            return Velocity.Zero
        }
    }
