package co.fallsoft.vipi.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastsPolicy
import co.fallsoft.vipi.broadcasts.DailyRitualMomentPolicy
import co.fallsoft.vipi.broadcasts.GreetingRitualKind
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ChatsInbox
import co.fallsoft.vipi.chat.ChatsInboxSpatialHooks
import co.fallsoft.vipi.chat.CircleBroadcastPublisher
import co.fallsoft.vipi.chat.HomeHorizonHeader
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.horizon.HorizonBroadcastBubbleItem
import co.fallsoft.vipi.horizon.HorizonParcelActions
import co.fallsoft.vipi.horizon.HorizonParcelUnwrapSlot
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.LivingHorizonActions
import co.fallsoft.vipi.horizon.LivingHorizonCanvas
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.horizon.PlaceAndRitualsStudioSheet
import co.fallsoft.vipi.horizon.UniversalOmnibarAndAtlas
import co.fallsoft.vipi.horizon.UniversalOmnibarCallbacks
import co.fallsoft.vipi.mebot.resolvePersonalFloorLabel
import co.fallsoft.vipi.ui.LocalIsActiveSpatialFloor
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Live Root Spatial Shell (`-1 ↔ 0 ↔ +0.5 ↔ +1`) wrapping Vipi's authenticated home inbox. */
@Composable
internal fun SpatialShellRoot(
    model: VipiModel,
    coordinator: SpatialShellCoordinator,
    listState: LazyListState,
    waterClock: WaterClock,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    topAnchorState: co.fallsoft.vipi.chat.InboxTopAnchorState = remember {
        co.fallsoft.vipi.chat.InboxTopAnchorState()
    },
) {
    val chat = model.chat
    val userId = model.authentication.userID
    val isGuest = model.authentication.isGuest || chat?.isGuest == true
    val reduceMotion = !rememberVipiMotionEnabled()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val view = LocalView.current
    val ritualScope = rememberCoroutineScope()
    var activeModalSheet by remember(userId) { mutableStateOf<SpatialAuxiliaryDestination?>(null) }

    SpatialShellEffects(
        model = model,
        coordinator = coordinator,
        listState = listState,
        userId = userId,
        isGuest = isGuest,
        reduceMotion = reduceMotion,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        onOpenAuxiliarySheet = { activeModalSheet = it },
    )

    BackHandler(enabled = coordinator.currentFloor != SpatialFloor.ZERO_CHATS) {
        coordinator.handleBackPress()
    }

    if (userId == null) {
        ChatsInbox(
            model,
            listState,
            waterClock,
            searchQuery,
            onSearchQueryChange,
            topAnchorState = topAnchorState,
        )
        return
    }

    val horizonUiState = rememberLiveHorizonUiState(coordinator, chat)
    val openPeerFromSpatial: (UUID) -> Unit = { peerUuid ->
        coordinator.returnToChatsForNavigation()
        model.openConversation(peerUuid)
    }
    val activateDiegeticRitual = rememberDiegeticRitualActivator(coordinator, chat, ritualScope)
    val openCurrentRitual = rememberOpenCurrentRitualAction(coordinator, activateDiegeticRitual)
    val horizonActions =
        rememberLiveHorizonActions(
            coordinator = coordinator,
            chat = chat,
            reduceMotion = reduceMotion,
            onOpenPeer = openPeerFromSpatial,
            onOpenRitual = openCurrentRitual,
            onDiegeticRitualActivated = activateDiegeticRitual,
            onHaptic = { VipiHaptics.selectionTick(view) },
        )

    val currentFloor = coordinator.currentFloor
    var visitedFloors by
        remember(userId) { mutableStateOf(setOf(SpatialFloor.ZERO_CHATS, currentFloor)) }
    val renderFloors =
        if (currentFloor in visitedFloors) visitedFloors else visitedFloors + currentFloor
    var previousFloor by remember(userId) { mutableStateOf(currentFloor) }
    val slideOffsetYPx = remember(userId) { Animatable(0f) }
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val slideDistancePx = with(density) { 28.dp.toPx() }
    LaunchedEffect(currentFloor, reduceMotion, slideDistancePx) {
        if (currentFloor !in visitedFloors) {
            visitedFloors = visitedFloors + currentFloor
        }
        if (currentFloor != previousFloor) {
            focusManager.clearFocus(force = true)
            val movingUp = currentFloor.rank > previousFloor.rank
            previousFloor = currentFloor
            if (reduceMotion) {
                slideOffsetYPx.snapTo(0f)
            } else {
                slideOffsetYPx.snapTo(if (movingUp) -slideDistancePx else slideDistancePx)
                slideOffsetYPx.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                )
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        for (floor in renderFloors) {
            key(userId, floor) {
                SpatialFloorRetainedHost(
                    floor = floor,
                    isActive = floor == currentFloor,
                    slideOffsetYPxProvider = { slideOffsetYPx.value },
                ) {
                    SpatialFloorDispatch(
                        SpatialFloorDispatchParams(
                            floor = floor,
                            model = model,
                            coordinator = coordinator,
                            chat = chat,
                            isRtl = isRtl,
                            listState = listState,
                            waterClock = waterClock,
                            searchQuery = searchQuery,
                            onSearchQueryChange = onSearchQueryChange,
                            horizonUiState = horizonUiState,
                            horizonActions = horizonActions,
                            reduceMotion = reduceMotion,
                            topAnchorState = topAnchorState,
                            onOpenPlaceAndRituals = {
                                activeModalSheet = SpatialAuxiliaryDestination.PLACE_RITUALS
                            },
                            onOpenPeer = openPeerFromSpatial,
                        )
                    )
                }
            }
        }
    }

    SpatialModalSheetsHost(
        activeModalSheet = activeModalSheet,
        coordinator = coordinator,
        chat = chat,
        horizonUiState = horizonUiState,
        targetLanguage = model.targetLanguage,
        knownLanguage = model.knownLanguage,
        onOpenCurrentRitual = openCurrentRitual,
        onDismissModal = { activeModalSheet = null },
    )
    if (
        model.shouldShowUpgradeCharacterIntroNow(
            isHomeVisible = coordinator.currentFloor == SpatialFloor.ZERO_CHATS
        )
    ) {
        UpgradeCharacterIntroSheet(
            mirrorVault = coordinator.mirrorVault,
            displayName = chat?.profile?.displayName,
            onCustomizeInMe = {
                model.dismissUpgradeCharacterIntro()
                coordinator.openMinus1SideRoom(FloorMinus1SideRoom.LEADING_MIRROR)
            },
            onDismiss = { model.dismissUpgradeCharacterIntro() },
        )
    }
}

@Composable
private fun rememberDiegeticRitualActivator(
    coordinator: SpatialShellCoordinator,
    chat: ChatSession?,
    ritualScope: kotlinx.coroutines.CoroutineScope,
): (co.fallsoft.vipi.horizon.DiegeticRitualActivation) -> Unit =
    remember(coordinator, chat, ritualScope) {
        { act ->
            val selfId = chat?.profile?.id?.toString() ?: "self"
            val selfName = chat?.profile?.displayName?.ifBlank { chat.profile?.username } ?: "You"
            if (act.nextLit) {
                coordinator.broadcastsStore.markRitualWindowCompleted(act.momentKey)
                coordinator.completeContextualRitualMoment(act.momentKey)
            } else if (coordinator.broadcastsStore.isRitualWindowCompleted(act.momentKey)) {
                coordinator.broadcastsStore.toggleRitualWindowCompleted(act.momentKey)
            }
            if (act.shouldPublish) {
                val chosenKind =
                    GreetingRitualKind.fromWire(act.ritualKindWire) ?: GreetingRitualKind.MORNING
                ritualScope.launch {
                    CircleBroadcastPublisher.publish(
                        chat = chat,
                        store = coordinator.broadcastsStore,
                        selfId = selfId,
                        selfName = selfName,
                        content =
                            BroadcastInnerContent.GreetingRitual(
                                ritualKind = chosenKind,
                                sceneId = act.sceneId,
                            ),
                    )
                }
            }
        }
    }

@Composable
private fun rememberOpenCurrentRitualAction(
    coordinator: SpatialShellCoordinator,
    activateDiegeticRitual: (co.fallsoft.vipi.horizon.DiegeticRitualActivation) -> Unit,
): () -> Unit =
    remember(coordinator, activateDiegeticRitual) {
        {
            val nowMin = LocalTime.now().let { it.hour * 60 + it.minute }
            val todayIso = LocalDate.now().toString()
            val key =
                co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy.momentKeyFor(todayIso, nowMin)
            val alreadyLit =
                key in coordinator.completedRitualMomentKeys ||
                    coordinator.broadcastsStore.isRitualWindowCompleted(key)
            activateDiegeticRitual(
                co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy.toggleActivation(
                    currentlyLit = false,
                    alreadyPublishedForWindow = alreadyLit,
                    localDateIso = todayIso,
                    localMinuteOfDay = nowMin,
                )
            )
        }
    }

private data class SpatialFloorDispatchParams(
    val floor: SpatialFloor,
    val model: VipiModel,
    val coordinator: SpatialShellCoordinator,
    val chat: ChatSession?,
    val isRtl: Boolean,
    val listState: LazyListState,
    val waterClock: WaterClock,
    val searchQuery: String,
    val onSearchQueryChange: (String) -> Unit,
    val horizonUiState: LivingHorizonUiState,
    val horizonActions: LivingHorizonActions,
    val reduceMotion: Boolean,
    val topAnchorState: co.fallsoft.vipi.chat.InboxTopAnchorState,
    val onOpenPlaceAndRituals: () -> Unit,
    val onOpenPeer: (UUID) -> Unit,
)

@Composable
private fun SpatialFloorDispatch(params: SpatialFloorDispatchParams) {
    when (params.floor) {
        SpatialFloor.ZERO_CHATS ->
            SpatialFloorZeroChatsContent(
                model = params.model,
                coordinator = params.coordinator,
                listState = params.listState,
                waterClock = params.waterClock,
                searchQuery = params.searchQuery,
                onSearchQueryChange = params.onSearchQueryChange,
                horizonUiState = params.horizonUiState,
                horizonActions = params.horizonActions,
                reduceMotion = params.reduceMotion,
                topAnchorState = params.topAnchorState,
                onOpenPlaceAndRituals = params.onOpenPlaceAndRituals,
            )
        SpatialFloor.PLUS_0_5_HORIZON ->
            SpatialFloorHorizonFullStage(
                params.coordinator,
                params.horizonUiState,
                params.horizonActions,
                params.reduceMotion,
            )
        SpatialFloor.PLUS_1_BROADCASTS ->
            SpatialFloor1BroadcastsStage(
                coordinator = params.coordinator,
                chat = params.chat,
                horizonUiState = params.horizonUiState,
                reduceMotion = params.reduceMotion,
                onOpenDirectReply = params.onOpenPeer,
            )
        SpatialFloor.MINUS_1_ME ->
            SpatialFloorMinus1Stage(
                params.coordinator,
                params.chat,
                params.isRtl,
                params.onOpenPeer,
            )
        SpatialFloor.MINUS_2_ROUTINE_SOUNDS ->
            SpatialFloorMinus2RoutineSoundsStage(
                model = params.model,
                coordinator = params.coordinator,
                onAscendToMe = { params.coordinator.jumpToMe() },
                onDescendToPrivacy = { params.coordinator.jumpToPrivacyAndAccount() },
                initialOpenCustomSounds = params.coordinator.openCustomSoundsOnFloor2,
                onConsumedInitialOpenCustomSounds = {
                    params.coordinator.consumeOpenCustomSoundsOnFloor2()
                },
            )
        SpatialFloor.MINUS_3_PRIVACY_ACCOUNT ->
            SpatialFloorMinus3PrivacyAccountStage(
                model = params.model,
                coordinator = params.coordinator,
                onAscendToRoutine = { params.coordinator.jumpToRoutineAndSounds() },
            )
    }
}

@Composable
private fun SpatialModalSheetsHost(
    activeModalSheet: SpatialAuxiliaryDestination?,
    coordinator: SpatialShellCoordinator,
    chat: ChatSession?,
    horizonUiState: LivingHorizonUiState,
    targetLanguage: String,
    knownLanguage: String = "en",
    onOpenCurrentRitual: () -> Unit,
    onDismissModal: () -> Unit,
) {
    if (activeModalSheet == SpatialAuxiliaryDestination.PLACE_RITUALS) {
        val nowMin = LocalTime.now().let { it.hour * 60 + it.minute }
        val isNight =
            nowMin >= BroadcastsPolicy.GOODNIGHT_START_MIN ||
                nowMin < BroadcastsPolicy.MORNING_START_MIN
        PlaceAndRitualsStudioSheet(
            meStore = coordinator.meStore,
            selfMirrorIdentity = horizonUiState.selfMirrorIdentity,
            activeRitualWindow = horizonUiState.activeRitualWindow,
            isNightRitual = isNight,
            onRoutineScheduleChanged = { wakeMin, sleepMin ->
                chat?.updateLocalRoutineConfig { schedule ->
                    val otherBlocks =
                        schedule.blocks.filterNot { it.kind == RoutineWindowKind.DOWNTIME }
                    schedule.copy(
                        blocks =
                            otherBlocks +
                                LocalRoutineBlock(
                                    id = "horizon-sleep",
                                    kind = RoutineWindowKind.DOWNTIME,
                                    zone = VipiTownZone.SLEEPING,
                                    vibe = VipiTownVibe.QUIET,
                                    days = WeekdayMask.ALL_DAYS,
                                    startMin = sleepMin,
                                    endMin = wakeMin,
                                )
                    )
                }
            },
            onOpenRitual = {
                onDismissModal()
                onOpenCurrentRitual()
            },
            onDismiss = onDismissModal,
        )
    } else {
        SpatialAuxiliarySheetHost(
            destination = activeModalSheet,
            chat = chat,
            targetLanguage = targetLanguage,
            knownLanguage = knownLanguage,
            meStore = coordinator.meStore,
            aloneTimeStore = coordinator.aloneTimeStore,
            onDismiss = onDismissModal,
        )
    }
}

@Composable
private fun SpatialFloorRetainedHost(
    floor: SpatialFloor,
    isActive: Boolean,
    slideOffsetYPxProvider: () -> Float,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalIsActiveSpatialFloor provides isActive) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .testTag("spatial-floor-slot-${floor.wireId}")
                    .focusProperties { canFocus = isActive }
                    .then(if (!isActive) Modifier.clearAndSetSemantics {} else Modifier)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        if (isActive) {
                            layout(placeable.width, placeable.height) {
                                val dy = slideOffsetYPxProvider()
                                if (dy != 0f) {
                                    placeable.placeWithLayer(0, 0) { translationY = dy }
                                } else {
                                    placeable.place(0, 0)
                                }
                            }
                        } else {
                            layout(0, 0) {}
                        }
                    }
        ) {
            content()
        }
    }
}

@Composable
private fun SpatialShellEffects(
    model: VipiModel,
    coordinator: SpatialShellCoordinator,
    listState: LazyListState,
    userId: String?,
    isGuest: Boolean,
    reduceMotion: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onOpenAuxiliarySheet: (SpatialAuxiliaryDestination) -> Unit,
) {
    val chat = model.chat
    LaunchedEffect(userId, isGuest) { coordinator.syncAuthTier(userId, isGuest) }
    LaunchedEffect(searchQuery) { coordinator.updateSearchQuery(searchQuery) }
    LaunchedEffect(coordinator.currentFloor, chat?.ready, userId, isGuest) {
        if (
            coordinator.currentFloor == SpatialFloor.PLUS_1_BROADCASTS &&
                userId != null &&
                !isGuest &&
                chat?.ready == true
        ) {
            co.fallsoft.vipi.chat.CircleBroadcastPublisher.syncIncoming(
                chat = chat,
                store = coordinator.broadcastsStore,
                force = true,
            )
        }
    }
    LaunchedEffect(coordinator.pendingAuxiliaryDestination) {
        val pending = coordinator.consumePendingAuxiliaryDestination() ?: return@LaunchedEffect
        routeSpatialAuxiliaryDestination(
            model,
            chat,
            userId,
            isGuest,
            pending,
            onOpenAuxiliarySheet,
        )
    }
    LaunchedEffect(coordinator.pendingOpenPeerId, chat) {
        val rawPeer = coordinator.consumePendingOpenPeerId() ?: return@LaunchedEffect
        resolveSpatialPeerUuid(rawPeer, chat)?.let { resolved ->
            onSearchQueryChange("")
            model.openConversation(resolved)
        }
    }
    LaunchedEffect(listState, reduceMotion) {
        snapshotFlow {
            listState.firstVisibleItemIndex * 96 +
                (listState.firstVisibleItemScrollOffset / 3).coerceAtLeast(0)
        }
            .collect { coordinator.onRiverScroll(it, reduceMotion = reduceMotion) }
    }
}

internal enum class SpatialAuxiliaryRouteAction {
    OPEN_SHEET,
    NAVIGATE_NEW_CHAT,
    SHOW_GUEST_CLAIM_SHEET,
    NAVIGATE_BACKUP,
    NAVIGATE_SETTINGS,
    NAVIGATE_ACCOUNT,
}

internal fun resolveSpatialAuxiliaryRouteAction(
    pending: SpatialAuxiliaryDestination,
    hasStreakVault: Boolean,
    isGuest: Boolean,
    userId: String?,
): SpatialAuxiliaryRouteAction =
    when (pending) {
        SpatialAuxiliaryDestination.GRAMMAR,
        SpatialAuxiliaryDestination.PLACE_RITUALS -> SpatialAuxiliaryRouteAction.OPEN_SHEET
        SpatialAuxiliaryDestination.CUSTOM_SOUNDS,
        SpatialAuxiliaryDestination.ETIQUETTE ->
            if (hasStreakVault) SpatialAuxiliaryRouteAction.OPEN_SHEET
            else SpatialAuxiliaryRouteAction.NAVIGATE_SETTINGS
        SpatialAuxiliaryDestination.BACKUP -> SpatialAuxiliaryRouteAction.NAVIGATE_BACKUP
        SpatialAuxiliaryDestination.SETTINGS -> SpatialAuxiliaryRouteAction.NAVIGATE_SETTINGS
        SpatialAuxiliaryDestination.GUEST_CLAIM_ACCOUNT ->
            if (userId == null) SpatialAuxiliaryRouteAction.NAVIGATE_ACCOUNT
            else SpatialAuxiliaryRouteAction.SHOW_GUEST_CLAIM_SHEET
    }

private fun routeSpatialAuxiliaryDestination(
    model: VipiModel,
    chat: ChatSession?,
    userId: String?,
    isGuest: Boolean,
    pending: SpatialAuxiliaryDestination,
    onOpenAuxiliarySheet: (SpatialAuxiliaryDestination) -> Unit,
) {
    when (
        resolveSpatialAuxiliaryRouteAction(
            pending = pending,
            hasStreakVault = chat?.streakVault != null,
            isGuest = isGuest,
            userId = userId,
        )
    ) {
        SpatialAuxiliaryRouteAction.OPEN_SHEET -> onOpenAuxiliarySheet(pending)
        SpatialAuxiliaryRouteAction.NAVIGATE_NEW_CHAT -> model.navigate(Screen.NEW_CHAT)
        SpatialAuxiliaryRouteAction.SHOW_GUEST_CLAIM_SHEET -> model.showGuestClaimSheet = true
        SpatialAuxiliaryRouteAction.NAVIGATE_BACKUP -> model.navigate(Screen.BACKUP)
        SpatialAuxiliaryRouteAction.NAVIGATE_SETTINGS ->
            model.spatialShell.jumpToPrivacyAndAccount()
        SpatialAuxiliaryRouteAction.NAVIGATE_ACCOUNT -> model.navigate(Screen.ACCOUNT)
    }
}

@Composable
private fun SpatialFloorZeroChatsContent(
    model: VipiModel,
    coordinator: SpatialShellCoordinator,
    listState: LazyListState,
    waterClock: WaterClock,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    horizonUiState: LivingHorizonUiState,
    horizonActions: LivingHorizonActions,
    reduceMotion: Boolean,
    topAnchorState: co.fallsoft.vipi.chat.InboxTopAnchorState,
    onOpenPlaceAndRituals: () -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val compactLandscape = LocalConfiguration.current.screenHeightDp < 480
    val nestedConnection =
        remember(coordinator, listState, density, reduceMotion) {
            createFloorZeroNestedScrollConnection(
                coordinator = coordinator,
                listState = listState,
                pxToPt = { px -> with(density) { px.toDp().value.roundToInt() } },
                reduceMotion = reduceMotion,
                onHapticTick = { VipiHaptics.selectionTick(view) },
            )
        }
    val sanctuaryActive = coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive
    val mirrorState by coordinator.mirrorVault.stateFlow.collectAsState()
    val hasCustomizedProfile =
        co.fallsoft.vipi.chat.InboxPromptVisibilityPolicy.hasCustomizedProfileOrCharacter(
            mirrorIdentityRevision = mirrorState.activeIdentity?.revision ?: 0L,
            hasCompletedMeSetup = coordinator.meStore.hasCompletedFirstRunWizard,
        )

    ChatsInbox(
        model = model,
        listState = listState,
        waterClock = waterClock,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        topAnchorState = topAnchorState,
        spatialHooks =
            ChatsInboxSpatialHooks(
                active = true,
                nestedScrollConnection = nestedConnection,
                hasCustomizedProfile = hasCustomizedProfile,
                onOpenProfileSetup = {
                    coordinator.openMinus1SideRoom(FloorMinus1SideRoom.LEADING_MIRROR)
                },
                topHorizonSlot = {
                    val compactedRiver =
                        compactLandscape || coordinator.horizonSnapshot.riverScrollOffsetPt >= 72
                    val expandFraction = coordinator.horizonExpandFraction
                    val restingState =
                        remember(horizonUiState, expandFraction, compactedRiver) {
                            horizonUiState.copy(
                                expandFraction = expandFraction,
                                compactedRiver = compactedRiver,
                            )
                        }
                    HomeHorizonHeader(
                        model = model,
                        state = restingState,
                        actions = horizonActions,
                        onOpenSettings = { coordinator.jumpToRoutineAndSounds() },
                        onOpenPlaceAndRituals = onOpenPlaceAndRituals,
                        onPullChanged = { pt -> coordinator.onTopPullChanged(pt, true, 0) },
                        onPullRelease = { pt ->
                            if (
                                coordinator.onVerticalPullRelease(
                                    pt,
                                    pt * 3,
                                    true,
                                    0,
                                    reduceMotion = reduceMotion,
                                )
                            ) {
                                VipiHaptics.selectionTick(view)
                            }
                        },
                        onPullCancel = {
                            coordinator.onVerticalPullRelease(
                                0,
                                0,
                                true,
                                0,
                                reduceMotion = reduceMotion,
                            )
                        },
                        belowHeaderSlot = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                                    HorizonParcelUnwrapSlot(
                                        session = coordinator.parcelSession,
                                        actions = horizonActions.parcelActions,
                                    )
                                }
                            }
                        },
                    )
                },
                bottomOmnibarSlot = {
                    UniversalOmnibarAndAtlas(
                        controller = coordinator.omnibar,
                        theme = coordinator.meStore.activeTheme,
                        sanctuaryActive = sanctuaryActive,
                        personalLabel = resolvePersonalFloorLabel(model.chat?.profile?.displayName),
                        callbacks =
                            UniversalOmnibarCallbacks(
                                onJumpToMe = { coordinator.jumpToMe() },
                                onSearchQueryChanged = { next ->
                                    coordinator.updateSearchQuery(next)
                                    onSearchQueryChange(next)
                                },
                                onOpenPeerChat = { coordinator.openOmnibarPeerChat(it) },
                                onExecuteInMe = { coordinator.executeOmnibarCommandInMe(it) },
                                onSaveNoteToMe = { coordinator.saveOmnibarNoteToMe(it) },
                                onOpenWayfinder = { coordinator.openOmnibarWayfinder(it) },
                            ),
                        modifier = Modifier.testTag("spatial-floor0-omnibar"),
                    )
                },
            ),
    )
}

private fun createFloorZeroNestedScrollConnection(
    coordinator: SpatialShellCoordinator,
    listState: LazyListState,
    pxToPt: (Float) -> Int,
    reduceMotion: Boolean,
    onHapticTick: () -> Unit,
): NestedScrollConnection =
    object : NestedScrollConnection {
        private var activeTopPullPx = 0f
        private var activeBottomPullPx = 0f
        private var startedAtTop = false

        private fun isAtListTop(): Boolean =
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            if (activeTopPullPx > 0f && available.y < 0f) {
                val consumed = maxOf(available.y, -activeTopPullPx)
                activeTopPullPx = (activeTopPullPx + consumed).coerceAtLeast(0f)
                coordinator.onTopPullChanged(pxToPt(activeTopPullPx), true, 0)
                return Offset(0f, consumed)
            }
            if (activeBottomPullPx > 0f && available.y > 0f) {
                val consumed = minOf(available.y, activeBottomPullPx)
                activeBottomPullPx = (activeBottomPullPx - consumed).coerceAtLeast(0f)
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
            if (available.y > 0f && isAtListTop() && activeBottomPullPx == 0f) {
                startedAtTop = true
                activeTopPullPx += available.y
                coordinator.onTopPullChanged(pxToPt(activeTopPullPx), true, 0)
                return Offset(0f, available.y)
            }
            if (available.y < 0f && !listState.canScrollForward && activeTopPullPx == 0f) {
                activeBottomPullPx += -available.y
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (activeTopPullPx > 0f) {
                val ticked =
                    coordinator.onVerticalPullRelease(
                        pullDistancePt = pxToPt(activeTopPullPx),
                        flingVelocityPtPerSec = pxToPt(available.y),
                        gestureStartedAtTop = startedAtTop,
                        riverScrollOffsetPt = 0,
                        reduceMotion = reduceMotion,
                    )
                if (ticked) onHapticTick()
                activeTopPullPx = 0f
                startedAtTop = false
                return available
            }
            if (activeBottomPullPx > 0f) {
                val ticked =
                    coordinator.onBottomUpPullReleaseToMe(
                        pullUpDistancePt = pxToPt(activeBottomPullPx),
                        flingVelocityPtPerSec = pxToPt(available.y),
                        reduceMotion = reduceMotion,
                    )
                if (ticked) onHapticTick()
                activeBottomPullPx = 0f
                return available
            }
            return Velocity.Zero
        }
    }

@Composable
private fun SpatialFloorHorizonFullStage(
    coordinator: SpatialShellCoordinator,
    horizonUiState: LivingHorizonUiState,
    horizonActions: LivingHorizonActions,
    reduceMotion: Boolean,
) {
    val palette = vipiPalette()
    val view = LocalView.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.toFloat().coerceAtLeast(420f)
    var dragPx by remember { mutableFloatStateOf(0f) }

    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(palette.canvas)
                .testTag("spatial-floor-horizon-stage")
                .pointerInput(coordinator, reduceMotion) {
                    detectVerticalDragGestures(
                        onDragStart = { dragPx = 0f },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            dragPx += amount
                            coordinator.onTopPullChanged(dragPx.toDp().value.roundToInt(), true, 0)
                        },
                        onDragEnd = {
                            val pt = dragPx.toDp().value.roundToInt()
                            if (
                                coordinator.onVerticalPullRelease(
                                    pt,
                                    pt * 3,
                                    true,
                                    0,
                                    reduceMotion = reduceMotion,
                                )
                            ) {
                                VipiHaptics.selectionTick(view)
                            }
                            dragPx = 0f
                        },
                        onDragCancel = {
                            coordinator.onTopPullChanged(0, true, 0)
                            dragPx = 0f
                        },
                    )
                }
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (coordinator.authTier == SpatialAuthTier.FULL_ACCOUNT) {
                    OutlinedButton(
                        onClick = {
                            VipiHaptics.selectionTick(view)
                            coordinator.openBroadcasts()
                        },
                        shape = RoundedCornerShape(999.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.broadcasts_floor_title),
                            color = palette.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                } else {
                    Spacer(Modifier.height(1.dp))
                }
                TextButton(
                    onClick = {
                        VipiHaptics.selectionTick(view)
                        coordinator.jumpToChats()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.nav_chats),
                        color = palette.ink,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            androidx.compose.foundation.layout.BoxWithConstraints(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
            ) {
                val availableHeightDp =
                    if (constraints.hasBoundedHeight && maxHeight.value.isFinite()) {
                        maxHeight.value.coerceAtLeast(180f)
                    } else {
                        (screenHeightDp - 96f).coerceAtLeast(180f)
                    }
                val stageExpand = coordinator.horizonExpandFraction.coerceIn(0.35f, 1f)
                val fullStageState =
                    remember(horizonUiState, stageExpand, availableHeightDp) {
                        horizonUiState.copy(
                            expandFraction = stageExpand,
                            fullFillHeightDp = availableHeightDp,
                        )
                    }
                LivingHorizonCanvas(state = fullStageState, actions = horizonActions)
            }
            HorizonParcelUnwrapSlot(
                session = coordinator.parcelSession,
                actions = horizonActions.parcelActions,
            )
        }
    }
}

@Composable
private fun rememberLiveHorizonUiState(
    coordinator: SpatialShellCoordinator,
    chat: ChatSession?,
): LivingHorizonUiState {
    val now = LocalTime.now()
    val peers =
        remember(chat?.threads, chat?.contacts, chat?.blockedPeers, chat?.pendingRequestPeers) {
            val session = chat ?: return@remember emptyList()
            val zones =
                listOf(
                    HorizonPresenceZone.CAFE,
                    HorizonPresenceZone.PARK,
                    HorizonPresenceZone.HOME,
                    HorizonPresenceZone.STUDY,
                    HorizonPresenceZone.WORK,
                )
            session.threads
                .filter {
                    it.peer !in session.blockedPeers && it.peer !in session.pendingRequestPeers
                }
                .take(8)
                .mapIndexed { idx, thread ->
                    val profile = session.contacts[thread.peer]
                    val name =
                        profile?.displayName?.ifBlank { profile.username }
                            ?: thread.peer.toString().take(6)
                    HorizonPeerPresence(
                        peerId = thread.peer.toString(),
                        displayName = name,
                        zone = zones[idx % zones.size],
                        avatarSlot = idx,
                    )
                }
        }
    val deck =
        remember(coordinator.broadcastsStore.localState) {
            coordinator.broadcastsStore.currentDeck()
        }
    val broadcastBubbles =
        remember(deck.horizonPreview.topSenderOrbs) {
            deck.horizonPreview.topSenderOrbs.mapIndexed { idx, orb ->
                HorizonBroadcastBubbleItem(
                    orb.senderId,
                    orb.displayName,
                    idx % 4,
                    orb.hasUnseen,
                )
            }
        }
    val broadcastSnippets =
        remember(deck.cards) {
            buildMap {
                for (card in DailyRitualMomentPolicy.floor1BroadcastCards(deck)) {
                    val senderId = DailyRitualMomentPolicy.senderIdForCard(card) ?: continue
                    if (senderId !in this) {
                        DailyRitualMomentPolicy.previewSnippetForCard(card)?.let {
                            put(senderId, it)
                        }
                    }
                }
            }
        }
    val today = LocalDate.now()
    val minuteOfDay = now.hour * 60 + now.minute
    val isoDay = today.dayOfWeek.value
    val daySeed = today.toEpochDay()
    val rhythm = coordinator.meStore.horizonRhythm
    val selfRoutine =
        MeRoutinePlacementResolver.resolve(
            config = rhythm,
            dayOfWeekIso1To7 = isoDay,
            localMinuteOfDay = minuteOfDay,
            nowMs = System.currentTimeMillis(),
            activeOverride = coordinator.meStore.activeDailyOverride,
        )
    val showSelfOnHorizon =
        peers.isNotEmpty() ||
            coordinator.meStore.hasCompletedFirstRunWizard ||
            rhythm.primaryPlaceId != null ||
            rhythm.homeBuildingId.isNotBlank()
    val selfIdentity =
        if (showSelfOnHorizon) {
            coordinator.mirrorVault.stateFlow.value.activeIdentity
                ?: coordinator.mirrorVault.loadOrDefaultIdentity()
        } else {
            null
        }
    val activeRitualWindow =
        deck.activeRitualWindow.isActive ||
            minuteOfDay in
                BroadcastsPolicy.MORNING_START_MIN until BroadcastsPolicy.MORNING_END_MIN ||
            minuteOfDay >= BroadcastsPolicy.GOODNIGHT_START_MIN ||
            minuteOfDay < BroadcastsPolicy.GOODNIGHT_END_MIN
    val diegeticMomentKey =
        co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy.momentKeyFor(
            today.toString(),
            minuteOfDay,
        )
    val diegeticLit =
        diegeticMomentKey in coordinator.completedRitualMomentKeys ||
            diegeticMomentKey in coordinator.broadcastsStore.completedRitualWindowKeys
    return LivingHorizonUiState(
        expandFraction = coordinator.horizonExpandFraction,
        localMinuteOfDay = minuteOfDay,
        aloneTimeActive = coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive,
        activeRitualWindow = activeRitualWindow,
        peers = peers,
        broadcastItems = broadcastBubbles,
        broadcastSnippetsBySender = broadcastSnippets,
        parcelSession = coordinator.parcelSession,
        placeId = selfRoutine.neighborhoodId,
        selfActiveBuildingId = if (showSelfOnHorizon) selfRoutine.buildingId else null,
        selfMirrorIdentity = selfIdentity,
        panOffsetPt = coordinator.horizonPanOffsetPt,
        sessionSeed = daySeed,
        showDiegeticRitualObject = true,
        diegeticRitualLit = diegeticLit,
        diegeticRitualPublished = diegeticLit,
    )
}

@Composable
private fun rememberLiveHorizonActions(
    coordinator: SpatialShellCoordinator,
    chat: ChatSession?,
    reduceMotion: Boolean,
    onOpenPeer: (UUID) -> Unit,
    onOpenRitual: () -> Unit,
    onDiegeticRitualActivated: (co.fallsoft.vipi.horizon.DiegeticRitualActivation) -> Unit,
    onHaptic: () -> Unit,
): LivingHorizonActions =
    remember(coordinator, chat, reduceMotion, onOpenRitual, onDiegeticRitualActivated) {
        LivingHorizonActions(
            onPeerOrbTapped = { peerId -> resolveSpatialPeerUuid(peerId, chat)?.let(onOpenPeer) },
            onBroadcastClusterTapped = {
                onHaptic()
                coordinator.openBroadcasts()
            },
            onBroadcastSenderTapped = { senderId ->
                onHaptic()
                coordinator.openBroadcasts(focusedSenderId = senderId)
            },
            onLampTapped = {
                onHaptic()
                onOpenRitual()
            },
            onDiegeticRitualTapped = onDiegeticRitualActivated,
            onWayfinderShimmerTapped = { coordinator.openOmnibarWayfinder("") },
            onToggleHorizonStage = {
                onHaptic()
                if (coordinator.currentFloor == SpatialFloor.PLUS_0_5_HORIZON)
                    coordinator.jumpToChats()
                else coordinator.unfoldToHorizon()
            },
            onPanOffsetChanged = { coordinator.updateHorizonPanOffset(it) },
            parcelActions =
                HorizonParcelActions(
                    onUnwrap = { coordinator.unwrapParcel(reduceMotion) },
                    onSelectCard = { coordinator.selectParcelCard(it) },
                    onTryCard = { coordinator.tryParcelCard(it) },
                    onDismissPermanently = { coordinator.dismissParcelPermanently() },
                    onCompletePermanently = { coordinator.completeParcelPermanently() },
                    onAcknowledgeArchiveNote = { coordinator.acknowledgeParcelArchiveNote() },
                ),
        )
    }
