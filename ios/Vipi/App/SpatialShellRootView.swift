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
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        if chat != nil && coordinator.authTier != .signedOut {
            let uiState = SpatialShellProjection.buildHorizonUiState(
                coordinator: coordinator, chat: chat,
                compactedRiver: coordinator.horizonSnapshot.riverScrollOffsetPt >= 72)
            let actions = SpatialShellProjection.buildHorizonActions(
                coordinator: coordinator, chat: chat, reduceMotion: reduceMotion, callbacks: callbacks)
            VStack(spacing: 0) {
                LivingHorizonCanvas(state: uiState, actions: actions)
                HorizonParcelUnwrapView(session: coordinator.parcelSession, actions: actions.parcelActions)
            }
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 10)
                    .onChanged { value in
                        let dyPt = Int(value.translation.height)
                        if dyPt > 0 {
                            coordinator.onTopPullChanged(
                                pullDistancePt: dyPt, gestureStartedAtTop: true, riverScrollOffsetPt: 0)
                        }
                    }
                    .onEnded { value in
                        let dyPt = Int(value.translation.height)
                        let velPt = Int(value.predictedEndTranslation.height - value.translation.height) * 3
                        if coordinator.onVerticalPullRelease(
                            pullDistancePt: dyPt, flingVelocityPtPerSec: velPt,
                            gestureStartedAtTop: true, riverScrollOffsetPt: 0, reduceMotion: reduceMotion
                        ) {
                            VipiHaptics.selectionChanged()
                            callbacks.onTriggerQuietSync()
                        }
                    }
            )
            .accessibilityIdentifier("spatial-floor0-horizon-band")
        }
    }
}

/// Bottom Universal Omnibar + `[ ⊞ ]` Live Capability Atlas mounted at the bottom of Floor `0`.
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
                callbacks: UniversalOmnibarCallbacks(
                    onJumpToMe: { coordinator.jumpToMe() },
                    onSearchQueryChanged: { next in
                        coordinator.updateSearchQuery(next)
                        if searchQuery != next { searchQuery = next }
                    },
                    onOpenPeerChat: { coordinator.openOmnibarPeerChat($0) },
                    onExecuteInMe: { coordinator.executeOmnibarCommandInMe($0) },
                    onSaveNoteToMe: { coordinator.saveOmnibarNoteToMe($0) },
                    onOpenWayfinder: { coordinator.openOmnibarWayfinder($0) },
                    onSelectAtlasDestination: { coordinator.routeAtlasDestination($0) }
                )
            )
            .accessibilityIdentifier("spatial-floor0-omnibar")
        }
    }
}

/// Root overlay and scroll bridge hosting Floor `-1`, Floor `+0.5`, Floor `+1`, and Atlas sheets.
struct SpatialShellRootOverlayModifier: ViewModifier {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let userId: String?
    let isGuest: Bool
    let isRootPathEmpty: Bool
    @Binding var searchQuery: String
    let callbacks: SpatialShellHostCallbacks

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.layoutDirection) private var layoutDirection
    @State private var activeAuxSheet: SpatialAuxiliaryDestination?
    @State private var activeTopOverscrollPt = 0
    @State private var activeBottomOverscrollPt = 0

    func body(content: Content) -> some View {
        content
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
                    coordinator.onRiverScroll(
                        scrollOffsetPt: metrics.riverOffsetPt, reduceMotion: reduceMotion)
                }
                if metrics.bottomOverscrollPt > 0 {
                    activeBottomOverscrollPt = metrics.bottomOverscrollPt
                }
            }
            .onScrollPhaseChange { oldPhase, newPhase in
                guard isRootPathEmpty, coordinator.currentFloor == .zeroChats,
                    oldPhase == .interacting, newPhase != .interacting
                else { return }
                handleScrollRelease()
            }
            .overlay {
                if isRootPathEmpty && coordinator.currentFloor != .zeroChats {
                    SpatialNonZeroFloorContainerView(
                        coordinator: coordinator, chat: chat,
                        isRtl: layoutDirection == .rightToLeft,
                        reduceMotion: reduceMotion, callbacks: callbacks
                    )
                    .transition(.opacity)
                }
            }
            .toolbar(
                (!isRootPathEmpty || coordinator.currentFloor == .zeroChats) ? .visible : .hidden,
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
            .sheet(item: $activeAuxSheet) { destination in
                SpatialAuxiliaryDestinationSheet(
                    destination: destination, chat: chat,
                    wayfinderQuery: coordinator.pendingWayfinderQuery,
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
        case .grammar, .wayfinder: activeAuxSheet = destination
        case .customSounds, .etiquette, .backup:
            if chat != nil { activeAuxSheet = destination } else { callbacks.onOpenSettings() }
        case .shareTarget: callbacks.onOpenCompose()
        case .settings: callbacks.onOpenSettings()
        case .guestClaimAccount: callbacks.onOpenGuestAccount()
        }
    }
}

private struct SpatialScrollMetrics: Equatable {
    let riverOffsetPt: Int
    let topOverscrollPt: Int
    let bottomOverscrollPt: Int
}

private struct SpatialNonZeroFloorContainerView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let isRtl: Bool
    let reduceMotion: Bool
    let callbacks: SpatialShellHostCallbacks

    var body: some View {
        switch coordinator.currentFloor {
        case .zeroChats: EmptyView()
        case .plus05Horizon:
            SpatialHorizonFullStageView(
                coordinator: coordinator, chat: chat, reduceMotion: reduceMotion, callbacks: callbacks)
        case .plus1Broadcasts:
            SpatialFloor1BroadcastsStageView(
                coordinator: coordinator, chat: chat, reduceMotion: reduceMotion, callbacks: callbacks)
        case .minus1Me:
            SpatialFloorMinus1StageView(
                coordinator: coordinator, chat: chat, isRtl: isRtl, callbacks: callbacks)
        }
    }
}

private struct SpatialHorizonFullStageView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let reduceMotion: Bool
    let callbacks: SpatialShellHostCallbacks

    var body: some View {
        GeometryReader { proxy in
            let fullHeight = max(proxy.size.height - 88, 360)
            let uiState = SpatialShellProjection.buildHorizonUiState(
                coordinator: coordinator, chat: chat, fullFillHeightPt: fullHeight,
                expandOverride: max(coordinator.horizonExpandFraction, 0.35))
            let actions = SpatialShellProjection.buildHorizonActions(
                coordinator: coordinator, chat: chat, reduceMotion: reduceMotion, callbacks: callbacks)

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
            .gesture(
                DragGesture(minimumDistance: 16)
                    .onChanged { value in
                        coordinator.onTopPullChanged(
                            pullDistancePt: Int(value.translation.height),
                            gestureStartedAtTop: true, riverScrollOffsetPt: 0)
                    }
                    .onEnded { value in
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

    var body: some View {
        let store = coordinator.broadcastsStore
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let deck = store.currentDeck(nowMs: nowMs)
        let selfId = chat?.profile?.id.uuidString.lowercased() ?? store.selfUserId
        let selfName = chat?.profile?.display_name ?? store.selfDisplayName

        Floor1BroadcastsView(
            state: Floor1BroadcastsUiState(
                deck: deck, keepsakeLedger: store.localState.ritualKeepsakes,
                selfUserId: selfId, nowMs: nowMs,
                aloneTimeActive: coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive),
            actions: Floor1BroadcastsActions(
                onReturnToHorizon: { coordinator.stepDownFromBroadcasts() },
                onCardSeen: { store.markBroadcastSeen($0) },
                onSendPrivateDmReply: { broadcastId, replyText in
                    _ = store.routePrivateDmReply(broadcastId: broadcastId, replyText: replyText) { peerId, _ in
                        if let uuid = SpatialShellProjection.resolvePeerUUID(peerId, chat: chat) {
                            coordinator.returnToChatsForNavigation()
                            callbacks.onOpenPeer(uuid)
                        }
                    }
                },
                onPublishStatusNote: { rawText, emoji in
                    let clean = store.sanitizeStatusDraft(rawText).text
                    SpatialShellProjection.ingestLocalBroadcast(
                        store: store, selfId: selfId, selfName: selfName,
                        content: .statusNote(StatusNotePayload(text: clean, moodEmoji: emoji)))
                },
                onPublishVoicePostcard: { durationMs, waveform in
                    let clampedMs = min(max(durationMs, 1_000), 60_000)
                    let samples = waveform.isEmpty ? [28, 52, 64, 41] : waveform
                    SpatialShellProjection.ingestLocalBroadcast(
                        store: store, selfId: selfId, selfName: selfName,
                        content: .voicePostcard(
                            VoicePostcardPayload(
                                mediaBlobId: UUID().uuidString.lowercased(),
                                mediaSha256: String(repeating: "0", count: 64),
                                mimeType: "audio/ogg", durationMs: clampedMs,
                                waveformSamples: samples, transcriptHint: nil)))
                },
                onPublishRitual: { kind, sceneId, note in
                    let scene = sceneId.isEmpty ? kind.defaultSceneId : sceneId
                    SpatialShellProjection.ingestLocalBroadcast(
                        store: store, selfId: selfId, selfName: selfName,
                        content: .greetingRitual(
                            GreetingRitualPayload(ritualKind: kind, sceneId: scene, note: note)))
                },
                onReciprocateRitual: { kind, replyToId in
                    SpatialShellProjection.ingestLocalBroadcast(
                        store: store, selfId: selfId, selfName: selfName,
                        content: .greetingRitual(
                            GreetingRitualPayload(
                                ritualKind: kind, sceneId: kind.defaultSceneId,
                                inReplyToBroadcastId: replyToId)))
                }
            )
        )
        .gesture(
            DragGesture(minimumDistance: 24).onEnded { value in
                let dyPt = Int(value.translation.height)
                if dyPt < 0 {
                    let velPt = Int(value.predictedEndTranslation.height - value.translation.height) * 3
                    if coordinator.onVerticalPullRelease(
                        pullDistancePt: dyPt, flingVelocityPtPerSec: velPt,
                        gestureStartedAtTop: true, reduceMotion: reduceMotion
                    ) {
                        VipiHaptics.selectionChanged()
                    }
                }
            }
        )
        .accessibilityIdentifier("spatial-floor1-broadcasts-stage")
    }
}

private struct SpatialFloorMinus1StageView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let isRtl: Bool
    let callbacks: SpatialShellHostCallbacks

    var body: some View {
        let sanctuaryActive = coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive
        let colors = coordinator.meStore.activeTheme.resolveColors(sanctuaryDesaturated: sanctuaryActive)

        switch coordinator.minus1SideRoom {
        case .leadingMirror:
            MirrorStudioSheet(vault: coordinator.mirrorVault, onClose: { coordinator.returnToCenterMe() })
                .accessibilityIdentifier("spatial-floor-minus1-mirror")
        case .trailingAloneTime:
            AloneTimeSanctuaryView(
                store: coordinator.aloneTimeStore, theme: coordinator.meStore.activeTheme,
                trustedContacts: SpatialShellProjection.buildTrustedContacts(chat: chat),
                onBackToMe: { coordinator.returnToCenterMe() },
                onForwardUnwindNoteToMe: { coordinator.saveOmnibarNoteToMe($0) }
            )
            .gesture(
                DragGesture(minimumDistance: 24).onEnded { value in
                    coordinator.stepMinus1Horizontal(dxPt: Int(value.translation.width), isRtl: isRtl)
                }
            )
            .accessibilityIdentifier("spatial-floor-minus1-alone-time")
        case .centerMe:
            let rawIdentity =
                coordinator.mirrorVault.state.activeIdentity
                ?? coordinator.mirrorVault.loadOrDefaultIdentity()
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
                callbacks: MeSpaceCallbacks(
                    onStepLeadingMirror: { coordinator.openMinus1SideRoom(.leadingMirror) },
                    onStepTrailingAloneTime: { coordinator.openMinus1SideRoom(.trailingAloneTime) },
                    onOpenPeerChat: { rawPeer in
                        if let uuid = SpatialShellProjection.resolvePeerUUID(rawPeer, chat: chat) {
                            coordinator.returnToChatsForNavigation()
                            callbacks.onOpenPeer(uuid)
                        }
                    },
                    onSelectDirectoryDestination: { coordinator.routeMeDirectoryDestination($0) },
                    onReturnToChats: { coordinator.jumpToChats() }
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
                )
            )
            .background(colors.canvas.ignoresSafeArea())
            .gesture(
                DragGesture(minimumDistance: 24).onEnded { value in
                    coordinator.stepMinus1Horizontal(dxPt: Int(value.translation.width), isRtl: isRtl)
                }
            )
            .accessibilityIdentifier("spatial-floor-minus1-me")
        }
    }
}

private struct SpatialAuxiliaryDestinationSheet: View {
    let destination: SpatialAuxiliaryDestination
    let chat: ChatSession?
    let wayfinderQuery: String?
    let onClose: () -> Void

    var body: some View {
        NavigationStack {
            Group {
                switch destination {
                case .grammar: LanguageDownloadView()
                case .customSounds: if let chat { CustomSoundSettingsView(chat: chat) }
                case .etiquette: if let chat { EtiquetteRoutineSettingsView(chat: chat) }
                case .backup: if let chat { HistoryBackupView(chat: chat) }
                case .wayfinder:
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Wayfinder · Local Service · Not E2EE")
                            .font(.headline).foregroundStyle(VipiDesign.ink)
                        if let query = wayfinderQuery, !query.isEmpty {
                            Text(verbatim: query).font(.body).foregroundStyle(VipiDesign.secondary)
                        }
                        Spacer()
                    }
                    .padding(22)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .background(VipiDesign.canvas)
                case .shareTarget, .settings, .guestClaimAccount: EmptyView()
                }
            }
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done", action: onClose) } }
        }
    }
}

@MainActor
private enum SpatialShellProjection {
    static func buildHorizonUiState(
        coordinator: SpatialShellCoordinator,
        chat: ChatSession?,
        fullFillHeightPt: CGFloat = 540,
        compactedRiver: Bool = false,
        expandOverride: CGFloat? = nil
    ) -> LivingHorizonUiState {
        let comps = Calendar.current.dateComponents([.hour, .minute], from: Date())
        let minuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
        let zones: [HorizonPresenceZone] = [.cafe, .park, .home, .study, .work]
        let peers: [HorizonPeerPresence] =
            (chat?.threads ?? [])
            .filter { thread in
                guard let chat else { return false }
                return !chat.blockedPeers.contains(thread.peer) && !chat.isMessageRequest(thread.peer)
            }
            .prefix(8)
            .enumerated()
            .map { idx, thread in
                HorizonPeerPresence(
                    peerId: thread.peer.uuidString.lowercased(),
                    displayName: chat?.name(thread.peer) ?? String(thread.peer.uuidString.prefix(6)),
                    zone: zones[idx % zones.count], avatarSlot: idx)
            }
        let deck = coordinator.broadcastsStore.currentDeck()
        let bubbles = deck.horizonPreview.topSenderOrbs.enumerated().map { idx, orb in
            HorizonBroadcastBubbleItem(
                senderId: orb.senderId, senderName: orb.displayName,
                avatarSlot: idx % 4, isFresh: orb.hasUnseen)
        }
        return LivingHorizonUiState(
            expandFraction: expandOverride ?? coordinator.horizonExpandFraction,
            fullFillHeightPt: fullFillHeightPt, localMinuteOfDay: minuteOfDay,
            aloneTimeActive: coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive,
            activeRitualWindow: deck.activeRitualWindow.isActive, compactedRiver: compactedRiver,
            peers: peers, broadcastItems: bubbles, parcelSession: coordinator.parcelSession)
    }

    static func buildHorizonActions(
        coordinator: SpatialShellCoordinator,
        chat: ChatSession?,
        reduceMotion: Bool,
        callbacks: SpatialShellHostCallbacks
    ) -> LivingHorizonActions {
        LivingHorizonActions(
            onPeerOrbTapped: { rawPeer in
                if let uuid = resolvePeerUUID(rawPeer, chat: chat) {
                    coordinator.returnToChatsForNavigation()
                    callbacks.onOpenPeer(uuid)
                }
            },
            onBroadcastClusterTapped: {
                VipiHaptics.selectionChanged()
                _ = coordinator.openBroadcasts()
            },
            onWayfinderShimmerTapped: { coordinator.openOmnibarWayfinder("") },
            onToggleHorizonStage: {
                VipiHaptics.selectionChanged()
                if coordinator.currentFloor == .plus05Horizon {
                    coordinator.jumpToChats()
                } else {
                    coordinator.unfoldToHorizon()
                }
            },
            parcelActions: HorizonParcelActions(
                onUnwrap: { coordinator.unwrapParcel(reduceMotion: reduceMotion) },
                onSelectCard: { coordinator.selectParcelCard($0) },
                onTryCard: { coordinator.tryParcelCard($0) },
                onDismissPermanently: { coordinator.dismissParcelPermanently() },
                onCompletePermanently: { coordinator.completeParcelPermanently() },
                onAcknowledgeArchiveNote: { coordinator.acknowledgeParcelArchiveNote() }
            )
        )
    }

    static func resolvePeerUUID(_ rawPeer: String, chat: ChatSession?) -> UUID? {
        let trimmed = rawPeer.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "@", with: "")
        if let direct = UUID(uuidString: trimmed) { return direct }
        return chat?.contacts.values.first { profile in
            profile.username.caseInsensitiveCompare(trimmed) == .orderedSame
                || profile.display_name.caseInsensitiveCompare(trimmed) == .orderedSame
        }?.id
    }

    static func buildTrustedContacts(chat: ChatSession?) -> [MeBotContact] {
        guard let chat else { return [] }
        return chat.acceptedPeers.compactMap { peerId in
            guard !chat.blockedPeers.contains(peerId), let profile = chat.contacts[peerId]
            else { return nil }
            let label = profile.display_name.isEmpty ? profile.username : profile.display_name
            return MeBotContact(
                id: peerId.uuidString.lowercased(), displayName: label,
                handle: profile.username, trusted: true)
        }
    }

    static func ingestLocalBroadcast(
        store: BroadcastsLocalStore, selfId: String, selfName: String, content: BroadcastInnerContent
    ) {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let envelope = BroadcastInnerEnvelope(
            broadcastId: UUID().uuidString.lowercased(), sentAtMs: nowMs,
            expiresAtMs: nowMs + Int64(BroadcastsPolicy.defaultTtlSeconds) * 1_000,
            audienceSubsetId: "circle.close", keyEpoch: 1, content: content)
        _ = store.ingestDecryptedRecord(
            DecryptedBroadcastRecord(
                authenticatedSenderId: selfId, senderDisplayName: selfName,
                envelope: envelope, receivedAtMs: nowMs, isSeen: true),
            nowMs: nowMs)
    }
}
