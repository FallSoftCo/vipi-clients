import SwiftUI
import VipiCore

/// Immutable UI projection driving Floor `+1` Full-View Broadcasts over Full-Screen Living Horizon.
public struct Floor1BroadcastsUiState: Equatable, Sendable {
    public let deck: BroadcastDeckResult
    public let keepsakeLedger: RitualKeepsakeLedger
    public let selfUserId: String
    public let nowMs: Int64
    public let localZoneId: String
    public let aloneTimeActive: Bool
    public let playingVoiceBroadcastId: String?
    public let initialComposerOpen: Bool
    public let initialFocusedSenderId: String?
    public let horizonPeers: [HorizonPeerPresence]
    public let placeId: String
    public let peerPlaceIds: [String]
    public let peerPlaceLabels: [String: String]
    public let syncError: String?
    public let diegeticRitualLit: Bool

    public init(
        deck: BroadcastDeckResult,
        keepsakeLedger: RitualKeepsakeLedger = RitualKeepsakeLedger(),
        selfUserId: String = "self",
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1_000),
        localZoneId: String = TimeZone.current.identifier,
        aloneTimeActive: Bool = false,
        playingVoiceBroadcastId: String? = nil,
        initialComposerOpen: Bool = false,
        initialFocusedSenderId: String? = nil,
        horizonPeers: [HorizonPeerPresence] = [],
        placeId: String = "us/ny/nyc/brooklyn/williamsburg",
        peerPlaceIds: [String] = [],
        peerPlaceLabels: [String: String] = [:],
        syncError: String? = nil,
        diegeticRitualLit: Bool = false
    ) {
        self.deck = deck
        self.keepsakeLedger = keepsakeLedger
        self.selfUserId = selfUserId
        self.nowMs = nowMs
        self.localZoneId = localZoneId
        self.aloneTimeActive = aloneTimeActive
        self.playingVoiceBroadcastId = playingVoiceBroadcastId
        self.initialComposerOpen = initialComposerOpen
        self.initialFocusedSenderId = initialFocusedSenderId
        self.horizonPeers = horizonPeers
        self.placeId = placeId
        self.peerPlaceIds = peerPlaceIds
        self.peerPlaceLabels = peerPlaceLabels
        self.syncError = syncError
        self.diegeticRitualLit = diegeticRitualLit
    }

    public var localMinuteOfDay: Int {
        let tz = TimeZone(identifier: localZoneId) ?? TimeZone(secondsFromGMT: 0) ?? .current
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = tz
        let date = Date(timeIntervalSince1970: TimeInterval(nowMs) / 1_000.0)
        let comps = cal.dateComponents([.hour, .minute], from: date)
        return (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
    }
}

/// User interaction callbacks emitted by `Floor1BroadcastsView`.
@MainActor
public struct Floor1BroadcastsActions {
    public let onReturnToHorizon: () -> Void
    public let onCardSeen: (String) -> Void
    public let onSendPrivateDmReply: (String, String) -> Void
    public let onToggleVoicePlayback: (String) -> Void
    public let onPublishStatusNote: (String, String?) -> Void
    public let onPublishVoicePostcard: (Int64, [Int]) -> Void
    public let onPublishVoicePostcardMedia: ((URL, Int64, [Int]) -> Void)?
    public let onPublishRitual: (GreetingRitualKind, String, String?) -> Void
    public let onPublishRitualAsync: (@MainActor (BroadcastInnerContent, BroadcastsLocalStore) async -> Bool)?
    public let onReciprocateRitual: (GreetingRitualKind, String?) -> Void
    public let onDiegeticRitualTapped: (() -> Void)?
    public let onDarkSkyStatusBarChanged: (@MainActor (Bool) -> Void)?

    public init(
        onReturnToHorizon: @escaping () -> Void = {},
        onCardSeen: @escaping (String) -> Void = { _ in },
        onSendPrivateDmReply: @escaping (String, String) -> Void = { _, _ in },
        onToggleVoicePlayback: @escaping (String) -> Void = { _ in },
        onPublishStatusNote: @escaping (String, String?) -> Void = { _, _ in },
        onPublishVoicePostcard: @escaping (Int64, [Int]) -> Void = { _, _ in },
        onPublishVoicePostcardMedia: ((URL, Int64, [Int]) -> Void)? = nil,
        onPublishRitual: @escaping (GreetingRitualKind, String, String?) -> Void = { _, _, _ in },
        onPublishRitualAsync: (@MainActor (BroadcastInnerContent, BroadcastsLocalStore) async -> Bool)? = nil,
        onReciprocateRitual: @escaping (GreetingRitualKind, String?) -> Void = { _, _ in },
        onDiegeticRitualTapped: (() -> Void)? = nil,
        onDarkSkyStatusBarChanged: (@MainActor (Bool) -> Void)? = nil
    ) {
        self.onReturnToHorizon = onReturnToHorizon
        self.onCardSeen = onCardSeen
        self.onSendPrivateDmReply = onSendPrivateDmReply
        self.onToggleVoicePlayback = onToggleVoicePlayback
        self.onPublishStatusNote = onPublishStatusNote
        self.onPublishVoicePostcard = onPublishVoicePostcard
        self.onPublishVoicePostcardMedia = onPublishVoicePostcardMedia
        self.onPublishRitual = onPublishRitual
        self.onPublishRitualAsync = onPublishRitualAsync
        self.onReciprocateRitual = onReciprocateRitual
        self.onDiegeticRitualTapped = onDiegeticRitualTapped
        self.onDarkSkyStatusBarChanged = onDarkSkyStatusBarChanged
    }
}

struct BroadcastToolbarContact: Equatable, Identifiable {
    var id: String { senderId }
    let senderId: String
    let displayName: String
    let avatarSlot: Int
    let cardId: String
    let cardIndex: Int
    let hasUnseen: Bool
}

/// Floor `+1` Full-View Broadcasts overlaid onto the **Full-Screen Living Horizon** with a
/// tactile bottom "toolbar"-style contact face-strip, upward speech-tail pointer tethering the
/// active postcard directly to the spotlighted character on the street above, and `> 12:1`
/// high-contrast warm serif readability. Daily Rituals live contextually on Floor `0`.
public struct Floor1BroadcastsView: View {
    public let state: Floor1BroadcastsUiState
    public let actions: Floor1BroadcastsActions

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @State private var activeCardId: String?
    @State private var composerOpen: Bool = false
    @State private var didInitializeState: Bool = false
    @State private var isPagingCards: Bool = false
    @State private var measuredCardHeights: [String: CGFloat] = [:]
    @State private var localRitualLitOverride: Bool?

    public init(state: Floor1BroadcastsUiState, actions: Floor1BroadcastsActions) {
        self.state = state
        self.actions = actions
    }

    public var body: some View {
        let cards = DailyRitualMomentPolicy.floor1BroadcastCards(from: state.deck)
        let resolvedIndex = resolveActiveIndex(in: cards)
        let contacts = Self.buildToolbarContacts(cards: cards, selfUserId: state.selfUserId)
        let effectivePeers =
            !state.horizonPeers.isEmpty
            ? state.horizonPeers
            : Self.synthesizeHorizonPeers(from: contacts)
        let activeCard = cards.indices.contains(resolvedIndex) ? cards[resolvedIndex] : nil
        let focusedSenderId = activeCard.flatMap {
            DailyRitualMomentPolicy.senderId(for: $0, selfUserId: state.selfUserId)
        }
        let statusBarRitualActive = DailyRitualMomentPolicy.activeRitualWindow(
            nowMs: state.nowMs,
            localZoneId: state.localZoneId
        ).isActive
        let lightSkyWash = HorizonSceneGeometry.resolveSkyWash(
            localMinuteOfDay: state.localMinuteOfDay,
            darkTheme: false,
            aloneTimeActive: state.aloneTimeActive,
            activeRitualWindow: statusBarRitualActive
        )
        let isDarkSky = ParticipantChatHorizonPolicy.prefersLightStatusBarText(
            zenithArgb: lightSkyWash.zenithArgb
        )

        GeometryReader { proxy in
            let fullW = max(240, proxy.size.width)
            let fullH = max(480, proxy.size.height)
            let stageH = min(max(fullH * 0.46, 260), 440)
            let horizonLayout = HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt: fullW,
                    viewportHeightPt: stageH,
                    expandFraction: 1,
                    localMinuteOfDay: state.localMinuteOfDay,
                    peers: effectivePeers
                )
            )
            let ritualWindow = DailyRitualMomentPolicy.activeRitualWindow(
                nowMs: state.nowMs,
                localZoneId: state.localZoneId
            )
            let ritualWindowKey = DiegeticRitualTimeWindow.windowKey(
                nowMs: state.nowMs,
                timeZone: TimeZone(identifier: state.localZoneId) ?? .current,
                minuteOfDayOverride: state.localMinuteOfDay
            )
            let isRitualLit =
                localRitualLitOverride
                ?? (state.diegeticRitualLit
                    || BroadcastsLocalStore.activeInstanceOrNull()?.isDiegeticRitualLit(windowKey: ritualWindowKey)
                        == true)
            let horizonUiState = LivingHorizonUiState(
                expandFraction: 1,
                fullFillHeightPt: stageH,
                localMinuteOfDay: state.localMinuteOfDay,
                aloneTimeActive: state.aloneTimeActive,
                activeRitualWindow: ritualWindow.isActive,
                peers: effectivePeers,
                focusedPeerId: focusedSenderId,
                showInSpaceBroadcastStrip: false,
                placeId: state.placeId,
                peerPlaceIds: state.peerPlaceIds,
                diegeticRitualLit: isRitualLit,
                showDiegeticRitualObject: true,
                diegeticObjectTopClearancePt: 58
            )
            let resolvedScene = HorizonFlattenedWorldPainter.resolvePlaceScene(state.placeId)
            let stageViewport = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                canvasWidthPt: fullW,
                canvasHeightPt: horizonLayout.canvasHeightPt,
                expandFraction: 1,
                viewBoxW: CGFloat(resolvedScene?.viewBoxW ?? 960),
                viewBoxH: CGFloat(resolvedScene?.viewBoxH ?? 320),
                sceneGroundY: CGFloat(resolvedScene?.groundY ?? 232)
            )
            let distinctPlaces = HorizonFlattenedWorldPainter.distinctNormalizedPlaceIds(
                primaryPlaceId: state.placeId,
                peerPlaceIds: state.peerPlaceIds
            )
            let stageFgPlan = HorizonForegroundBuildingPainter.buildForegroundPlan(
                state: horizonUiState,
                layout: horizonLayout,
                placeViewport: stageViewport,
                distinctPlaceIds: distinctPlaces,
                activeStudioScene: !horizonLayout.isCalmEmptyDaySky
            )
            let anchorXFrac = HorizonFlattenedWorldPainter.resolveFocusedPeerAnchorXFrac(
                layout: horizonLayout,
                focusedPeerId: focusedSenderId,
                peerCharacterXOverrides: stageFgPlan.peerCharacterXOverrides
            )
            let apron = Self.resolveApronColors(from: horizonLayout.skyWash)
            let apronTop = apron.top
            let apronBottom = apron.bottom
            let stageMeltH = stageH * 0.28

            ZStack(alignment: .bottom) {
                stageBackdrop(
                    horizonUiState: horizonUiState,
                    cards: cards,
                    stageMeltH: stageMeltH,
                    apronTop: apronTop,
                    apronBottom: apronBottom
                )

                VStack {
                    floatingTopChrome(
                        placeLabel: resolvePlaceDisplayName(for: focusedSenderId),
                        minuteOfDay: state.localMinuteOfDay
                    )
                    Spacer()
                }

                VStack(spacing: 10) {
                    if let syncError = state.syncError, !syncError.isEmpty {
                        syncErrorBanner(for: syncError)
                    }
                    if composerOpen {
                        BroadcastComposerCardView(
                            onPublishStatusNote: { text, emoji in
                                actions.onPublishStatusNote(text, emoji)
                                composerOpen = false
                            },
                            onPublishVoicePostcard: { dur, wave in
                                actions.onPublishVoicePostcard(dur, wave)
                                composerOpen = false
                            },
                            onPublishVoicePostcardMedia: actions.onPublishVoicePostcardMedia.map { handler in
                                { url, dur, wave in
                                    handler(url, dur, wave)
                                    composerOpen = false
                                }
                            },
                            onDismiss: { composerOpen = false }
                        )
                        .padding(.horizontal, 18)
                    } else if cards.isEmpty {
                        calmHorizonEmptyDockCard
                            .padding(.horizontal, 18)
                    } else {
                        VStack(spacing: 0) {
                            pointerTetherBeam(anchorXFrac: anchorXFrac, visible: focusedSenderId != nil)
                            horizontalBroadcastReader(
                                cards: cards,
                                contacts: contacts,
                                activeCardId: activeCard?.cardId,
                                viewportWidth: fullW,
                                maxHeight: max(240, min(fullH * 0.68, fullH - 170))
                            )
                        }
                    }

                    bottomContactToolbar(contacts: contacts, focusedSenderId: focusedSenderId, cards: cards)
                        .padding(.horizontal, 16)
                }
                .padding(.bottom, 14)
            }
        }
        .preferredColorScheme(isDarkSky ? .dark : nil)
        .toolbarColorScheme(isDarkSky ? .dark : nil, for: .navigationBar)
        .onAppear {
            if !didInitializeState {
                composerOpen = state.initialComposerOpen
                if let focus = state.initialFocusedSenderId,
                    let idx = DailyRitualMomentPolicy.cardIndex(forSender: focus, in: cards)
                {
                    activeCardId = cards[idx].cardId
                } else if let first = cards.first {
                    activeCardId = first.cardId
                }
                didInitializeState = true
            }
            notifyCardSeen(at: resolveActiveIndex(in: cards), in: cards)
            actions.onDarkSkyStatusBarChanged?(isDarkSky)
        }
        .onChange(of: isDarkSky) { _, nextIsDark in
            actions.onDarkSkyStatusBarChanged?(nextIsDark)
        }
        .onDisappear {
            actions.onDarkSkyStatusBarChanged?(false)
        }
        .onChange(of: activeCardId) { _, _ in
            notifyCardSeen(at: resolveActiveIndex(in: cards), in: cards)
        }
        .accessibilityAction(named: Text(String(localized: "Previous broadcast card"))) {
            guard resolvedIndex > 0 else { return }
            stepToCard(at: resolvedIndex - 1, in: cards)
        }
        .accessibilityAction(named: Text(String(localized: "Next broadcast card"))) {
            guard resolvedIndex + 1 < cards.count else { return }
            stepToCard(at: resolvedIndex + 1, in: cards)
        }
    }

    private static func resolveApronColors(from skyWash: HorizonSkyWash) -> (top: Color, bottom: Color) {
        let meadowArgb = skyWash.foregroundMeadowArgb
        let zenithArgb = skyWash.zenithArgb
        let mr = Double((meadowArgb >> 16) & 0xFF) / 255.0
        let mg = Double((meadowArgb >> 8) & 0xFF) / 255.0
        let mb = Double(meadowArgb & 0xFF) / 255.0
        let zr = Double((zenithArgb >> 16) & 0xFF) / 255.0
        let zg = Double((zenithArgb >> 8) & 0xFF) / 255.0
        let zb = Double(zenithArgb & 0xFF) / 255.0
        let topR = min(max(mr * 0.56 + zr * 0.22, 0.08), 0.36)
        let topG = min(max(mg * 0.58 + zg * 0.22, 0.09), 0.38)
        let topB = min(max(mb * 0.54 + zb * 0.28, 0.11), 0.42)
        let top = Color(red: topR, green: topG, blue: topB)
        let bottom = Color(
            red: min(max(topR * 0.52, 0.05), 0.20),
            green: min(max(topG * 0.54, 0.05), 0.22),
            blue: min(max(topB * 0.62, 0.07), 0.26)
        )
        return (top, bottom)
    }

    private func stageBackdrop(
        horizonUiState: LivingHorizonUiState,
        cards: [BroadcastDeckCard],
        stageMeltH: CGFloat,
        apronTop: Color,
        apronBottom: Color
    ) -> some View {
        VStack(spacing: 0) {
            ZStack(alignment: .bottom) {
                LivingHorizonCanvas(
                    state: horizonUiState,
                    actions: LivingHorizonActions(
                        onPeerOrbTapped: { peerId in
                            if let idx = DailyRitualMomentPolicy.cardIndex(forSender: peerId, in: cards) {
                                stepToCard(at: idx, in: cards)
                            }
                        },
                        onToggleHorizonStage: actions.onReturnToHorizon,
                        onDiegeticRitualTapped: {
                            if let custom = actions.onDiegeticRitualTapped {
                                custom()
                            } else {
                                toggleDiegeticRitualDirectly()
                            }
                        }
                    ),
                    reduceMotionOverride: reduceMotion,
                    forcePauseAmbient: isPagingCards
                )
                LinearGradient(
                    stops: [
                        .init(color: .clear, location: 0.0),
                        .init(color: apronTop.opacity(0.62), location: 0.55),
                        .init(color: apronTop, location: 1.0)
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .frame(height: stageMeltH)
                .allowsHitTesting(false)
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(
            LinearGradient(
                colors: [apronTop, apronBottom],
                startPoint: .center,
                endPoint: .bottom
            )
        )
        .ignoresSafeArea()
    }

    static func userFacingErrorMessage(for syncError: String) -> String {
        let playerMessages: Set<String> = [
            String(localized: "This voice postcard is no longer available."),
            String(localized: "Couldn’t download this voice postcard right now."),
            String(localized: "Voice postcard audio isn’t available on this device yet."),
            String(localized: "Finish your active call to play voice postcards."),
            String(localized: "Couldn’t play this voice postcard.")
        ]
        if playerMessages.contains(syncError) {
            return syncError
        }
        return String(localized: "Couldn’t reach your circle right now. Please try again.")
    }

    private func syncErrorBanner(for syncError: String) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.caption.weight(.semibold))
                .foregroundStyle(Color(red: 0.99, green: 0.80, blue: 0.45))
            Text(verbatim: Self.userFacingErrorMessage(for: syncError))
                .font(.caption.weight(.medium))
                .foregroundStyle(Color(red: 0.99, green: 0.96, blue: 0.91))
                .lineLimit(2)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(
            Color(red: 0.25, green: 0.14, blue: 0.16).opacity(0.92),
            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(Color(red: 0.99, green: 0.80, blue: 0.45).opacity(0.35), lineWidth: 1)
        )
        .padding(.horizontal, 18)
        .accessibilityIdentifier("floor1-broadcast-sync-error")
    }

    private func resolveActiveIndex(in cards: [BroadcastDeckCard]) -> Int {
        guard !cards.isEmpty else { return 0 }
        if let activeCardId, let idx = cards.firstIndex(where: { $0.cardId == activeCardId }) {
            return idx
        }
        return 0
    }

    private func stepToCard(at index: Int, in cards: [BroadcastDeckCard]) {
        guard cards.indices.contains(index) else { return }
        VipiHaptics.selectionChanged()
        withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
            activeCardId = cards[index].cardId
        }
    }

    private func toggleDiegeticRitualDirectly() {
        let tz = TimeZone(identifier: state.localZoneId) ?? .current
        let windowKey = DiegeticRitualTimeWindow.windowKey(
            nowMs: state.nowMs,
            timeZone: tz,
            minuteOfDayOverride: state.localMinuteOfDay
        )
        let kind = HorizonDiegeticObjectKind.forMinuteOfDay(state.localMinuteOfDay)
        guard let store = BroadcastsLocalStore.activeInstanceOrNull() else {
            localRitualLitOverride = !(localRitualLitOverride ?? state.diegeticRitualLit)
            return
        }
        let outcome = store.toggleDiegeticRitual(windowKey: windowKey)
        localRitualLitOverride = outcome.isNowLit
        guard outcome.shouldBroadcastE2ee else { return }
        let content = kind.makeBroadcastContent()
        if let asyncHandler = actions.onPublishRitualAsync {
            Task { @MainActor in
                let ok = await asyncHandler(content, store)
                if !ok {
                    store.rollbackDiegeticRitualBroadcastGate(windowKey: windowKey)
                }
            }
        } else if case .greetingRitual(let ritual) = content {
            actions.onPublishRitual(ritual.ritualKind, ritual.sceneId, ritual.note)
        } else if case .statusNote(let note) = content {
            actions.onPublishStatusNote(note.text, note.moodEmoji)
        }
    }

    private func notifyCardSeen(at index: Int, in cards: [BroadcastDeckCard]) {
        guard cards.indices.contains(index) else { return }
        actions.onCardSeen(cards[index].cardId)
    }

    @ViewBuilder
    private func floatingTopChrome(placeLabel: String, minuteOfDay: Int) -> some View {
        let badgeText = PostcardGeometry.formatSinglePlaceAndClock(
            placeLabel: placeLabel, minuteOfDay: minuteOfDay
        )
        HStack {
            Button {
                VipiHaptics.selectionChanged()
                actions.onReturnToHorizon()
            } label: {
                Image(systemName: "chevron.down")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(Color(red: 0.14, green: 0.09, blue: 0.13))
                    .frame(width: 44, height: 44)
                    .background(Color(red: 1.0, green: 0.988, blue: 0.969).opacity(0.88), in: Circle())
                    .overlay(
                        Circle().strokeBorder(Color(red: 0.14, green: 0.09, blue: 0.13).opacity(0.14), lineWidth: 1))
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityLabel(Text(String(localized: "Back to Horizon")))

            Spacer()

            Text(verbatim: badgeText)
                .font(.system(size: 13, weight: .medium, design: .serif))
                .foregroundStyle(Color(red: 0.14, green: 0.09, blue: 0.13))
                .padding(.horizontal, 14)
                .padding(.vertical, 7)
                .background(Color(red: 1.0, green: 0.988, blue: 0.969).opacity(0.84), in: Capsule())
                .overlay(Capsule().strokeBorder(Color(red: 0.14, green: 0.09, blue: 0.13).opacity(0.12), lineWidth: 1))
        }
        .padding(.horizontal, 18)
        .padding(.top, 10)
    }

    @ViewBuilder
    private func pointerTetherBeam(anchorXFrac: CGFloat, visible: Bool) -> some View {
        if visible {
            Canvas { context, size in
                let tipX = min(size.width - 46, max(46, size.width * anchorXFrac))
                var beam = Path()
                beam.move(to: CGPoint(x: tipX, y: 0))
                beam.addLine(to: CGPoint(x: tipX, y: size.height - 9))
                context.stroke(
                    beam,
                    with: .linearGradient(
                        Gradient(colors: [
                            Color(red: 1.0, green: 0.898, blue: 0.659).opacity(0.15),
                            Color(red: 1.0, green: 0.988, blue: 0.969)
                        ]),
                        startPoint: CGPoint(x: tipX, y: 0),
                        endPoint: CGPoint(x: tipX, y: size.height - 9)
                    ),
                    lineWidth: 2.2
                )
                var tail = Path()
                tail.move(to: CGPoint(x: tipX - 11, y: size.height))
                tail.addLine(to: CGPoint(x: tipX, y: size.height - 11))
                tail.addLine(to: CGPoint(x: tipX + 11, y: size.height))
                tail.closeSubpath()
                let isDark = colorScheme == .dark
                context.fill(tail, with: .color(PostcardStationeryPalette.paperTop(isDark: isDark)))
                context.stroke(
                    tail,
                    with: .color(PostcardStationeryPalette.borderRule(isDark: isDark)),
                    lineWidth: 1
                )
            }
            .frame(height: 22)
            .allowsHitTesting(false)
        }
    }

    @ViewBuilder
    private func horizontalBroadcastReader(
        cards: [BroadcastDeckCard],
        contacts: [BroadcastToolbarContact],
        activeCardId: String?,
        viewportWidth: CGFloat,
        maxHeight: CGFloat
    ) -> some View {
        let cardWidth = max(280, viewportWidth - 36)
        let activeIdx = activeCardId.flatMap { id in cards.firstIndex(where: { $0.cardId == id }) } ?? 0
        let activeHeight = cards.indices.contains(activeIdx) ? measuredCardHeights[cards[activeIdx].cardId] : nil
        let pagingNeighborMax: CGFloat? =
            isPagingCards
            ? (max(0, activeIdx - 1)...min(cards.count - 1, activeIdx + 1))
                .compactMap { measuredCardHeights[cards[$0].cardId] }
                .max()
            : nil
        let targetHeight =
            isPagingCards
            ? (pagingNeighborMax ?? activeHeight)
            : activeHeight
        let fallbackHeight = measuredCardHeights.values.max() ?? 232
        let deckHeight = min(max(targetHeight ?? fallbackHeight, 120), maxHeight)
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(alignment: .bottom, spacing: 12) {
                ForEach(Array(cards.enumerated()), id: \.element.cardId) { idx, card in
                    let sender = DailyRitualMomentPolicy.senderId(for: card, selfUserId: state.selfUserId)
                    let slot = contacts.first(where: { $0.senderId == sender })?.avatarSlot ?? (idx % 12)
                    let placeClock = PostcardGeometry.formatSinglePlaceAndClock(
                        placeLabel: resolvePlaceDisplayName(for: sender),
                        minuteOfDay: state.localMinuteOfDay
                    )
                    let cardView = Floor1TetheredDeckCardView(
                        card: card,
                        state: state,
                        actions: actions,
                        avatarSlot: slot,
                        placeClockSubtitle: placeClock
                    )
                    .frame(width: cardWidth)
                    .fixedSize(horizontal: false, vertical: true)
                    .onGeometryChange(for: CGFloat.self) {
                        $0.size.height
                    } action: { height in
                        guard height > 0 else { return }
                        if abs((measuredCardHeights[card.cardId] ?? 0) - height) > 0.5 {
                            measuredCardHeights[card.cardId] = height
                        }
                    }

                    if (measuredCardHeights[card.cardId] ?? 0) > maxHeight {
                        ScrollView(.vertical, showsIndicators: false) {
                            cardView
                        }
                        .frame(width: cardWidth, height: maxHeight)
                    } else {
                        cardView
                    }
                }
            }
            .scrollTargetLayout()
        }
        .frame(height: deckHeight)
        .animation(reduceMotion ? nil : .easeOut(duration: 0.18), value: deckHeight)
        .contentMargins(.horizontal, 18, for: .scrollContent)
        .scrollTargetBehavior(.viewAligned)
        .scrollPosition(id: $activeCardId)
        .onScrollPhaseChange { _, phase in
            let paging = phase.isScrolling
            if isPagingCards != paging {
                isPagingCards = paging
            }
        }
    }

    @ViewBuilder
    private func bottomContactToolbar(
        contacts: [BroadcastToolbarContact],
        focusedSenderId: String?,
        cards: [BroadcastDeckCard]
    ) -> some View {
        let terracotta = Color(red: 0.769, green: 0.333, blue: 0.247)
        let ink = Color(red: 0.14, green: 0.09, blue: 0.13)
        HStack(spacing: 10) {
            if contacts.isEmpty {
                Button {
                    VipiHaptics.selectionChanged()
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                        composerOpen = true
                    }
                } label: {
                    Text(String(localized: "Share a moment…"))
                        .font(.system(size: 14, weight: .regular))
                        .foregroundStyle(Color(red: 0.42, green: 0.34, blue: 0.38))
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .padding(.horizontal, 12)
                }
                .buttonStyle(.plain)
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(contacts) { contact in
                            let isFocused = contact.senderId == focusedSenderId && !composerOpen
                            let ensemble = HorizonFlattenedWorldPainter.promenadeEnsemble(forSlot: contact.avatarSlot)
                            let identity = MirrorIdentityDescriptor(
                                revision: 1, speciesId: ensemble.speciesId, parts: ensemble.parts
                            )
                            Button {
                                composerOpen = false
                                stepToCard(at: contact.cardIndex, in: cards)
                            } label: {
                                HStack(spacing: 7) {
                                    MirrorAvatarCanvas(
                                        identity: identity,
                                        catalog: MirrorV3CatalogCodec.corePackV3,
                                        surface: .mirrorStudio,
                                        activeClips: [],
                                        explicitReduceMotion: true,
                                        showHybridCornerBadge: false,
                                        borderless: true,
                                        framing: .portrait
                                    )
                                    .frame(width: 36, height: 36)
                                    .clipShape(Circle())
                                    .overlay(
                                        Circle().strokeBorder(
                                            (isFocused || contact.hasUnseen) ? terracotta : ink.opacity(0.16),
                                            lineWidth: (isFocused || contact.hasUnseen) ? 2 : 1
                                        )
                                    )

                                    if isFocused {
                                        Text(
                                            verbatim: String(
                                                contact.displayName.split(separator: " ").first
                                                    ?? Substring(contact.displayName))
                                        )
                                        .font(.system(size: 13, weight: .bold, design: .rounded))
                                        .foregroundStyle(ink)
                                        .lineLimit(1)
                                    }
                                }
                                .padding(.leading, 4)
                                .padding(.trailing, isFocused ? 12 : 4)
                                .padding(.vertical, 4)
                                .frame(minWidth: 44, minHeight: 44)
                                .background(
                                    isFocused ? Color(red: 0.984, green: 0.906, blue: 0.855) : Color.clear,
                                    in: Capsule()
                                )
                                .overlay(
                                    Capsule().strokeBorder(
                                        isFocused ? terracotta.opacity(0.65) : Color.clear,
                                        lineWidth: 1.4
                                    )
                                )
                            }
                            .buttonStyle(VipiPressStyle())
                        }
                    }
                }
            }

            Button {
                VipiHaptics.selectionChanged()
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    composerOpen.toggle()
                }
            } label: {
                Text(composerOpen ? "×" : "+ " + String(localized: "Post"))
                    .font(.system(size: 13, weight: .bold, design: .rounded))
                    .foregroundStyle(Color(red: 1.0, green: 0.988, blue: 0.969))
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .frame(minWidth: 44, minHeight: 44)
                    .background(composerOpen ? ink : terracotta, in: Capsule())
            }
            .buttonStyle(VipiPressStyle())
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 7)
        .background(Color(red: 1.0, green: 0.984, blue: 0.961).opacity(0.95), in: Capsule())
        .overlay(Capsule().strokeBorder(ink.opacity(0.14), lineWidth: 1))
    }

    private var calmHorizonEmptyDockCard: some View {
        CalmHorizonEmptyDockCard(onShare: { composerOpen = true })
    }

    private func resolvePlaceDisplayName(for senderId: String?) -> String {
        if let senderId, let label = state.peerPlaceLabels[senderId], !label.isEmpty {
            return PostcardGeometry.stripEmbeddedClock(label)
        }
        if let geo = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(state.placeId) {
            return PostcardGeometry.stripEmbeddedClock(geo.name)
        }
        let tail = state.placeId.split(separator: "/").last.map(String.init) ?? "Horizon"
        return PostcardGeometry.stripEmbeddedClock(tail.replacingOccurrences(of: "_", with: " ").capitalized)
    }

    static func buildToolbarContacts(cards: [BroadcastDeckCard], selfUserId: String) -> [BroadcastToolbarContact] {
        var ordered: [String] = []
        var bySender: [String: BroadcastToolbarContact] = [:]
        for (idx, card) in cards.enumerated() {
            let rec: DecryptedBroadcastRecord
            switch card {
            case .momentCard(let r, _), .voicePostcardCard(let r, _), .statusNoteCard(let r, _):
                rec = r
            case .ritualClusterCard, .sundayDigestCard:
                continue
            }
            let sid = rec.authenticatedSenderId
            guard !sid.isEmpty, sid != selfUserId else { continue }
            if let prev = bySender[sid] {
                if !rec.isSeen && !prev.hasUnseen {
                    bySender[sid] = BroadcastToolbarContact(
                        senderId: prev.senderId, displayName: prev.displayName,
                        avatarSlot: prev.avatarSlot, cardId: prev.cardId,
                        cardIndex: prev.cardIndex, hasUnseen: true
                    )
                }
            } else {
                ordered.append(sid)
                bySender[sid] = BroadcastToolbarContact(
                    senderId: sid, displayName: rec.senderDisplayName,
                    avatarSlot: (ordered.count - 1) % 12, cardId: card.cardId,
                    cardIndex: idx, hasUnseen: !rec.isSeen
                )
            }
        }
        return ordered.compactMap { bySender[$0] }
    }

    private static func synthesizeHorizonPeers(from contacts: [BroadcastToolbarContact]) -> [HorizonPeerPresence] {
        let zones: [HorizonPresenceZone] = [.cafe, .park, .study, .home]
        return contacts.enumerated().map { idx, c in
            HorizonPeerPresence(
                peerId: c.senderId,
                displayName: c.displayName,
                zone: zones[idx % zones.count],
                isWalkieReady: idx.isMultiple(of: 2),
                avatarSlot: c.avatarSlot
            )
        }
    }
}

struct CalmHorizonEmptyDockCard: View {
    let onShare: () -> Void
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let isDark = colorScheme == .dark
        VStack(spacing: 12) {
            Text(String(localized: "Quiet sky in your circle"))
                .font(.system(size: 19, weight: .medium, design: .serif))
                .foregroundStyle(PostcardStationeryPalette.ink(isDark: isDark))
                .multilineTextAlignment(.center)

            Button(action: onShare) {
                Text("+ " + String(localized: "Share to Circle"))
                    .font(.system(size: 13, weight: .semibold, design: .rounded))
                    .foregroundStyle(PostcardStationeryPalette.onTerracotta(isDark: isDark))
                    .padding(.horizontal, 18)
                    .padding(.vertical, 9)
                    .frame(minWidth: 44, minHeight: 44)
                    .background(PostcardStationeryPalette.terracotta(isDark: isDark), in: Capsule())
            }
            .buttonStyle(VipiPressStyle())
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 22)
        .frame(maxWidth: .infinity)
        .background(
            PostcardCottonPaperView(
                seedKey: "empty-horizon-dock",
                showCorrespondenceLines: false,
                showAirmailBorder: true,
                showCenterDivider: false
            )
        )
        .accessibilityIdentifier("calm-horizon-empty-dock-card")
    }
}
