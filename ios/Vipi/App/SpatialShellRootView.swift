import SwiftUI
import VipiCore

/// Callbacks bridging `SpatialShellCoordinator` actions into `HomeView`'s live `NavigationStack`.
struct SpatialShellHostCallbacks {
    var onOpenPeer: @MainActor (UUID) -> Void = { _ in }
    var onOpenSettings: @MainActor () -> Void = {}
    var onOpenCompose: @MainActor () -> Void = {}
    var onOpenGuestAccount: @MainActor () -> Void = {}
    var onTriggerQuietSync: @MainActor () -> Void = {}
}

/// Resting / continuously unfolding Floor `+0.5` Living Horizon band mounted at top of Floor `0`.
struct SpatialFloorZeroHorizonHeaderView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let callbacks: SpatialShellHostCallbacks
    var topSafeAreaInset: CGFloat? = nil
    var forcePauseAmbient: Bool = false

    var body: some View {
        HomeHorizonHeaderView(
            coordinator: coordinator,
            chat: chat,
            callbacks: callbacks,
            topSafeAreaInset: topSafeAreaInset,
            forcePauseAmbient: forcePauseAmbient
        )
    }
}

/// Bottom Universal Omnibar mounted at the bottom of Floor `0`.
struct SpatialFloorZeroOmnibarInsetView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let isRootPathEmpty: Bool
    let selectionMode: Bool
    @Binding var searchQuery: String

    var body: some View {
        if chat != nil, isRootPathEmpty, !selectionMode,
            coordinator.currentFloor == .zeroChats, coordinator.authTier != .signedOut
        {
            UniversalOmnibarAndAtlasView(
                model: coordinator.omnibar,
                theme: coordinator.meStore.activeTheme,
                sanctuaryActive: coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive,
                personalDisplayName: chat?.profile?.display_name,
                callbacks: UniversalOmnibarCallbacks(
                    onJumpToMe: { coordinator.jumpToMe() },
                    onSearchQueryChanged: { next in
                        coordinator.updateSearchQuery(next)
                        if searchQuery != next { searchQuery = next }
                    },
                    onOpenPeerChat: { coordinator.openOmnibarPeerChat($0) },
                    onExecuteInMe: { coordinator.executeOmnibarCommandInMe($0) },
                    onSaveNoteToMe: { coordinator.saveOmnibarNoteToMe($0) },
                    onOpenWayfinder: { coordinator.openOmnibarWayfinder($0) }
                )
            )
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("spatial-floor0-omnibar")
        }
    }
}

/// Root overlay and scroll bridge hosting Floor `-1`, Floor `+0.5`, Floor `+1`, and auxiliary sheets.
struct SpatialShellRootOverlayModifier: ViewModifier {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let userId: String?
    let isGuest: Bool
    let isRootPathEmpty: Bool
    var usesFullBleedHorizonHeader: Bool = false
    var targetLanguage: String? = nil
    var knownLanguage: String? = nil
    var allowCellularDownloads: Bool? = nil
    @Binding var searchQuery: String
    let callbacks: SpatialShellHostCallbacks

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.layoutDirection) private var layoutDirection
    @State private var activeAuxSheet: SpatialAuxiliaryDestination?
    @State private var activeTopOverscrollPt = 0
    @State private var activeBottomOverscrollPt = 0

    func body(content: Content) -> some View {
        let nonZeroFloorCovering = isRootPathEmpty && coordinator.currentFloor != .zeroChats
        content
            .accessibilityHidden(nonZeroFloorCovering)
            .onScrollGeometryChange(for: SpatialScrollMetrics.self) { geo in
                let offset = geo.contentOffset.y + geo.contentInsets.top
                let maxOffset = max(0, geo.contentSize.height - geo.containerSize.height)
                return SpatialScrollMetrics(
                    riverOffsetPt: Int(max(0, offset)),
                    topOverscrollPt: Int(max(0, -offset)),
                    bottomOverscrollPt: offset > maxOffset ? Int(offset - maxOffset) : 0
                )
            } action: { _, metrics in
                guard isRootPathEmpty, coordinator.currentFloor == .zeroChats else { return }
                if metrics.topOverscrollPt > 0 {
                    activeTopOverscrollPt = metrics.topOverscrollPt
                    coordinator.onTopPullChanged(
                        pullDistancePt: metrics.topOverscrollPt, gestureStartedAtTop: true,
                        riverScrollOffsetPt: 0)
                } else {
                    if activeTopOverscrollPt > 0 {
                        activeTopOverscrollPt = 0
                        coordinator.onTopPullChanged(
                            pullDistancePt: 0, gestureStartedAtTop: true, riverScrollOffsetPt: 0)
                    }
                    coordinator.onRiverScroll(
                        scrollOffsetPt: metrics.riverOffsetPt, reduceMotion: reduceMotion)
                }
                if metrics.bottomOverscrollPt > 0 {
                    activeBottomOverscrollPt = metrics.bottomOverscrollPt
                } else if activeBottomOverscrollPt > 0 {
                    activeBottomOverscrollPt = 0
                }
            }
            .onScrollPhaseChange { oldPhase, newPhase in
                guard isRootPathEmpty, coordinator.currentFloor == .zeroChats,
                    oldPhase == .interacting, newPhase != .interacting
                else { return }
                handleScrollRelease()
            }
            .overlay {
                if nonZeroFloorCovering {
                    if coordinator.currentFloor == .minus3PrivacyAccount {
                        SpatialUndergroundPrivacyFloorView(
                            coordinator: coordinator, chat: chat
                        )
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .move(edge: .bottom).combined(with: .opacity)
                        )
                    } else if coordinator.currentFloor == .minus2RoutineSounds {
                        SpatialUndergroundRoutineFloorView(
                            coordinator: coordinator, chat: chat
                        )
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .move(edge: .bottom).combined(with: .opacity)
                        )
                    } else if coordinator.currentFloor == .minus1Me {
                        SpatialFloorMinus1StageView(
                            coordinator: coordinator, chat: chat,
                            isRtl: layoutDirection == .rightToLeft, callbacks: callbacks,
                            targetLanguage: targetLanguage, knownLanguage: knownLanguage,
                            allowCellularDownloads: allowCellularDownloads
                        )
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .move(edge: .bottom).combined(with: .opacity)
                        )
                    } else if coordinator.currentFloor == .plus05Horizon {
                        SpatialHorizonFullStageView(
                            coordinator: coordinator, chat: chat,
                            reduceMotion: reduceMotion, callbacks: callbacks
                        )
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .move(edge: .top).combined(with: .opacity)
                        )
                    } else if coordinator.currentFloor == .plus1Broadcasts {
                        SpatialFloor1BroadcastsStageView(
                            coordinator: coordinator, chat: chat,
                            reduceMotion: reduceMotion, callbacks: callbacks
                        )
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .move(edge: .top).combined(with: .opacity)
                        )
                    }
                }
            }
            .animation(
                reduceMotion ? VipiMotion.reducedFade : .spring(response: 0.28, dampingFraction: 0.88),
                value: coordinator.currentFloor
            )
            .toolbar(
                (!isRootPathEmpty
                    || (coordinator.currentFloor == .zeroChats && !usesFullBleedHorizonHeader))
                    ? .visible : .hidden,
                for: .navigationBar
            )
            .onChange(of: "\(userId ?? "")|\(isGuest)", initial: true) { _, _ in
                coordinator.syncAuthTier(userId: userId, isGuest: isGuest)
            }
            .onChange(of: searchQuery) { _, next in coordinator.updateSearchQuery(next) }
            .onChange(of: isRootPathEmpty) { _, isEmpty in
                if !isEmpty && coordinator.currentFloor != .zeroChats {
                    coordinator.returnToChatsForNavigation()
                }
            }
            .onChange(of: coordinator.pendingAuxiliaryDestination) { _, destination in
                if destination != nil, let consumed = coordinator.consumePendingAuxiliaryDestination() {
                    handleAuxiliaryDestination(consumed)
                }
            }
            .onChange(of: coordinator.pendingOpenPeerId) { _, rawPeer in
                if rawPeer != nil, let consumed = coordinator.consumePendingOpenPeerId(),
                    let resolved = SpatialShellProjection.resolvePeerUUID(consumed, chat: chat)
                {
                    searchQuery = ""
                    callbacks.onOpenPeer(resolved)
                }
            }
            .fullScreenCover(item: $activeAuxSheet) { destination in
                SpatialAuxiliaryDestinationSheet(
                    destination: destination,
                    coordinator: coordinator,
                    chat: chat,
                    onClose: { activeAuxSheet = nil })
            }
    }

    private func handleScrollRelease() {
        if activeTopOverscrollPt > 0 {
            let pull = activeTopOverscrollPt
            activeTopOverscrollPt = 0
            if coordinator.onVerticalPullRelease(
                pullDistancePt: pull, flingVelocityPtPerSec: pull * 3,
                gestureStartedAtTop: true, riverScrollOffsetPt: 0, reduceMotion: reduceMotion
            ) {
                VipiHaptics.selectionChanged()
                callbacks.onTriggerQuietSync()
            }
        } else if activeBottomOverscrollPt > 0 {
            let pullUp = activeBottomOverscrollPt
            activeBottomOverscrollPt = 0
            if coordinator.onBottomUpPullReleaseToMe(
                pullUpDistancePt: pullUp, flingVelocityPtPerSec: -pullUp * 3,
                reduceMotion: reduceMotion
            ) {
                VipiHaptics.selectionChanged()
            }
        }
    }

    private func handleAuxiliaryDestination(_ destination: SpatialAuxiliaryDestination) {
        switch destination {
        case .grammar: activeAuxSheet = destination
        case .customSounds, .etiquette:
            coordinator.jumpToRoutineAndSounds()
        case .backup:
            coordinator.jumpToPrivacyAndAccount()
        case .shareTarget: activeAuxSheet = .shareTarget
        case .wayfinder: coordinator.jumpToMe(sideRoom: .centerMe)
        case .settings:
            coordinator.jumpToRoutineAndSounds()
        case .guestClaimAccount: callbacks.onOpenGuestAccount()
        }
    }
}

private struct SpatialScrollMetrics: Equatable {
    let riverOffsetPt: Int
    let topOverscrollPt: Int
    let bottomOverscrollPt: Int
}

private struct SpatialHorizonFullStageView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let reduceMotion: Bool
    let callbacks: SpatialShellHostCallbacks

    var body: some View {
        GeometryReader { proxy in
            let fullHeight = max(proxy.size.height - 88, 180)
            let uiState = SpatialShellProjection.buildHorizonUiState(
                coordinator: coordinator, chat: chat, fullFillHeightPt: fullHeight,
                expandOverride: max(coordinator.horizonExpandFraction, 0.35))
            let actions = SpatialShellProjection.buildHorizonActions(
                coordinator: coordinator,
                chat: chat,
                reduceMotion: reduceMotion,
                callbacks: callbacks,
                onDiegeticRitualTapped: {
                    SpatialShellProjection.toggleDiegeticRitualMoment(
                        coordinator: coordinator,
                        chat: chat,
                        minuteOfDay: uiState.localMinuteOfDay
                    )
                }
            )

            VStack(spacing: 0) {
                HStack {
                    if coordinator.authTier == .fullAccount {
                        Button {
                            VipiHaptics.selectionChanged()
                            _ = coordinator.openBroadcasts()
                        } label: {
                            Text("Broadcasts")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(VipiDesign.ink)
                                .padding(.horizontal, 14).frame(minHeight: 44)
                                .background(VipiDesign.surface.opacity(0.84), in: Capsule())
                        }
                        .buttonStyle(VipiPressStyle())
                    }
                    Spacer()
                    Button {
                        VipiHaptics.selectionChanged()
                        coordinator.jumpToChats()
                    } label: {
                        Text("Chats").font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink).padding(.horizontal, 14).frame(minHeight: 44)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 16).padding(.vertical, 6)

                LivingHorizonCanvas(state: uiState, actions: actions)
                HorizonParcelUnwrapView(session: coordinator.parcelSession, actions: actions.parcelActions)
                Spacer(minLength: 0)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(VipiDesign.canvas.ignoresSafeArea())
            .simultaneousGesture(
                DragGesture(minimumDistance: 16)
                    .onChanged { value in
                        guard
                            abs(value.translation.height)
                                > abs(value.translation.width)
                                * SpatialFloorTransitionEngine.verticalDominanceRatio
                        else { return }
                        coordinator.onTopPullChanged(
                            pullDistancePt: Int(value.translation.height),
                            gestureStartedAtTop: true, riverScrollOffsetPt: 0)
                    }
                    .onEnded { value in
                        guard
                            abs(value.translation.height)
                                > abs(value.translation.width)
                                * SpatialFloorTransitionEngine.verticalDominanceRatio
                        else {
                            coordinator.onTopPullChanged(
                                pullDistancePt: 0, gestureStartedAtTop: true, riverScrollOffsetPt: 0)
                            return
                        }
                        let dyPt = Int(value.translation.height)
                        let velPt = Int(value.predictedEndTranslation.height - value.translation.height) * 3
                        if coordinator.onVerticalPullRelease(
                            pullDistancePt: dyPt, flingVelocityPtPerSec: velPt,
                            gestureStartedAtTop: true, riverScrollOffsetPt: 0, reduceMotion: reduceMotion
                        ) {
                            VipiHaptics.selectionChanged()
                        }
                    }
            )
            .accessibilityIdentifier("spatial-floor-horizon-stage")
        }
    }
}

private struct SpatialFloor1BroadcastsStageView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let reduceMotion: Bool
    let callbacks: SpatialShellHostCallbacks
    @State private var voicePlayer = BroadcastVoicePostcardPlayer()

    var body: some View {
        let store = coordinator.broadcastsStore
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let deck = store.currentDeck(nowMs: nowMs)
        let horizonUi = SpatialShellProjection.buildHorizonUiState(coordinator: coordinator, chat: chat)
        let selfId = chat?.profile?.id.uuidString.lowercased() ?? store.selfUserId
        let selfName = chat?.profile?.display_name ?? store.selfDisplayName

        Floor1BroadcastsView(
            state: Floor1BroadcastsUiState(
                deck: deck, keepsakeLedger: store.localState.ritualKeepsakes,
                selfUserId: selfId, nowMs: nowMs,
                aloneTimeActive: coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive,
                playingVoiceBroadcastId: voicePlayer.playingBroadcastId,
                initialFocusedSenderId: coordinator.focusedBroadcastSenderId,
                horizonPeers: horizonUi.peers,
                placeId: horizonUi.placeId,
                peerPlaceIds: horizonUi.peerPlaceIds,
                syncError: voicePlayer.lastError ?? store.lastSyncError,
                diegeticRitualLit: horizonUi.diegeticRitualLit),
            actions: Floor1BroadcastsActions(
                onReturnToHorizon: {
                    voicePlayer.stop()
                    coordinator.stepDownFromBroadcasts()
                },
                onCardSeen: { store.markBroadcastSeen($0) },
                onSendPrivateDmReply: { broadcastId, replyText in
                    _ = store.routePrivateDmReply(broadcastId: broadcastId, replyText: replyText) { peerId, stub in
                        CircleBroadcastPublisher.dispatchPrivateDmReply(
                            peerId: peerId,
                            stub: stub,
                            chat: chat,
                            store: store
                        ) { uuid in
                            coordinator.returnToChatsForNavigation()
                            callbacks.onOpenPeer(uuid)
                        }
                    }
                },
                onToggleVoicePlayback: { broadcastId in
                    guard
                        let record = store.localState.activePayloads.values.first(where: {
                            $0.envelope.broadcastId == broadcastId
                        }),
                        case .voicePostcard(let postcard) = record.envelope.content
                    else { return }
                    voicePlayer.toggleOrDownloadAndPlay(
                        broadcastId: broadcastId,
                        postcard: postcard,
                        downloadCiphertext: CircleBroadcastPublisher.makeVoiceCiphertextDownloader(for: chat)
                    )
                },
                onPublishStatusNote: { rawText, emoji in
                    let clean = store.sanitizeStatusDraft(rawText).text
                    let content = BroadcastInnerContent.statusNote(StatusNotePayload(text: clean, moodEmoji: emoji))
                    Task { @MainActor in
                        await CircleBroadcastPublisher.publish(
                            content: content, chat: chat, store: store, selfId: selfId, selfName: selfName)
                    }
                },
                onPublishVoicePostcard: { _, _ in
                    store.setLastSyncError("voice_recording_required")
                },
                onPublishVoicePostcardMedia: { sourceURL, durationMs, waveform in
                    Task { @MainActor in
                        await CircleBroadcastPublisher.publishVoicePostcardMedia(
                            sourceURL: sourceURL,
                            durationMs: durationMs,
                            waveform: waveform,
                            chat: chat,
                            store: store,
                            selfId: selfId,
                            selfName: selfName
                        )
                    }
                },
                onPublishRitual: { kind, sceneId, note in
                    let scene = sceneId.isEmpty ? kind.defaultSceneId : sceneId
                    let content = BroadcastInnerContent.greetingRitual(
                        GreetingRitualPayload(ritualKind: kind, sceneId: scene, note: note))
                    Task { @MainActor in
                        await CircleBroadcastPublisher.publish(
                            content: content, chat: chat, store: store, selfId: selfId, selfName: selfName)
                    }
                },
                onPublishRitualAsync: { content, targetStore in
                    await CircleBroadcastPublisher.publish(
                        content: content, chat: chat, store: targetStore, selfId: selfId, selfName: selfName)
                },
                onReciprocateRitual: { kind, replyToId in
                    let content = BroadcastInnerContent.greetingRitual(
                        GreetingRitualPayload(
                            ritualKind: kind, sceneId: kind.defaultSceneId,
                            inReplyToBroadcastId: replyToId))
                    Task { @MainActor in
                        await CircleBroadcastPublisher.publish(
                            content: content, chat: chat, store: store, selfId: selfId, selfName: selfName)
                    }
                },
                onDiegeticRitualTapped: {
                    SpatialShellProjection.toggleDiegeticRitualMoment(
                        coordinator: coordinator,
                        chat: chat,
                        minuteOfDay: horizonUi.localMinuteOfDay
                    )
                },
                onDarkSkyStatusBarChanged: { isDark in
                    coordinator.setDarkStatusBar(isDark, for: .floor1Broadcasts)
                }
            )
        )
        .task {
            await CircleBroadcastPublisher.sync(chat: chat, store: store, force: true)
        }
        .simultaneousGesture(
            DragGesture(minimumDistance: 24).onEnded { value in
                let dyPt = Int(value.translation.height)
                guard dyPt < 0,
                    abs(value.translation.height)
                        > abs(value.translation.width)
                        * SpatialFloorTransitionEngine.verticalDominanceRatio
                else { return }
                let velPt = Int(value.predictedEndTranslation.height - value.translation.height) * 3
                if coordinator.onVerticalPullRelease(
                    pullDistancePt: dyPt, flingVelocityPtPerSec: velPt,
                    gestureStartedAtTop: true, reduceMotion: reduceMotion
                ) {
                    VipiHaptics.selectionChanged()
                }
            }
        )
        .onDisappear {
            voicePlayer.stop()
            coordinator.setDarkStatusBar(false, for: .floor1Broadcasts)
        }
        .accessibilityIdentifier("spatial-floor1-broadcasts-stage")
    }
}

struct SpatialFloorMinus1StageView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let isRtl: Bool
    let callbacks: SpatialShellHostCallbacks
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @State private var editingDisplayName = false
    @State private var meTimelineIsAtTop = true
    @State private var inlineMeGrammarEntryID: String?
    @State private var meGrammarSheetTarget: MeGrammarSheetTarget?
    @State private var readyToProduceWords: [MeProductionPromptWord] = []
    @State private var meProductionRevision = 0
    var targetLanguage: String? = nil
    var knownLanguage: String? = nil
    var allowCellularDownloads: Bool? = nil

    var body: some View {
        let sanctuaryActive = coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive
        let colors = coordinator.meStore.activeTheme.resolvedForAppearance(
            darkMode: colorScheme == .dark,
            sanctuaryDesaturated: sanctuaryActive
        )

        Group {
            switch coordinator.minus1SideRoom {
            case .leadingMirror:
                MirrorStudioSheet(vault: coordinator.mirrorVault, onClose: { coordinator.returnToCenterMe() })
                    .accessibilityIdentifier("spatial-floor-minus1-mirror")
            case .trailingAloneTime:
                AloneTimeSanctuaryHostView(
                    store: coordinator.aloneTimeStore,
                    theme: coordinator.meStore.activeTheme,
                    mirrorVault: coordinator.mirrorVault,
                    onBackToMe: { coordinator.returnToCenterMe() },
                    onForwardUnwindNoteToMe: { coordinator.saveOmnibarNoteToMe($0) }
                )
                .onAppear {
                    coordinator.setDarkStatusBar(true, for: .aloneTimeSanctuary)
                }
                .onDisappear {
                    coordinator.setDarkStatusBar(false, for: .aloneTimeSanctuary)
                }
                .gesture(
                    DragGesture(minimumDistance: 24).onEnded { value in
                        coordinator.stepMinus1Horizontal(dxPt: Int(value.translation.width), isRtl: isRtl)
                    }
                )
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier("spatial-floor-minus1-alone-time")
            case .centerMe:
                let rawIdentity = coordinator.mirrorVault.currentOrRandomIdentity()
                let avatarPortrait = MirrorIdentityDescriptor(
                    version: rawIdentity.version,
                    revision: rawIdentity.revision,
                    mode: .avatar,
                    speciesId: rawIdentity.speciesId,
                    parts: rawIdentity.parts,
                    tints: rawIdentity.tints,
                    fallbacks: rawIdentity.fallbacks,
                    phaseSeed: rawIdentity.phaseSeed
                )
                MeSpaceView(
                    store: coordinator.meStore, sanctuaryActive: sanctuaryActive,
                    personalDisplayName: chat?.profile?.display_name,
                    callbacks: meCenterCallbacks,
                    wizardView: AnyView(
                        MeFirstRunWizardView(
                            store: coordinator.meStore,
                            colors: colors,
                            mirrorVault: coordinator.mirrorVault,
                            userDisplayName: chat?.profile?.display_name,
                            onOpenYourLook: { coordinator.openMinus1SideRoom(.leadingMirror) }
                        )
                    ),
                    portraitBadge: AnyView(
                        MirrorAvatarCanvas(
                            identity: avatarPortrait,
                            catalog: coordinator.mirrorVault.currentCatalog(),
                            surface: .mirrorStudio,
                            activeClips: [],
                            explicitReduceMotion: true,
                            showHybridCornerBadge: false,
                            borderless: false,
                            framing: .portrait
                        )
                    ),
                    profileHeader: AnyView(
                        VipiProfileShellView(
                            mode: .self(
                                profile: selfLivingProfileData(),
                                actions: VipiProfileSelfActions(
                                    onEditDisplayName: {
                                        if chat != nil, chat?.isGuestAccount != true {
                                            editingDisplayName = true
                                        }
                                    },
                                    onOpenYourLook: { coordinator.openMinus1SideRoom(.leadingMirror) },
                                    onOpenRhythmWizard: { coordinator.meStore.openSetupWizard() },
                                    onOpenAloneTime: { coordinator.openMinus1SideRoom(.trailingAloneTime) },
                                    onOpenSettings: { coordinator.jumpToRoutineAndSounds() },
                                    onOpenDirectory: { coordinator.meStore.openDirectory() }
                                )
                            )
                        ) {
                            MirrorAvatarCanvas(
                                identity: avatarPortrait,
                                catalog: coordinator.mirrorVault.currentCatalog(),
                                surface: .mirrorStudio,
                                activeClips: [],
                                explicitReduceMotion: true,
                                showHybridCornerBadge: false,
                                borderless: false,
                                framing: .portrait
                            )
                        }
                        .simultaneousGesture(
                            DragGesture(minimumDistance: 12)
                                .onChanged { value in
                                    guard meTimelineIsAtTop,
                                        !coordinator.meStore.shouldPresentSetupWizard,
                                        value.translation.height > 0,
                                        abs(value.translation.height)
                                            > abs(value.translation.width)
                                            * SpatialFloorTransitionEngine.verticalDominanceRatio
                                    else { return }
                                    coordinator.onTopPullChanged(
                                        pullDistancePt: Int(value.translation.height),
                                        gestureStartedAtTop: meTimelineIsAtTop
                                    )
                                }
                                .onEnded { value in
                                    let dyPt = Int(value.translation.height)
                                    let velPt =
                                        Int(value.predictedEndTranslation.height - value.translation.height)
                                        * 3
                                    coordinator.onTopPullChanged(
                                        pullDistancePt: 0,
                                        gestureStartedAtTop: meTimelineIsAtTop
                                    )
                                    guard !coordinator.meStore.shouldPresentSetupWizard,
                                        SpatialFloorTransitionEngine.shouldExitMeByHeaderPullDown(
                                            dxPt: value.translation.width,
                                            dyPt: value.translation.height,
                                            isAtTop: meTimelineIsAtTop,
                                            sideRoom: coordinator.minus1SideRoom,
                                            flingVelocityPtPerSec: velPt
                                        )
                                    else { return }
                                    if coordinator.onTopPullReleaseFromMe(
                                        pullDownPt: dyPt,
                                        flingVelocityPtPerSec: velPt,
                                        isAtTop: meTimelineIsAtTop,
                                        reduceMotion: reduceMotion
                                    ) {
                                        VipiHaptics.selectionChanged()
                                    }
                                }
                        )
                    ),
                    journalNoteContent: { entry, entryColors in
                        AnyView(
                            MeJournalGrammarNoteView(
                                entry: entry,
                                colors: entryColors,
                                targetLanguage: targetLanguage ?? coordinator.meStore.engine.targetLanguage,
                                knownLanguage: knownLanguage ?? coordinator.meStore.engine.knownLanguage,
                                allowCellularDownloads: allowCellularDownloads
                                    ?? CellularDownloadPreference.isAllowed(),
                                inlineGrammarEntryID: $inlineMeGrammarEntryID,
                                grammarSheetTarget: $meGrammarSheetTarget
                            )
                        )
                    },
                    topPullFraction: coordinator.meExitPullFraction,
                    bottomPullFraction: coordinator.undergroundBottomPullFraction,
                    topScrollTolerancePt: SpatialFloorTransitionEngine.meTopScrollTolerancePt
                )
                .sheet(isPresented: $editingDisplayName) {
                    if let chat { EditDisplayNameSheet(chat: chat) }
                }
                .sheet(item: $meGrammarSheetTarget) { target in
                    GrammarSheetView(
                        text: target.text,
                        language: target.language,
                        messageID: "me-\(target.id)",
                        allowCellularDownloads: allowCellularDownloads ?? CellularDownloadPreference.isAllowed(),
                        onDismiss: { meGrammarSheetTarget = nil }
                    )
                }
                .background(colors.canvas.ignoresSafeArea())
                .gesture(
                    DragGesture(minimumDistance: 24).onEnded { value in
                        guard
                            SpatialFloorTransitionEngine.shouldStepMinus1Horizontal(
                                dxPt: value.translation.width,
                                dyPt: value.translation.height
                            )
                        else { return }
                        coordinator.stepMinus1Horizontal(dxPt: Int(value.translation.width), isRtl: isRtl)
                    }
                )
                .accessibilityIdentifier("spatial-floor-minus1-me")
                .task(id: meProductionTaskKey) {
                    await reloadReadyToProduceWords()
                }
            }
        }
        .onChange(of: chat?.profile?.id) { _, _ in
            inlineMeGrammarEntryID = nil
            meGrammarSheetTarget = nil
            readyToProduceWords = []
        }
    }

    private var effectiveMeTargetLanguage: String {
        targetLanguage ?? coordinator.meStore.engine.targetLanguage
    }

    private var meProductionTaskKey: String {
        "\(chat?.profile?.id.uuidString ?? "")|\(effectiveMeTargetLanguage)|\(meProductionRevision)"
    }

    private func reloadReadyToProduceWords() async {
        guard let chat, let vault = chat.vault else {
            readyToProduceWords = []
            return
        }
        let targetLang = effectiveMeTargetLanguage
        let vaultWork = chat.vaultWork
        let generation = vaultWork.currentGeneration
        let loaded = try? await vaultWork.run(expectedGeneration: generation) { () -> [MeProductionPromptWord] in
            let abort: () -> Bool = {
                Task.isCancelled || vaultWork.isClosed || vaultWork.currentGeneration != generation
            }
            guard !abort() else { throw CancellationError() }
            let entries = SpacedExposureStore.loadAll(vault, shouldAbort: abort)
            return SpacedExposureStore.wordsReadyToProduce(
                entries: entries,
                targetLanguage: targetLang,
                limit: 3
            ).map { entry in
                MeProductionPromptWord(
                    lemma: entry.lemma,
                    knownHint: entry.sourceLemma,
                    seenCount: entry.count
                )
            }
        }
        guard !Task.isCancelled else { return }
        readyToProduceWords = loaded ?? []
    }

    private func recordMeReflectionProduction(noteText: String) {
        guard let chat, let vault = chat.vault else { return }
        let targetLang = effectiveMeTargetLanguage
        let vaultWork = chat.vaultWork
        let generation = vaultWork.currentGeneration
        let provenanceID = "me:\(Int64(Date().timeIntervalSince1970 * 1000))"
        Task {
            _ = try? await vaultWork.run(expectedGeneration: generation) {
                let abort: () -> Bool = {
                    Task.isCancelled || vaultWork.isClosed || vaultWork.currentGeneration != generation
                }
                guard !abort() else { throw CancellationError() }
                try vault.transaction(shouldAbort: abort) {
                    try SpacedExposureStore.recordProducedWordsInTransaction(
                        vault,
                        targetLanguage: targetLang,
                        text: noteText,
                        provenanceID: provenanceID
                    )
                }
            }
            meProductionRevision &+= 1
        }
    }

    private var meCenterCallbacks: MeSpaceCallbacks {
        MeSpaceCallbacks(
            onStepLeadingMirror: { coordinator.openMinus1SideRoom(.leadingMirror) },
            onStepTrailingAloneTime: { coordinator.openMinus1SideRoom(.trailingAloneTime) },
            onOpenPeerChat: { rawPeer in
                if let uuid = SpatialShellProjection.resolvePeerUUID(rawPeer, chat: chat) {
                    coordinator.returnToChatsForNavigation()
                    callbacks.onOpenPeer(uuid)
                }
            },
            onSelectDirectoryDestination: { coordinator.routeMeDirectoryDestination($0) },
            onReturnToChats: { coordinator.jumpToChats() },
            onDescendToRoutine: { coordinator.jumpToRoutineAndSounds() },
            onTopPullChanged: { pullDownPt, isAtTop in
                coordinator.onTopPullChanged(
                    pullDistancePt: pullDownPt,
                    gestureStartedAtTop: isAtTop
                )
            },
            onTopPullRelease: { pullDownPt, velPt, isAtTop in
                coordinator.onTopPullReleaseFromMe(
                    pullDownPt: pullDownPt,
                    flingVelocityPtPerSec: velPt,
                    isAtTop: isAtTop,
                    reduceMotion: reduceMotion
                )
            },
            onBottomPullChanged: { pullUpPt, isAtBottom in
                coordinator.onUndergroundEdgePullChanged(
                    pullDownPt: 0,
                    pullUpPt: pullUpPt,
                    isAtTop: false,
                    isAtBottom: isAtBottom
                )
            },
            onBottomPullRelease: { pullUpPt, velPt, isAtBottom in
                coordinator.onBottomPullReleaseFromUnderground(
                    pullUpPt: pullUpPt,
                    flingVelocityPtPerSec: velPt,
                    isAtBottom: isAtBottom,
                    reduceMotion: reduceMotion
                )
            },
            onTimelineAtTopChanged: { isAtTop in
                meTimelineIsAtTop = isAtTop
            },
            productionReflection: MeProductionReflectionConfig(
                words: readyToProduceWords,
                onNoteCommitted: { noteText in
                    recordMeReflectionProduction(noteText: noteText)
                }
            )
        )
    }

    private func selfLivingProfileData() -> VipiLivingProfileData {
        let profile = chat?.profile
        let comps = Calendar.current.dateComponents([.hour, .minute], from: Date())
        let localMinute = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
        let placeId = coordinator.meStore.horizonRhythm.primaryPlaceId
        let place =
            (placeId != nil || coordinator.meStore.activeDailyOverride != nil)
            ? coordinator.meStore.effectiveHorizonPlaceDisplayName()
            : nil
        let rhythm = coordinator.meStore.horizonRhythm.daytimeAnchor.rawValue
            .replacingOccurrences(of: "_", with: " ")
            .capitalized
        return VipiLivingProfileData(
            id: profile?.id ?? UUID(uuidString: "00000000-0000-0000-0000-000000000000")!,
            displayName: profile?.display_name ?? String(localized: "You"),
            username: profile?.username,
            isGuest: profile?.isGuestPeer == true || chat?.isGuestAccount == true,
            placeId: placeId,
            localMinuteOfDay: localMinute,
            placeLabel: place,
            rhythmLabel: rhythm
        )
    }
}

private struct SpatialAuxiliaryDestinationSheet: View {
    let destination: SpatialAuxiliaryDestination
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let onClose: () -> Void

    var body: some View {
        Group {
            if destination == .shareTarget {
                PlaceAndRitualsStudioSheet(
                    meStore: coordinator.meStore,
                    mirrorVault: coordinator.mirrorVault,
                    chat: chat,
                    broadcastsStore: coordinator.broadcastsStore
                )
            } else {
                NavigationStack {
                    Group {
                        switch destination {
                        case .grammar: GrammarLabView()
                        case .customSounds: if let chat { CustomSoundSettingsView(chat: chat) }
                        case .etiquette: if let chat { EtiquetteRoutineSettingsView(chat: chat) }
                        case .backup: if let chat { HistoryBackupView(chat: chat) }
                        case .shareTarget, .settings, .guestClaimAccount, .wayfinder: EmptyView()
                        }
                    }
                    .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done", action: onClose) } }
                }
            }
        }
    }
}
