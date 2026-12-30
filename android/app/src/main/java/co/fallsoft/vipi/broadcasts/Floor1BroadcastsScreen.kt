package co.fallsoft.vipi.broadcasts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import co.fallsoft.vipi.R
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonForegroundBuildingPainter
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSceneInput
import co.fallsoft.vipi.horizon.HorizonSceneLayout
import co.fallsoft.vipi.horizon.LivingHorizonActions
import co.fallsoft.vipi.horizon.LivingHorizonCanvas
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

/** Immutable UI projection driving Floor `+1` Full-View Broadcasts over Full-Screen Horizon. */
internal data class Floor1BroadcastsUiState(
    val deck: BroadcastDeckResult,
    val keepsakeLedger: RitualKeepsakeLedger = RitualKeepsakeLedger(),
    val selfUserId: String = "self",
    val nowMs: Long = System.currentTimeMillis(),
    val localZoneId: String = ZoneId.systemDefault().id,
    val aloneTimeActive: Boolean = false,
    val playingVoiceBroadcastId: String? = null,
    val initialComposerOpen: Boolean = false,
    val initialFocusedSenderId: String? = null,
    val horizonPeers: List<HorizonPeerPresence> = emptyList(),
    val placeId: String = HorizonFlattenedWorldPainter.DEFAULT_PLACE_ID,
    val peerPlaceIds: List<String> = emptyList(),
    val peerPlaceLabels: Map<String, String> = emptyMap(),
    val syncErrorCode: String? = null,
    val voiceRecorderHooks: VoicePostcardRecorderHooks? = null,
    val completedRitualKeys: Set<String> = emptySet(),
) {
    val localMinuteOfDay: Int
        get() {
            val zone =
                try {
                    ZoneId.of(localZoneId)
                } catch (_: Exception) {
                    ZoneId.of("UTC")
                }
            val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
            return zdt.hour * 60 + zdt.minute
        }
}

/** User interaction callbacks emitted by [Floor1BroadcastsScreen]. */
internal data class Floor1BroadcastsActions(
    val onReturnToHorizon: () -> Unit = {},
    val onCardSeen: (String) -> Unit = {},
    val onDismissSyncError: () -> Unit = {},
    val onSendPrivateDmReply: (String, String) -> Unit = { _, _ -> },
    val onToggleVoicePlayback: (String) -> Unit = {},
    val onPublishStatusNote: (String, String?) -> Unit = { _, _ -> },
    val onPublishVoicePostcard: (Long, List<Int>) -> Unit = { _, _ -> },
    val onPublishRitual: (GreetingRitualKind, String, String?) -> Unit = { _, _, _ -> },
    val onReciprocateRitual: (GreetingRitualKind, String?) -> Unit = { _, _ -> },
    val onSetRitualWindowLit: (String, Boolean) -> Unit = { _, _ -> },
)

internal data class BroadcastToolbarContact(
    val senderId: String,
    val displayName: String,
    val avatarSlot: Int,
    val cardIndex: Int,
    val hasUnseen: Boolean,
)

/**
 * Floor `+1` Full-View Broadcasts overlaid cleanly onto the **Full-Screen Living Horizon** with a
 * tactile bottom "toolbar"-style contact dock, direct upward speech-tail tethering the active
 * postcard to the spotlighted character on the street above, and `> 12:1` warm serif readability.
 *
 * Daily Rituals are completely stripped from Floor `+1` (surfacing contextually on Floor `0`).
 */
@Composable
private fun rememberStageApronColors(meadowArgb: Long, zenithArgb: Long): Pair<Color, Color> =
    remember(meadowArgb, zenithArgb) {
        val meadow = Color(meadowArgb)
        val zenith = Color(zenithArgb)
        val apronTop =
            Color(
                red = (meadow.red * 0.56f + zenith.red * 0.22f).coerceIn(0.08f, 0.36f),
                green = (meadow.green * 0.58f + zenith.green * 0.22f).coerceIn(0.09f, 0.38f),
                blue = (meadow.blue * 0.54f + zenith.blue * 0.28f).coerceIn(0.11f, 0.42f),
                alpha = 1f,
            )
        val apronBottom =
            Color(
                red = (apronTop.red * 0.52f).coerceIn(0.05f, 0.20f),
                green = (apronTop.green * 0.54f).coerceIn(0.05f, 0.22f),
                blue = (apronTop.blue * 0.62f).coerceIn(0.07f, 0.26f),
                alpha = 1f,
            )
        apronTop to apronBottom
    }

@Composable
private fun BroadcastsStatusBarAppearanceEffect(isDarkSky: Boolean) {
    val view = LocalView.current
    val dialogWindow = remember(view) { (view.parent as? DialogWindowProvider)?.window }
    co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect(isDarkHeader = isDarkSky)
    if (dialogWindow != null) {
        co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect(
            isDarkHeader = isDarkSky,
            window = dialogWindow,
        )
    }
}

@Composable
internal fun Floor1BroadcastsScreen(
    state: Floor1BroadcastsUiState,
    actions: Floor1BroadcastsActions,
    modifier: Modifier = Modifier,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isActiveFloor = co.fallsoft.vipi.ui.LocalIsActiveSpatialFloor.current
    var composerOpen by remember { mutableStateOf(state.initialComposerOpen) }
    LaunchedEffect(isActiveFloor, state.initialFocusedSenderId) {
        if (!isActiveFloor || state.initialFocusedSenderId != null) {
            composerOpen = false
        }
    }
    val cards = remember(state.deck) { DailyRitualMomentPolicy.floor1BroadcastCards(state.deck) }
    val initialPage =
        remember(cards, state.initialFocusedSenderId) {
            state.initialFocusedSenderId
                ?.let { DailyRitualMomentPolicy.cardIndexForSender(cards, it) }
                ?.takeIf { it >= 0 } ?: 0
        }
    val pagerState =
        rememberPagerState(
            initialPage = initialPage,
            pageCount = { cards.size.coerceAtLeast(1) },
        )
    LaunchedEffect(state.initialFocusedSenderId, cards.size) {
        val targetSender = state.initialFocusedSenderId ?: return@LaunchedEffect
        val targetIdx = DailyRitualMomentPolicy.cardIndexForSender(cards, targetSender)
        if (targetIdx in cards.indices && targetIdx != pagerState.currentPage) {
            pagerState.scrollToPage(targetIdx)
        }
    }

    val toolbarContacts =
        remember(cards, state.selfUserId) { buildBroadcastToolbarContacts(cards, state.selfUserId) }
    val effectiveHorizonPeers =
        remember(state.horizonPeers, toolbarContacts) {
            if (state.horizonPeers.isNotEmpty()) state.horizonPeers
            else synthesizeHorizonPeersFromContacts(toolbarContacts)
        }
    val activeCard = cards.getOrNull(pagerState.currentPage)
    val focusedSenderId = activeCard?.let {
        DailyRitualMomentPolicy.senderIdForCard(it, state.selfUserId)
    }

    LaunchedEffect(isActiveFloor, pagerState.settledPage, cards.size) {
        if (!isActiveFloor) return@LaunchedEffect
        val card = cards.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
        actions.onCardSeen(card.cardId)
    }

    val prevCardLabel = stringResource(R.string.broadcasts_prev_card_a11y)
    val nextCardLabel = stringResource(R.string.broadcasts_next_card_a11y)
    val jumpToPage: (Int) -> Unit = { idx ->
        if (idx in cards.indices) {
            VipiHaptics.selectionTick(view)
            scope.launch {
                if (motionEnabled)
                    pagerState.animateScrollToPage(idx, animationSpec = VipiMotion.Smooth)
                else pagerState.scrollToPage(idx)
            }
        }
    }

    BoxWithConstraints(
        modifier =
            modifier.fillMaxSize().semantics {
                if (cards.size > 1) {
                    val a11yActions = ArrayList<CustomAccessibilityAction>(2)
                    if (pagerState.currentPage > 0) {
                        a11yActions.add(
                            CustomAccessibilityAction(prevCardLabel) {
                                jumpToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                                true
                            }
                        )
                    }
                    if (pagerState.currentPage < cards.lastIndex) {
                        a11yActions.add(
                            CustomAccessibilityAction(nextCardLabel) {
                                jumpToPage(
                                    (pagerState.currentPage + 1).coerceAtMost(cards.lastIndex)
                                )
                                true
                            }
                        )
                    }
                    customActions = a11yActions
                }
            }
    ) {
        Floor1BroadcastsSceneContent(
            state = state,
            actions = actions,
            scene =
                Floor1SceneParams(
                    fullWidthPt = maxWidth.value.coerceAtLeast(240f),
                    fullHeightPt = maxHeight.value.coerceAtLeast(480f),
                    cards = cards,
                    toolbarContacts = toolbarContacts,
                    effectiveHorizonPeers = effectiveHorizonPeers,
                    focusedSenderId = focusedSenderId,
                    pagerState = pagerState,
                    composerOpen = composerOpen,
                    motionEnabled = motionEnabled,
                    onComposerOpenChange = { composerOpen = it },
                    onJumpToPage = jumpToPage,
                ),
        )
    }
}

private data class Floor1SceneParams(
    val fullWidthPt: Float,
    val fullHeightPt: Float,
    val cards: List<BroadcastDeckCard>,
    val toolbarContacts: List<BroadcastToolbarContact>,
    val effectiveHorizonPeers: List<HorizonPeerPresence>,
    val focusedSenderId: String?,
    val pagerState: PagerState,
    val composerOpen: Boolean,
    val motionEnabled: Boolean,
    val onComposerOpenChange: (Boolean) -> Unit,
    val onJumpToPage: (Int) -> Unit,
)

@Composable
private fun Floor1BroadcastsSceneContent(
    state: Floor1BroadcastsUiState,
    actions: Floor1BroadcastsActions,
    scene: Floor1SceneParams,
) {
    val view = LocalView.current
    val darkTheme = vipiPalette().canvas.luminance() < 0.5f
    val stageHeightPt = Floor1ChromePolicy.resolveStageHeightPt(scene.fullHeightPt)
    val horizonLayout =
        remember(
            scene.fullWidthPt,
            stageHeightPt,
            state.localMinuteOfDay,
            scene.effectiveHorizonPeers,
            darkTheme,
        ) {
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = scene.fullWidthPt,
                    viewportHeightPt = stageHeightPt,
                    expandFraction = 1f,
                    localMinuteOfDay = state.localMinuteOfDay,
                    darkTheme = darkTheme,
                    peers = scene.effectiveHorizonPeers,
                )
            )
        }
    val orderedPlaces =
        remember(state.placeId, state.peerPlaceIds) {
            HorizonFlattenedWorldPainter.distinctNormalizedPlaceIds(
                state.placeId,
                state.peerPlaceIds,
            )
        }
    val effectiveTimezoneStops =
        remember(orderedPlaces) {
            HorizonForegroundBuildingPainter.centeredCyclicTimezoneStops(
                emptyList(),
                orderedPlaces,
            )
        }
    val isDarkSky =
        remember(
            darkTheme,
            horizonLayout.skyWash.zenithArgb,
            horizonLayout.skyWash.phase,
            effectiveTimezoneStops,
            state.localMinuteOfDay,
        ) {
            Floor1ChromePolicy.isDarkHorizonSky(
                darkTheme = darkTheme,
                singleSkyZenithArgb = horizonLayout.skyWash.zenithArgb,
                singleSkyPhase = horizonLayout.skyWash.phase,
                timezoneStops = effectiveTimezoneStops,
                localMinuteOfDay = state.localMinuteOfDay,
            )
        }
    BroadcastsStatusBarAppearanceEffect(isDarkSky = isDarkSky)
    val todayIso = remember { java.time.LocalDate.now().toString() }
    val momentKey =
        remember(todayIso, state.localMinuteOfDay) {
            co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy.momentKeyFor(
                todayIso,
                state.localMinuteOfDay,
            )
        }
    var localLitOverride by remember(momentKey) { mutableStateOf<Boolean?>(null) }
    val isPublishedForWindow = momentKey in state.completedRitualKeys
    val isRitualLit = localLitOverride ?: isPublishedForWindow
    val activeRitualWindow =
        remember(state.deck.activeRitualWindow, state.localMinuteOfDay) {
            state.deck.activeRitualWindow.isActive ||
                state.localMinuteOfDay in
                    BroadcastsPolicy.MORNING_START_MIN until BroadcastsPolicy.MORNING_END_MIN ||
                state.localMinuteOfDay >= BroadcastsPolicy.GOODNIGHT_START_MIN ||
                state.localMinuteOfDay < BroadcastsPolicy.GOODNIGHT_END_MIN
        }
    val horizonUiState =
        LivingHorizonUiState(
            expandFraction = 1f,
            fullFillHeightDp = stageHeightPt,
            localMinuteOfDay = state.localMinuteOfDay,
            aloneTimeActive = state.aloneTimeActive,
            activeRitualWindow = activeRitualWindow,
            peers = scene.effectiveHorizonPeers,
            focusedPeerId = scene.focusedSenderId,
            showInSpaceBroadcastStrip = false,
            placeId = state.placeId,
            peerPlaceIds = state.peerPlaceIds,
            showDiegeticRitualObject = true,
            diegeticRitualLit = isRitualLit,
            diegeticRitualPublished = isPublishedForWindow,
            diegeticRitualTopInsetPt = 58f,
        )
    val handleDiegeticActivation: (co.fallsoft.vipi.horizon.DiegeticRitualActivation) -> Unit =
        { act ->
            localLitOverride = act.nextLit
            actions.onSetRitualWindowLit(act.momentKey, act.nextLit)
            if (act.shouldPublish) {
                val kind =
                    GreetingRitualKind.fromWire(act.ritualKindWire) ?: GreetingRitualKind.MORNING
                actions.onPublishRitual(kind, act.sceneId, null)
            }
        }
    val anchorXFrac =
        rememberStageForegroundAnchorXFrac(
            scene.fullWidthPt,
            horizonUiState,
            horizonLayout,
            state.placeId,
            state.peerPlaceIds,
            scene.focusedSenderId,
        )
    val (apronTop, apronBottom) =
        rememberStageApronColors(
            meadowArgb = horizonLayout.skyWash.foregroundMeadowArgb,
            zenithArgb = horizonLayout.skyWash.zenithArgb,
        )
    val apronBrush =
        remember(apronTop, apronBottom) { Brush.verticalGradient(listOf(apronTop, apronBottom)) }
    Box(Modifier.fillMaxSize()) {
        Floor1StageBackdrop(
            apronTop = apronTop,
            apronBrush = apronBrush,
            stageMeltHeightDp = (stageHeightPt * 0.10f).dp,
            horizonUiState = horizonUiState,
            cards = scene.cards,
            motionEnabled = scene.motionEnabled,
            pauseHorizonAmbient = scene.pagerState.isScrollInProgress,
            onJumpToPage = scene.onJumpToPage,
            onDiegeticRitualTapped = handleDiegeticActivation,
            onLampTapped = {
                handleDiegeticActivation(
                    co.fallsoft.vipi.horizon.HorizonDiegeticRitualPolicy.toggleActivation(
                        currentlyLit = isRitualLit,
                        alreadyPublishedForWindow = isPublishedForWindow,
                        localDateIso = todayIso,
                        localMinuteOfDay = state.localMinuteOfDay,
                    )
                )
            },
            onReturnToHorizon = actions.onReturnToHorizon,
        )
        Floor1FloatingTopChrome(
            placeLabel =
                resolvePlaceDisplayName(
                    state.placeId,
                    scene.focusedSenderId,
                    state.peerPlaceLabels,
                ),
            minuteOfDay = state.localMinuteOfDay,
            onReturnToHorizon = {
                VipiHaptics.selectionTick(view)
                actions.onReturnToHorizon()
            },
            modifier = Modifier.align(Alignment.TopCenter),
        )
        Floor1BottomOverlayDock(
            state = state,
            actions = actions,
            dockState =
                Floor1DockState(
                    cards = scene.cards,
                    toolbarContacts = scene.toolbarContacts,
                    focusedSenderId = scene.focusedSenderId,
                    pagerState = scene.pagerState,
                    anchorXFrac = anchorXFrac,
                    composerOpen = scene.composerOpen,
                    motionEnabled = scene.motionEnabled,
                    stagePillBottomPt =
                        Floor1ChromePolicy.computePromenadePillBottomYPt(stageHeightPt),
                    onComposerOpenChange = scene.onComposerOpenChange,
                    onSelectContact = { scene.onJumpToPage(it.cardIndex) },
                    onToggleComposer = {
                        VipiHaptics.selectionTick(view)
                        scene.onComposerOpenChange(!scene.composerOpen)
                    },
                ),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private data class Floor1DockState(
    val cards: List<BroadcastDeckCard>,
    val toolbarContacts: List<BroadcastToolbarContact>,
    val focusedSenderId: String?,
    val pagerState: PagerState,
    val anchorXFrac: Float,
    val composerOpen: Boolean,
    val motionEnabled: Boolean,
    val stagePillBottomPt: Float,
    val onComposerOpenChange: (Boolean) -> Unit,
    val onSelectContact: (BroadcastToolbarContact) -> Unit,
    val onToggleComposer: () -> Unit,
)

@Composable
private fun Floor1BottomOverlayDock(
    state: Floor1BroadcastsUiState,
    actions: Floor1BroadcastsActions,
    dockState: Floor1DockState,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp().value }
    val dockTopPaddingDp =
        if (imeVisible) 8f
        else (dockState.stagePillBottomPt + 2f - statusBarTopDp).coerceAtLeast(8f)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = dockTopPaddingDp.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 10.dp),
    ) {
        val voiceError = state.voiceRecorderHooks?.errorMessage?.takeIf { it.isNotBlank() }
        Floor1SyncErrorBanner(
            visible = !state.syncErrorCode.isNullOrBlank() || voiceError != null,
            message = voiceError,
            motionEnabled = dockState.motionEnabled,
            onDismiss = {
                actions.onDismissSyncError()
                state.voiceRecorderHooks?.onClearError?.invoke()
            },
        )
        Box(
            contentAlignment = if (imeVisible) Alignment.BottomCenter else Alignment.TopCenter,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = dockState.composerOpen,
                enter = VipiMotion.bannerEnter(dockState.motionEnabled),
                exit = VipiMotion.bannerExit(dockState.motionEnabled),
            ) {
                BroadcastComposerCard(
                    onPublishStatusNote = { text, emoji ->
                        actions.onPublishStatusNote(text, emoji)
                        dockState.onComposerOpenChange(false)
                    },
                    onPublishVoicePostcard = { dur, wave ->
                        actions.onPublishVoicePostcard(dur, wave)
                        dockState.onComposerOpenChange(false)
                    },
                    onDismiss = { dockState.onComposerOpenChange(false) },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    voiceRecorderHooks = state.voiceRecorderHooks,
                )
            }
            if (!dockState.composerOpen) {
                if (dockState.cards.isEmpty()) {
                    Floor1CalmHorizonEmptyDockCard(
                        onOpenComposer = { dockState.onComposerOpenChange(true) },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Floor1PointerTetherBeam(
                            anchorXFrac = dockState.anchorXFrac,
                            showTether = dockState.focusedSenderId != null,
                        )
                        Floor1BroadcastCardPager(
                            pagerState = dockState.pagerState,
                            cards = dockState.cards,
                            toolbarContacts = dockState.toolbarContacts,
                            state = state,
                            actions = actions,
                            motionEnabled = dockState.motionEnabled,
                        )
                    }
                }
            }
        }
        Floor1BroadcastBottomToolbar(
            contacts = dockState.toolbarContacts,
            focusedSenderId = dockState.focusedSenderId,
            composerOpen = dockState.composerOpen,
            onSelectContact = dockState.onSelectContact,
            onToggleComposer = dockState.onToggleComposer,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Composable
private fun Floor1SyncErrorBanner(
    visible: Boolean,
    message: String? = null,
    motionEnabled: Boolean,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF4B1D24L).copy(alpha = 0.92f))
                    .border(
                        1.dp,
                        Color(0xFFFFB4ABL).copy(alpha = 0.45f),
                        RoundedCornerShape(14.dp),
                    )
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Text(
                text = message ?: stringResource(R.string.broadcasts_sync_error_banner),
                color = Color(0xFFFFEDEAL),
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            val dismissA11y = stringResource(R.string.broadcasts_sync_error_dismiss_a11y)
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(36.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.Button
                            contentDescription = dismissA11y
                        }
                        .clickable { onDismiss() },
            ) {
                Text(text = "×", color = Color(0xFFFFEDEAL), fontSize = 16.sp)
            }
        }
    }
}

@Composable
private fun Floor1StageBackdrop(
    apronTop: Color,
    apronBrush: Brush,
    stageMeltHeightDp: androidx.compose.ui.unit.Dp,
    horizonUiState: LivingHorizonUiState,
    cards: List<BroadcastDeckCard>,
    motionEnabled: Boolean,
    pauseHorizonAmbient: Boolean,
    onJumpToPage: (Int) -> Unit,
    onDiegeticRitualTapped: (co.fallsoft.vipi.horizon.DiegeticRitualActivation) -> Unit,
    onLampTapped: () -> Unit,
    onReturnToHorizon: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().background(apronBrush)) {
        Box(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            LivingHorizonCanvas(
                state = horizonUiState,
                actions =
                    LivingHorizonActions(
                        onPeerOrbTapped = { tappedPeerId ->
                            val targetIdx =
                                DailyRitualMomentPolicy.cardIndexForSender(cards, tappedPeerId)
                            if (targetIdx >= 0) onJumpToPage(targetIdx)
                        },
                        onLampTapped = onLampTapped,
                        onDiegeticRitualTapped = onDiegeticRitualTapped,
                        onToggleHorizonStage = onReturnToHorizon,
                    ),
                reduceMotionOverride = !motionEnabled,
                forcePauseAmbient = pauseHorizonAmbient,
                modifier = Modifier.fillMaxWidth(),
            )
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(stageMeltHeightDp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.55f to apronTop.copy(alpha = 0.62f),
                                1f to apronTop,
                            )
                        )
            )
        }
    }
}

@Composable
private fun Floor1BroadcastCardPager(
    pagerState: PagerState,
    cards: List<BroadcastDeckCard>,
    toolbarContacts: List<BroadcastToolbarContact>,
    state: Floor1BroadcastsUiState,
    actions: Floor1BroadcastsActions,
    motionEnabled: Boolean,
) {
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(horizontal = 14.dp),
        pageSpacing = 12.dp,
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxWidth(),
    ) { pageIndex ->
        Box(
            modifier =
                Modifier.fillMaxWidth().graphicsLayer {
                    val offset =
                        ((pagerState.currentPage - pageIndex) +
                                pagerState.currentPageOffsetFraction)
                            .absoluteValue
                            .coerceIn(0f, 1f)
                    val s = if (motionEnabled) 1f - 0.03f * offset else 1f
                    scaleX = s
                    scaleY = s
                    alpha = 1f - 0.14f * offset
                }
        ) {
            val card = cards[pageIndex]
            val cardSender = DailyRitualMomentPolicy.senderIdForCard(card, state.selfUserId)
            val slot =
                toolbarContacts.firstOrNull { it.senderId == cardSender }?.avatarSlot
                    ?: (pageIndex % 12)
            Floor1TetheredBroadcastCardHost(
                card = card,
                state = state,
                actions = actions,
                avatarSlot = slot,
                placeClockSubtitle =
                    formatContactPlaceAndClock(
                        placeName =
                            resolvePlaceDisplayName(
                                state.placeId,
                                cardSender,
                                state.peerPlaceLabels,
                            ),
                        minuteOfDay = state.localMinuteOfDay,
                    ),
            )
        }
    }
}

@Composable
private fun Floor1FloatingTopChrome(
    placeLabel: String,
    minuteOfDay: Int,
    onReturnToHorizon: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val returnLabel = stringResource(R.string.broadcasts_return_horizon)
    val badgeText = Floor1ChromePolicy.formatSinglePlaceAndClock(placeLabel, minuteOfDay)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFFFCF7L).copy(alpha = 0.88f))
                    .border(1.dp, Color(0xFF241720L).copy(alpha = 0.14f), CircleShape)
                    .semantics {
                        role = Role.Button
                        contentDescription = returnLabel
                    }
                    .clickable(onClick = onReturnToHorizon),
        ) {
            Text(
                text = "⌄",
                color = Color(0xFF241720L),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Box(
            modifier =
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFFFFFCF7L).copy(alpha = 0.84f))
                    .border(
                        1.dp,
                        Color(0xFF241720L).copy(alpha = 0.12f),
                        RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            Text(
                text = badgeText,
                color = Color(0xFF241720L),
                fontFamily = FontFamily.Serif,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

/** Delicate warm plumb-line thread aligning the spotlighted friend to the postcard below. */
@Composable
private fun Floor1PointerTetherBeam(anchorXFrac: Float, showTether: Boolean) {
    if (!showTether) return
    val stationery = rememberPostcardStationeryPalette()
    Canvas(modifier = Modifier.fillMaxWidth().height(Floor1ChromePolicy.TETHER_HEIGHT_PT.dp)) {
        val tipX = (size.width * anchorXFrac).coerceIn(42.dp.toPx(), size.width - 42.dp.toPx())
        drawLine(
            brush =
                Brush.verticalGradient(
                    listOf(Color(0xFFFFE5A8L).copy(alpha = 0.25f), stationery.postmarkInk)
                ),
            start = Offset(tipX, 0f),
            end = Offset(tipX, size.height),
            strokeWidth = 1.4.dp.toPx(),
        )
        drawCircle(
            color = stationery.postmarkInk.copy(alpha = 0.85f),
            radius = 2.6.dp.toPx(),
            center = Offset(tipX, size.height - 1.dp.toPx()),
        )
    }
}

/** Floating capsule bottom "toolbar"-style contact face-strip + joyful `+ Post` trigger. */
@Composable
private fun Floor1BroadcastBottomToolbar(
    contacts: List<BroadcastToolbarContact>,
    focusedSenderId: String?,
    composerOpen: Boolean,
    onSelectContact: (BroadcastToolbarContact) -> Unit,
    onToggleComposer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val postLabel = stringResource(R.string.broadcasts_toolbar_new)
    val toolbarPlaceholder = stringResource(R.string.broadcasts_toolbar_placeholder)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFFFFFBF5L).copy(alpha = 0.95f))
                .border(1.dp, Color(0xFF241720L).copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        if (contacts.isEmpty()) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier =
                    Modifier.weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onToggleComposer)
                        .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = toolbarPlaceholder,
                    color = Color(0xFF6B5662L),
                    fontSize = 14.sp,
                    maxLines = 1,
                )
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                items(contacts.size) { idx ->
                    val contact = contacts[idx]
                    val isFocused = contact.senderId == focusedSenderId && !composerOpen
                    val ensemble =
                        HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(contact.avatarSlot)
                    val identity =
                        remember(ensemble) {
                            MirrorIdentityDescriptor(
                                revision = 1L,
                                speciesId = ensemble.speciesId,
                                parts = ensemble.parts,
                            )
                        }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier =
                            Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (isFocused) Color(0xFFFBE7DAL) else Color.Transparent
                                )
                                .border(
                                    width = if (isFocused) 1.4.dp else 0.dp,
                                    color =
                                        if (isFocused) Color(0xFFC4553FL).copy(alpha = 0.65f)
                                        else Color.Transparent,
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .semantics {
                                    role = Role.Tab
                                    contentDescription = contact.displayName
                                }
                                .clickable { onSelectContact(contact) }
                                .padding(
                                    start = 4.dp,
                                    end = if (isFocused) 12.dp else 4.dp,
                                    top = 4.dp,
                                    bottom = 4.dp,
                                ),
                    ) {
                        Box(
                            modifier =
                                Modifier.size(36.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (isFocused || contact.hasUnseen) 2.dp else 1.dp,
                                        color =
                                            if (isFocused || contact.hasUnseen) Color(0xFFC4553FL)
                                            else Color(0xFF241720L).copy(alpha = 0.16f),
                                        shape = CircleShape,
                                    )
                        ) {
                            MirrorAvatarCanvas(
                                identity = identity,
                                catalog = MirrorV3CatalogCodec.CORE_PACK_V3,
                                surface = MirrorRenderSurface.MIRROR_STUDIO,
                                activeClips = emptyList(),
                                reduceMotion = true,
                                showHybridCornerBadge = false,
                                stageOptions =
                                    MirrorAvatarStageOptions(
                                        borderless = true,
                                        framing = MirrorFraming.PORTRAIT,
                                    ),
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        if (isFocused) {
                            Text(
                                text = contact.displayName.substringBefore(' '),
                                color = Color(0xFF241720L),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (composerOpen) Color(0xFF241720L) else Color(0xFFC4553FL))
                    .semantics { role = Role.Button }
                    .clickable(onClick = onToggleComposer)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                text = if (composerOpen) "×" else "+ $postLabel",
                color = Color(0xFFFFFCF7L),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Floor1CalmHorizonEmptyDockCard(
    onOpenComposer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SkeuomorphicPostcardSurface(
        seedKey = "empty-calm-postcard",
        showCorrespondenceRules = true,
        modifier = modifier,
    ) { stationery ->
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.broadcasts_empty_title),
                color = stationery.ink,
                fontFamily = FontFamily.Serif,
                fontSize = 19.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(stationery.accent)
                        .semantics { role = Role.Button }
                        .clickable(onClick = onOpenComposer)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(
                    text = "+ " + stringResource(R.string.broadcasts_compose_action),
                    color = stationery.onAccent,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

internal fun buildBroadcastToolbarContacts(
    cards: List<BroadcastDeckCard>,
    selfUserId: String,
): List<BroadcastToolbarContact> {
    val bySender = LinkedHashMap<String, BroadcastToolbarContact>()
    cards.forEachIndexed { idx, card ->
        val (sid, name, unseen) =
            when (card) {
                is BroadcastDeckCard.MomentCard ->
                    Triple(
                        card.record.authenticatedSenderId,
                        card.record.senderDisplayName,
                        !card.record.isSeen,
                    )
                is BroadcastDeckCard.VoicePostcardCard ->
                    Triple(
                        card.record.authenticatedSenderId,
                        card.record.senderDisplayName,
                        !card.record.isSeen,
                    )
                is BroadcastDeckCard.StatusNoteCard ->
                    Triple(
                        card.record.authenticatedSenderId,
                        card.record.senderDisplayName,
                        !card.record.isSeen,
                    )
                is BroadcastDeckCard.RitualClusterCard,
                is BroadcastDeckCard.SundayDigestCard -> return@forEachIndexed
            }
        if (sid.isBlank() || sid == selfUserId) return@forEachIndexed
        val existing = bySender[sid]
        if (existing == null) {
            bySender[sid] =
                BroadcastToolbarContact(
                    senderId = sid,
                    displayName = name,
                    avatarSlot = bySender.size % 12,
                    cardIndex = idx,
                    hasUnseen = unseen,
                )
        } else if (unseen && !existing.hasUnseen) {
            bySender[sid] = existing.copy(hasUnseen = true)
        }
    }
    return bySender.values.toList()
}

private fun synthesizeHorizonPeersFromContacts(
    contacts: List<BroadcastToolbarContact>
): List<HorizonPeerPresence> {
    val zones =
        listOf(
            HorizonPresenceZone.CAFE,
            HorizonPresenceZone.PARK,
            HorizonPresenceZone.STUDY,
            HorizonPresenceZone.HOME,
        )
    return contacts.mapIndexed { idx, c ->
        HorizonPeerPresence(
            peerId = c.senderId,
            displayName = c.displayName,
            zone = zones[idx % zones.size],
            isWalkieReady = idx % 2 == 0,
            avatarSlot = c.avatarSlot,
        )
    }
}

private fun resolvePlaceDisplayName(
    defaultPlaceId: String,
    senderId: String?,
    peerPlaceLabels: Map<String, String>,
): String {
    if (senderId != null) {
        peerPlaceLabels[senderId]
            ?.takeIf { it.isNotBlank() }
            ?.let {
                return Floor1ChromePolicy.stripEmbeddedClock(it)
            }
    }
    HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(defaultPlaceId)?.name?.let {
        return Floor1ChromePolicy.stripEmbeddedClock(it)
    }
    return defaultPlaceId
        .substringAfterLast('/')
        .replace('_', ' ')
        .replaceFirstChar { it.titlecase(Locale.US) }
        .ifBlank { "Horizon" }
}

private fun formatContactPlaceAndClock(placeName: String, minuteOfDay: Int): String =
    Floor1ChromePolicy.formatSinglePlaceAndClock(placeName, minuteOfDay)

@Composable
private fun rememberStageForegroundAnchorXFrac(
    fullWidthPt: Float,
    horizonUiState: LivingHorizonUiState,
    horizonLayout: HorizonSceneLayout,
    placeId: String,
    peerPlaceIds: List<String>,
    focusedSenderId: String?,
): Float {
    val stageViewport =
        remember(fullWidthPt, horizonLayout.canvasHeightPt, placeId) {
            val sc = HorizonFlattenedWorldPainter.resolvePlaceScene(placeId)
            HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                canvasWidthPt = fullWidthPt,
                canvasHeightPt = horizonLayout.canvasHeightPt,
                expandFraction = 1f,
                viewBoxW = sc?.viewBoxW ?: 960f,
                viewBoxH = sc?.viewBoxH ?: 320f,
                sceneGroundY = sc?.groundY ?: 232f,
            )
        }
    val stageFgPlan =
        remember(horizonUiState, horizonLayout, stageViewport) {
            val places =
                HorizonFlattenedWorldPainter.distinctNormalizedPlaceIds(placeId, peerPlaceIds)
            HorizonForegroundBuildingPainter.buildForegroundPlan(
                state = horizonUiState,
                layout = horizonLayout,
                placeViewport = stageViewport,
                distinctPlaceIds = places,
                activeStudioScene = !horizonLayout.isCalmEmptyDaySky,
            )
        }
    return HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(
        horizonLayout,
        focusedSenderId,
        stageFgPlan.peerCharacterXOverrides,
    )
}
