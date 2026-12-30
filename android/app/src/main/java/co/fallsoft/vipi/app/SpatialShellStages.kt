package co.fallsoft.vipi.app

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.alonetime.AloneTimeSanctuarySheet
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.Floor1BroadcastsActions
import co.fallsoft.vipi.broadcasts.Floor1BroadcastsScreen
import co.fallsoft.vipi.broadcasts.Floor1BroadcastsUiState
import co.fallsoft.vipi.broadcasts.GreetingRitualKind
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CircleBroadcastPublisher
import co.fallsoft.vipi.chat.CustomSoundPickerSheet
import co.fallsoft.vipi.chat.CustomSoundSheetScope
import co.fallsoft.vipi.chat.EditDisplayNameDialog
import co.fallsoft.vipi.chat.VipiLivingProfileData
import co.fallsoft.vipi.chat.VipiProfileSelfActions
import co.fallsoft.vipi.chat.VipiProfileShell
import co.fallsoft.vipi.chat.VipiProfileShellMode
import co.fallsoft.vipi.chat.rememberBroadcastVoicePostcardController
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.horizon.MeFirstRunWizardSurface
import co.fallsoft.vipi.immersion.EncounteredVocabStore
import co.fallsoft.vipi.immersion.GrammarCatalog
import co.fallsoft.vipi.immersion.GrammarLanguageDetection
import co.fallsoft.vipi.immersion.GrammarOverlayHost
import co.fallsoft.vipi.immersion.GrammarPacksStudioScreen
import co.fallsoft.vipi.immersion.GrammarSheetTarget
import co.fallsoft.vipi.immersion.GrammarZoomInlineSection
import co.fallsoft.vipi.immersion.grammarPinchZoom
import co.fallsoft.vipi.mebot.MeJournalGrammarHooks
import co.fallsoft.vipi.mebot.MeProductionPromptWord
import co.fallsoft.vipi.mebot.MeProductionReflectionConfig
import co.fallsoft.vipi.mebot.MeSpaceCallbacks
import co.fallsoft.vipi.mebot.MeSpaceScreen
import co.fallsoft.vipi.mebot.MeSpaceScreenSlots
import co.fallsoft.vipi.mebot.resolvePersonalFloorLabel
import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityMode
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.mirror.MirrorStudioSheet
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun rememberCoarseMinuteTickMs(): Long {
    val isActiveFloor = co.fallsoft.vipi.ui.LocalIsActiveSpatialFloor.current
    var tickMs by remember {
        androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis())
    }
    androidx.compose.runtime.LaunchedEffect(isActiveFloor) {
        if (!isActiveFloor) return@LaunchedEffect
        tickMs = System.currentTimeMillis()
        while (true) {
            val now = System.currentTimeMillis()
            val remainder = 60_000L - (now % 60_000L)
            delay(remainder.coerceIn(1_000L, 60_000L))
            tickMs = System.currentTimeMillis()
        }
    }
    return tickMs
}

@Composable
internal fun SpatialFloor1BroadcastsStage(
    coordinator: SpatialShellCoordinator,
    chat: ChatSession?,
    horizonUiState: LivingHorizonUiState,
    reduceMotion: Boolean,
    onOpenDirectReply: (UUID) -> Unit,
) {
    val store = coordinator.broadcastsStore
    val publishScope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val view = LocalView.current
    val nowMs = rememberCoarseMinuteTickMs()
    val deck = remember(store.localState, nowMs) { store.currentDeck(nowMs = nowMs) }
    val selfId = chat?.profile?.id?.toString() ?: "self"
    val selfName = chat?.profile?.displayName?.ifBlank { chat.profile?.username } ?: "You"
    val voiceMedia =
        rememberBroadcastVoicePostcardController(
            context = context,
            chat = chat,
            store = store,
            selfId = selfId,
            selfName = selfName,
            scope = publishScope,
        )

    Box(
        modifier =
            Modifier.fillMaxSize().testTag("spatial-floor1-broadcasts-stage").pointerInput(
                coordinator,
                reduceMotion,
            ) {
                var dragPx = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragPx = 0f },
                    onVerticalDrag = { _, amount -> dragPx += amount },
                    onDragEnd = {
                        val pt = dragPx.toDp().value.roundToInt()
                        if (pt < 0) {
                            val ticked =
                                coordinator.onVerticalPullRelease(
                                    pullDistancePt = pt,
                                    flingVelocityPtPerSec = pt * 3,
                                    gestureStartedAtTop = true,
                                    reduceMotion = reduceMotion,
                                )
                            if (ticked) VipiHaptics.selectionTick(view)
                        }
                        dragPx = 0f
                    },
                    onDragCancel = { dragPx = 0f },
                )
            }
    ) {
        Floor1BroadcastsScreen(
            state =
                Floor1BroadcastsUiState(
                    deck = deck,
                    keepsakeLedger = store.localState.ritualKeepsakes,
                    selfUserId = selfId,
                    nowMs = nowMs,
                    aloneTimeActive =
                        coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive,
                    initialFocusedSenderId = coordinator.focusedBroadcastSenderId,
                    horizonPeers = horizonUiState.peers,
                    placeId = horizonUiState.placeId,
                    peerPlaceIds = horizonUiState.peerPlaceIds,
                    syncErrorCode = store.lastSyncError,
                    playingVoiceBroadcastId = voiceMedia.playingBroadcastId,
                    voiceRecorderHooks = voiceMedia.hooks,
                    completedRitualKeys = store.completedRitualWindowKeys,
                ),
            actions =
                Floor1BroadcastsActions(
                    onReturnToHorizon = { coordinator.stepDownFromBroadcasts() },
                    onCardSeen = { store.markBroadcastSeen(it) },
                    onDismissSyncError = { store.recordSyncError(null) },
                    onSetRitualWindowLit = { momentKey, lit ->
                        if (lit) {
                            store.markRitualWindowCompleted(momentKey)
                            coordinator.completeContextualRitualMoment(momentKey)
                        } else if (store.isRitualWindowCompleted(momentKey)) {
                            store.toggleRitualWindowCompleted(momentKey)
                        }
                    },
                    onToggleVoicePlayback = { cardId ->
                        voiceMedia.togglePlayback(cardId, deck)
                    },
                    onSendPrivateDmReply = { broadcastId, replyText ->
                        store.routePrivateDmReply(broadcastId, replyText) { peerId, stub ->
                            val peerUuid =
                                resolveSpatialPeerUuid(peerId, chat) ?: return@routePrivateDmReply
                            val cleanReply = stub.replyText.trim()
                            if (cleanReply.isNotEmpty() && chat != null) {
                                val features =
                                    co.fallsoft.vipi.chat.buildBroadcastReplyFeatures(
                                        stub,
                                        peerUuid,
                                    )
                                if (features != null) {
                                    chat.sendWithFeatures(cleanReply, peerUuid, features)
                                } else {
                                    chat.send(cleanReply, peerUuid)
                                }
                                chat.requestSynchronize()
                                store.markDmReplyStubDispatched(stub.broadcastId)
                            }
                            onOpenDirectReply(peerUuid)
                        }
                    },
                    onPublishStatusNote = { rawText, emoji ->
                        val clean = store.sanitizeStatusDraft(rawText).first
                        publishScope.launch {
                            CircleBroadcastPublisher.publish(
                                chat,
                                store,
                                selfId,
                                selfName,
                                BroadcastInnerContent.StatusNote(
                                    text = clean,
                                    moodEmoji = emoji,
                                ),
                            )
                        }
                    },
                    onPublishVoicePostcard = { _, _ ->
                        voiceMedia.hooks.onPublishRecording()
                    },
                    onPublishRitual = { kind, sceneId, note ->
                        val content =
                            BroadcastInnerContent.GreetingRitual(
                                ritualKind = kind,
                                sceneId = sceneId.ifBlank { kind.defaultSceneId },
                                note = note,
                            )
                        publishScope.launch {
                            CircleBroadcastPublisher.publish(chat, store, selfId, selfName, content)
                        }
                    },
                    onReciprocateRitual = { kind: GreetingRitualKind, replyToId: String? ->
                        val content =
                            BroadcastInnerContent.GreetingRitual(
                                ritualKind = kind,
                                sceneId = kind.defaultSceneId,
                                inReplyToBroadcastId = replyToId,
                            )
                        publishScope.launch {
                            CircleBroadcastPublisher.publish(chat, store, selfId, selfName, content)
                        }
                    },
                ),
        )
    }
}

@Composable
internal fun SpatialFloorMinus1Stage(
    coordinator: SpatialShellCoordinator,
    chat: ChatSession?,
    isRtl: Boolean,
    onOpenPeer: (UUID) -> Unit,
) {
    val sanctuaryActive = coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive
    val colors =
        remember(coordinator.meStore.activeTheme, sanctuaryActive) {
            coordinator.meStore.activeTheme.resolveColors(sanctuaryDesaturated = sanctuaryActive)
        }
    val mirrorState by coordinator.mirrorVault.stateFlow.collectAsState()
    val restingIdentity =
        remember(mirrorState.activeIdentity) {
            (mirrorState.activeIdentity ?: coordinator.mirrorVault.loadOrDefaultIdentity()).copy(
                mode = MirrorIdentityMode.AVATAR
            )
        }
    val mirrorCatalog =
        remember(mirrorState.installedPackIds) { coordinator.mirrorVault.currentCatalog() }

    when (coordinator.minus1SideRoom) {
        FloorMinus1SideRoom.LEADING_MIRROR ->
            MirrorStudioSheet(
                vault = coordinator.mirrorVault,
                onClose = { coordinator.returnToCenterMe() },
                modifier = Modifier.testTag("spatial-floor-minus1-mirror"),
            )
        FloorMinus1SideRoom.TRAILING_ALONE_TIME ->
            Box(
                modifier =
                    Modifier.fillMaxSize().testTag("spatial-floor-minus1-alone-time").pointerInput(
                        coordinator,
                        isRtl,
                    ) {
                        var dxPx = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dxPx = 0f },
                            onHorizontalDrag = { _, amount -> dxPx += amount },
                            onDragEnd = {
                                coordinator.stepMinus1Horizontal(
                                    dxPx.toDp().value.roundToInt(),
                                    isRtl,
                                )
                                dxPx = 0f
                            },
                            onDragCancel = { dxPx = 0f },
                        )
                    }
            ) {
                val restingClips = remember {
                    listOf(MirrorActiveClipInstance(clipId = "stargaze"))
                }
                val motionEnabled = rememberVipiMotionEnabled()
                AloneTimeSanctuarySheet(
                    store = coordinator.aloneTimeStore,
                    theme = coordinator.meStore.activeTheme,
                    onBackToMe = { coordinator.returnToCenterMe() },
                    onForwardUnwindNoteToMe = { coordinator.saveOmnibarNoteToMe(it) },
                    restingCharacterContent = {
                        MirrorAvatarCanvas(
                            identity = restingIdentity,
                            catalog = mirrorCatalog,
                            surface = MirrorRenderSurface.MIRROR_STUDIO,
                            activeClips = restingClips,
                            reduceMotion = !motionEnabled,
                            showHybridCornerBadge = false,
                            stageOptions =
                                MirrorAvatarStageOptions(
                                    borderless = true,
                                    framing = MirrorFraming.PORTRAIT,
                                ),
                            modifier = Modifier.size(134.dp).clip(CircleShape),
                        )
                    },
                )
            }
        FloorMinus1SideRoom.CENTER_ME ->
            SpatialFloorMinus1CenterMeStage(
                coordinator = coordinator,
                chat = chat,
                isRtl = isRtl,
                sanctuaryActive = sanctuaryActive,
                colors = colors,
                onOpenPeer = onOpenPeer,
            )
    }
}

@Composable
private fun SpatialFloorMinus1CenterMeStage(
    coordinator: SpatialShellCoordinator,
    chat: ChatSession?,
    isRtl: Boolean,
    sanctuaryActive: Boolean,
    colors: co.fallsoft.vipi.mebot.MeThemeResolvedColors,
    onOpenPeer: (UUID) -> Unit,
) {
    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(colors.canvas)
                .statusBarsPadding()
                .testTag("spatial-floor-minus1-me")
                .pointerInput(coordinator, isRtl) {
                    var dxPx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dxPx = 0f },
                        onHorizontalDrag = { _, amount -> dxPx += amount },
                        onDragEnd = {
                            coordinator.stepMinus1Horizontal(
                                dxPx.toDp().value.roundToInt(),
                                isRtl,
                            )
                            dxPx = 0f
                        },
                        onDragCancel = { dxPx = 0f },
                    )
                }
    ) {
        val view = LocalView.current
        val density = LocalDensity.current
        val reduceMotion = !rememberVipiMotionEnabled()
        val meListState = rememberLazyListState()
        val meTopTolerancePx =
            remember(density) {
                with(density) {
                    SpatialFloorTransitionEngine.ME_TOP_SCROLL_TOLERANCE_PT.dp.roundToPx()
                }
            }
        val isMeAtTop: () -> Boolean = {
            meListState.firstVisibleItemIndex == 0 &&
                meListState.firstVisibleItemScrollOffset <= meTopTolerancePx
        }
        val meNestedScrollConnection =
            remember(coordinator, meListState, density, reduceMotion, meTopTolerancePx) {
                createFloorMinus1NestedScrollConnection(
                    coordinator = coordinator,
                    isAtTop = isMeAtTop,
                    isAtBottom = { !meListState.canScrollForward },
                    pxToPt = { px -> with(density) { px.toDp().value.roundToInt() } },
                    reduceMotion = reduceMotion,
                    onHapticTick = { VipiHaptics.selectionTick(view) },
                )
            }
        val meHeaderModifier =
            rememberFloorMinus1HeaderPullModifier(
                coordinator = coordinator,
                meListState = meListState,
                isMeAtTop = isMeAtTop,
                reduceMotion = reduceMotion,
                onHapticTick = { VipiHaptics.selectionTick(view) },
            )
        val meTopPullOffsetPxProvider: () -> Float =
            remember(coordinator, density, reduceMotion) {
                {
                    if (reduceMotion) 0f
                    else with(density) { (coordinator.meExitPullFraction * 28f).dp.toPx() }
                }
            }
        val mirrorState by coordinator.mirrorVault.stateFlow.collectAsState()
        val portraitIdentity =
            remember(mirrorState.activeIdentity) {
                (mirrorState.activeIdentity ?: coordinator.mirrorVault.loadOrDefaultIdentity())
                    .copy(mode = MirrorIdentityMode.AVATAR)
            }
        val mirrorCatalog =
            remember(mirrorState.installedPackIds) { coordinator.mirrorVault.currentCatalog() }
        var editingSelfDisplayName by remember { mutableStateOf(false) }
        val meGrammar = rememberMeJournalGrammarController(coordinator.meStore.targetLanguage)
        val meProductionReflection =
            rememberMeProductionReflectionConfig(
                chat = chat,
                targetLanguage = coordinator.meStore.targetLanguage,
            )
        val ownProfile = chat?.profile
        val personalLabel =
            remember(ownProfile?.displayName) {
                resolvePersonalFloorLabel(ownProfile?.displayName)
            }
        val selfLivingData = rememberSelfLivingProfileData(ownProfile, coordinator.meStore)
        MeSpaceScreen(
            store = coordinator.meStore,
            sanctuaryActive = sanctuaryActive,
            callbacks =
                MeSpaceCallbacks(
                    onStepLeadingMirror = {
                        coordinator.openMinus1SideRoom(FloorMinus1SideRoom.LEADING_MIRROR)
                    },
                    onStepTrailingAloneTime = {
                        coordinator.openMinus1SideRoom(FloorMinus1SideRoom.TRAILING_ALONE_TIME)
                    },
                    onOpenPeerChat = { rawPeer ->
                        resolveSpatialPeerUuid(rawPeer, chat)?.let(onOpenPeer)
                    },
                    onSelectDirectoryDestination = { coordinator.routeMeDirectoryDestination(it) },
                    onReturnToChats = { coordinator.jumpToChats() },
                    journalGrammarHooks = meGrammar.hooks,
                    productionReflection = meProductionReflection,
                ),
            modifier = Modifier.fillMaxSize(),
            timelineListState = meListState,
            nestedScrollConnection = meNestedScrollConnection,
            topPullOffsetPxProvider = meTopPullOffsetPxProvider,
            headerModifier = meHeaderModifier,
            personalLabel = personalLabel,
            slots =
                MeSpaceScreenSlots(
                    wizardContent = {
                        MeFirstRunWizardSurface(
                            store = coordinator.meStore,
                            colors = colors,
                            mirrorVault = coordinator.mirrorVault,
                            personalLabel = personalLabel,
                            onOpenYourLook = {
                                coordinator.openMinus1SideRoom(FloorMinus1SideRoom.LEADING_MIRROR)
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
                    portraitBadgeContent = {
                        MirrorAvatarCanvas(
                            identity = portraitIdentity,
                            catalog = mirrorCatalog,
                            surface = MirrorRenderSurface.MIRROR_STUDIO,
                            activeClips = emptyList(),
                            reduceMotion = true,
                            showHybridCornerBadge = false,
                            stageOptions =
                                MirrorAvatarStageOptions(
                                    borderless = false,
                                    framing = MirrorFraming.PORTRAIT,
                                ),
                            modifier = Modifier.size(40.dp).clip(CircleShape),
                        )
                    },
                    profileHeaderContent = {
                        VipiProfileShell(
                            mode =
                                VipiProfileShellMode.Self(
                                    profile = selfLivingData,
                                    actions =
                                        VipiProfileSelfActions(
                                            onEditDisplayName = {
                                                if (chat != null && !chat.isGuest) {
                                                    editingSelfDisplayName = true
                                                }
                                            },
                                            onOpenYourLook = {
                                                coordinator.openMinus1SideRoom(
                                                    FloorMinus1SideRoom.LEADING_MIRROR
                                                )
                                            },
                                            onOpenRhythmWizard = {
                                                coordinator.meStore.openSetupWizard()
                                            },
                                            onOpenAloneTime = {
                                                coordinator.openMinus1SideRoom(
                                                    FloorMinus1SideRoom.TRAILING_ALONE_TIME
                                                )
                                            },
                                            onOpenSettings = {
                                                coordinator.meStore.openDirectory()
                                            },
                                        ),
                                ),
                            avatarHeroContent = {
                                MirrorAvatarCanvas(
                                    identity = portraitIdentity,
                                    catalog = mirrorCatalog,
                                    surface = MirrorRenderSurface.MIRROR_STUDIO,
                                    activeClips = emptyList(),
                                    reduceMotion = true,
                                    showHybridCornerBadge = false,
                                    stageOptions =
                                        MirrorAvatarStageOptions(
                                            borderless = false,
                                            framing = MirrorFraming.PORTRAIT,
                                        ),
                                    modifier = Modifier.size(70.dp).clip(CircleShape),
                                )
                            },
                        )
                    },
                ),
        )
        if (editingSelfDisplayName && chat != null) {
            EditDisplayNameDialog(chat) { editingSelfDisplayName = false }
        }
        GrammarOverlayHost(
            target = meGrammar.fullTarget,
            onDismiss = meGrammar.onDismiss,
            conversationTarget = coordinator.meStore.targetLanguage,
            onShrinkToInline = meGrammar.onShrinkToInline,
        )
    }
}

@Composable
private fun rememberSelfLivingProfileData(
    ownProfile: co.fallsoft.vipi.chat.ChatProfile?,
    meStore: co.fallsoft.vipi.mebot.MeSpaceStore,
): VipiLivingProfileData =
    remember(ownProfile, meStore.horizonRhythm) {
        val nowTime = java.time.LocalTime.now()
        val placeId = meStore.horizonRhythm.primaryPlaceId
        val place =
            if (placeId != null || meStore.activeDailyOverride != null) {
                meStore.effectiveHorizonPlaceDisplayName()
            } else null
        VipiLivingProfileData(
            id = ownProfile?.id ?: UUID(0L, 0L),
            displayName = ownProfile?.displayName?.ifBlank { ownProfile.username } ?: "You",
            username = ownProfile?.username,
            isGuest = ownProfile?.isGuest == true,
            placeId = placeId,
            localMinuteOfDay = nowTime.hour * 60 + nowTime.minute,
            placeLabel = place,
            rhythmLabel =
                meStore.horizonRhythm.daytimeAnchor.wire.replace('_', ' ').replaceFirstChar {
                    it.titlecase()
                },
        )
    }

private class MeJournalGrammarController(
    val hooks: MeJournalGrammarHooks,
    val fullTarget: GrammarSheetTarget?,
    val onDismiss: () -> Unit,
    val onShrinkToInline: (() -> Unit)?,
)

@Composable
private fun rememberMeProductionReflectionConfig(
    chat: ChatSession?,
    targetLanguage: String,
): MeProductionReflectionConfig {
    val scope = rememberCoroutineScope()
    val vocabRevision = EncounteredVocabStore.revision
    var words by remember { mutableStateOf<List<MeProductionPromptWord>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(chat?.profile?.id, targetLanguage, vocabRevision) {
        val session =
            chat
                ?: run {
                    words = emptyList()
                    return@LaunchedEffect
                }
        val vault =
            session.streakVault
                ?: run {
                    words = emptyList()
                    return@LaunchedEffect
                }
        words =
            session.vaultWork.run {
                EncounteredVocabStore.readReadyToProduce(
                        vault = vault,
                        targetLanguage = targetLanguage,
                        limit = 3,
                    )
                    .map { ready ->
                        MeProductionPromptWord(
                            lemma = ready.lemma,
                            knownHint = null,
                            seenCount = ready.encounter.count,
                        )
                    }
            }
    }
    return remember(words, chat, targetLanguage) {
        MeProductionReflectionConfig(
            words = words,
            onNoteCommitted = { noteText ->
                val session = chat ?: return@MeProductionReflectionConfig
                val vault = session.streakVault ?: return@MeProductionReflectionConfig
                val sourceId = "me:${System.currentTimeMillis()}"
                scope.launch {
                    session.vaultWork.run {
                        EncounteredVocabStore.recordProducedText(
                            vault = vault,
                            sourceId = sourceId,
                            targetLanguage = targetLanguage,
                            text = noteText,
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun rememberMeJournalGrammarController(
    fallbackLanguage: String
): MeJournalGrammarController {
    var inlineEntryId by remember { mutableStateOf<String?>(null) }
    var fullTarget by remember { mutableStateOf<GrammarSheetTarget?>(null) }
    val grammarA11yLabel = stringResource(R.string.grammar_menu_action)
    val buildTarget: (String, String, Int, Int) -> GrammarSheetTarget =
        { entryId, text, zoom, tokIdx ->
            val lang =
                GrammarLanguageDetection.detectForMessage(
                    text = text,
                    preferredLanguage = null,
                    fallbackLanguage = fallbackLanguage,
                )
            GrammarSheetTarget(
                messageId = "me:$entryId",
                text = text,
                language = lang,
                initialZoomLevel = zoom,
                initialTokIdx = tokIdx,
            )
        }
    val hooks =
        remember(inlineEntryId, fallbackLanguage, grammarA11yLabel) {
            MeJournalGrammarHooks(
                inlineEntryId = inlineEntryId,
                wrapEntry = { entryId, text, inlineExpanded, content ->
                    Box(
                        modifier =
                            Modifier.fillMaxWidth()
                                .grammarPinchZoom(
                                    currentLevel = if (inlineExpanded) 1 else 0,
                                    enabled = text.isNotBlank(),
                                    accessibilityLabel = grammarA11yLabel,
                                    onZoomLevelChange = { next ->
                                        when (next) {
                                            0 -> if (inlineEntryId == entryId) inlineEntryId = null
                                            1 -> inlineEntryId = entryId
                                            2 -> {
                                                inlineEntryId = entryId
                                                fullTarget = buildTarget(entryId, text, 2, -1)
                                            }
                                        }
                                    },
                                )
                    ) {
                        content()
                    }
                },
                inlineContent = { entryId, text ->
                    GrammarZoomInlineSection(
                        target =
                            remember(entryId, text, fallbackLanguage) {
                                buildTarget(entryId, text, 1, -1)
                            },
                        onExpandFull = { tokIdx ->
                            inlineEntryId = entryId
                            fullTarget = buildTarget(entryId, text, 2, tokIdx)
                        },
                        onCollapse = { if (inlineEntryId == entryId) inlineEntryId = null },
                        conversationTarget = fallbackLanguage,
                    )
                },
            )
        }
    val active = fullTarget
    return MeJournalGrammarController(
        hooks = hooks,
        fullTarget = active,
        onDismiss = { fullTarget = null },
        onShrinkToInline =
            if (active != null) {
                {
                    inlineEntryId = active.messageId.removePrefix("me:")
                    fullTarget = null
                }
            } else null,
    )
}

private fun rememberFloorMinus1HeaderPullModifier(
    coordinator: SpatialShellCoordinator,
    meListState: androidx.compose.foundation.lazy.LazyListState,
    isMeAtTop: () -> Boolean,
    reduceMotion: Boolean,
    onHapticTick: () -> Unit,
): Modifier =
    Modifier.pointerInput(coordinator, meListState, reduceMotion) {
        var pullPx = 0f
        var startedAtTop = false
        detectVerticalDragGestures(
            onDragStart = {
                pullPx = 0f
                startedAtTop = isMeAtTop()
            },
            onVerticalDrag = { change, amount ->
                if (!startedAtTop) return@detectVerticalDragGestures
                val next = (pullPx + amount).coerceAtLeast(0f)
                if (!coordinator.meStore.shouldPresentSetupWizard && (next > 0f || pullPx > 0f)) {
                    change.consume()
                    pullPx = next
                    coordinator.onTopPullChanged(
                        pullDistancePt = pullPx.toDp().value.roundToInt(),
                        gestureStartedAtTop = startedAtTop,
                    )
                }
            },
            onDragEnd = {
                val pt = pullPx.toDp().value.roundToInt()
                if (pt > 0) {
                    val ticked =
                        coordinator.onTopPullReleaseFromMe(
                            pullDownPt = pt,
                            flingVelocityPtPerSec = pt * 3,
                            isAtTop = startedAtTop,
                            reduceMotion = reduceMotion,
                        )
                    if (ticked) onHapticTick()
                } else {
                    coordinator.onTopPullChanged(0, startedAtTop)
                }
                pullPx = 0f
                startedAtTop = false
            },
            onDragCancel = {
                coordinator.onTopPullChanged(0, startedAtTop)
                pullPx = 0f
                startedAtTop = false
            },
        )
    }

private object BundledGrammarSamplePhrases {
    @Volatile private var cached: Map<String, String>? = null

    fun load(context: android.content.Context): Map<String, String> {
        cached?.let {
            return it
        }
        return synchronized(this) {
            cached
                ?: readFromAssets(context).also { loaded ->
                    if (loaded.isNotEmpty()) cached = loaded
                }
        }
    }

    private fun readFromAssets(context: android.content.Context): Map<String, String> {
        val raw =
            try {
                context.assets.open("tutorial/coffee-lesson.json").bufferedReader().use {
                    it.readText()
                }
            } catch (error: Exception) {
                android.util.Log.w(
                    "SpatialShell",
                    "Failed to load bundled grammar sample phrases: ${error.javaClass.simpleName}",
                )
                return emptyMap()
            }
        return parseLessonPhrases(raw)
    }

    private fun parseLessonPhrases(rawJson: String): Map<String, String> {
        val languages =
            try {
                org.json.JSONObject(rawJson).optJSONObject("languages")
            } catch (error: Exception) {
                android.util.Log.w(
                    "SpatialShell",
                    "Invalid bundled grammar sample phrase JSON: ${error.javaClass.simpleName}",
                )
                return emptyMap()
            } ?: return emptyMap()
        val map = HashMap<String, String>(72)
        val keys = languages.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val text = languages.optJSONObject(key)?.optString("text")?.trim()
            if (!text.isNullOrEmpty()) map[key] = text
        }
        return map
    }
}

private val ATLAS_GRAMMAR_FALLBACK_PHRASES: Map<String, String> =
    mapOf(
        "es" to "Buenos días, ¿cómo estás hoy?",
        "fr" to "Bonjour, comment vas-tu aujourd'hui ?",
        "de" to "Guten Morgen, wie geht es dir heute?",
        "it" to "Buongiorno, come stai oggi?",
        "pt" to "Bom dia, como você está hoje?",
        "ja" to "おはようございます。今日は元気ですか。",
        "zh" to "早上好，你今天怎么样？",
        "ko" to "안녕하세요, 오늘 기분이 어때요?",
        "ar" to "صباح الخير، كيف حالك اليوم؟",
        "ru" to "Доброе утро, как у тебя сегодня дела?",
        "hi" to "सुप्रभात, आज आप कैसे हैं?",
        "sw" to "Habari za asubuhi, hali yako leo?",
    )

internal fun buildAtlasGrammarLabTarget(
    targetLanguage: String,
    bundledPhrases: Map<String, String> = emptyMap(),
): GrammarSheetTarget {
    val canonical = GrammarCatalog.canonicalGrammarLanguage(targetLanguage)
    val lessonKey = if (canonical == "nb") "no" else canonical
    val bundledCandidate = bundledPhrases[lessonKey]?.trim()?.takeIf { it.isNotEmpty() }
    val richFallback = ATLAS_GRAMMAR_FALLBACK_PHRASES[canonical]
    val nativePhrase =
        when {
            richFallback != null &&
                (bundledCandidate == null || bundledCandidate.split(Regex("\\s+")).size <= 2) ->
                richFallback
            bundledCandidate != null -> bundledCandidate
            else -> richFallback
        }
    if (nativePhrase != null) {
        return GrammarSheetTarget(
            messageId = "atlas-grammar-lab:$canonical",
            text = nativePhrase,
            language = canonical,
        )
    }
    return GrammarSheetTarget(
        messageId = "atlas-grammar-lab:en",
        text = "Good morning, how are you today?",
        language = "en",
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpatialAuxiliarySheetHost(
    destination: SpatialAuxiliaryDestination?,
    chat: ChatSession?,
    targetLanguage: String,
    knownLanguage: String = "en",
    meStore: co.fallsoft.vipi.mebot.MeSpaceStore? = null,
    aloneTimeStore: co.fallsoft.vipi.alonetime.AloneTimeLocalStore? = null,
    onDismiss: () -> Unit,
) {
    val active = destination ?: return
    if (active == SpatialAuxiliaryDestination.GRAMMAR) {
        val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
        val bundledPhrases = remember(context) { BundledGrammarSamplePhrases.load(context) }
        GrammarPacksStudioScreen(
            targetLanguage = targetLanguage,
            knownLanguage = knownLanguage,
            onDismiss = onDismiss,
            fallbackPhraseForLang = { lang ->
                val canonical = GrammarCatalog.canonicalGrammarLanguage(lang)
                val lessonKey = if (canonical == "nb") "no" else canonical
                ATLAS_GRAMMAR_FALLBACK_PHRASES[canonical]
                    ?: bundledPhrases[lessonKey]?.trim()?.takeIf { it.isNotEmpty() }
            },
        )
        return
    }
    when (active) {
        SpatialAuxiliaryDestination.CUSTOM_SOUNDS ->
            if (chat?.streakVault != null) {
                CustomSoundPickerSheet(
                    chat = chat,
                    vault = chat.streakVault!!,
                    sheetScope = CustomSoundSheetScope.Personal,
                    onDismiss = onDismiss,
                )
            }
        SpatialAuxiliaryDestination.ETIQUETTE ->
            if (chat?.streakVault != null) {
                EtiquetteWizardModalSheet(
                    chat = chat,
                    vault = chat.streakVault!!,
                    meStore = meStore,
                    aloneTimeStore = aloneTimeStore,
                    onDismiss = onDismiss,
                )
            }
        else -> Unit
    }
}

internal fun resolveSpatialPeerUuid(rawPeer: String, chat: ChatSession?): UUID? {
    val trimmed = rawPeer.trim().removePrefix("@")
    val directUuid =
        try {
            UUID.fromString(trimmed)
        } catch (_: IllegalArgumentException) {
            null
        }
    if (directUuid != null) return directUuid
    return chat
        ?.contacts
        ?.values
        ?.firstOrNull {
            it.username.equals(trimmed, ignoreCase = true) ||
                it.displayName.equals(trimmed, ignoreCase = true)
        }
        ?.id
}

private fun createFloorMinus1NestedScrollConnection(
    coordinator: SpatialShellCoordinator,
    isAtTop: () -> Boolean,
    isAtBottom: () -> Boolean,
    pxToPt: (Float) -> Int,
    reduceMotion: Boolean,
    onHapticTick: () -> Unit,
): NestedScrollConnection =
    object : NestedScrollConnection {
        private var activeTopPullPx = 0f
        private var activeBottomPullPx = 0f
        private var startedAtTop = false

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            if (activeTopPullPx > 0f && available.y < 0f) {
                val consumed = maxOf(available.y, -activeTopPullPx)
                activeTopPullPx = (activeTopPullPx + consumed).coerceAtLeast(0f)
                coordinator.onTopPullChanged(pxToPt(activeTopPullPx), startedAtTop)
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
            if (available.y > 0f && isAtTop() && activeBottomPullPx == 0f) {
                startedAtTop = true
                activeTopPullPx += available.y
                coordinator.onTopPullChanged(pxToPt(activeTopPullPx), true)
                return Offset(0f, available.y)
            }
            if (available.y < 0f && isAtBottom() && activeTopPullPx == 0f) {
                activeBottomPullPx += -available.y
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (activeTopPullPx > 0f) {
                val ticked =
                    coordinator.onTopPullReleaseFromMe(
                        pullDownPt = pxToPt(activeTopPullPx),
                        flingVelocityPtPerSec = pxToPt(available.y),
                        isAtTop = startedAtTop,
                        reduceMotion = reduceMotion,
                    )
                if (ticked) onHapticTick()
                activeTopPullPx = 0f
                startedAtTop = false
                return available
            }
            if (activeBottomPullPx > 0f) {
                val ticked =
                    coordinator.onBottomUpPullReleaseFromMe(
                        pullUpDistancePt = pxToPt(activeBottomPullPx),
                        flingVelocityPtPerSec = pxToPt(available.y),
                        isAtBottom = isAtBottom(),
                        reduceMotion = reduceMotion,
                    )
                if (ticked) onHapticTick()
                activeBottomPullPx = 0f
                return available
            }
            return Velocity.Zero
        }
    }
