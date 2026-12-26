import SwiftUI
import VipiCore

/// Immutable UI projection driving Floor `+1 Broadcasts & Daily Rituals`.
public struct Floor1BroadcastsUiState: Equatable, Sendable {
    public let deck: BroadcastDeckResult
    public let keepsakeLedger: RitualKeepsakeLedger
    public let selfUserId: String
    public let nowMs: Int64
    public let localZoneId: String
    public let aloneTimeActive: Bool
    public let playingVoiceBroadcastId: String?
    public let initialComposerOpen: Bool

    public init(
        deck: BroadcastDeckResult,
        keepsakeLedger: RitualKeepsakeLedger = RitualKeepsakeLedger(),
        selfUserId: String = "self",
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1_000),
        localZoneId: String = TimeZone.current.identifier,
        aloneTimeActive: Bool = false,
        playingVoiceBroadcastId: String? = nil,
        initialComposerOpen: Bool = false
    ) {
        self.deck = deck
        self.keepsakeLedger = keepsakeLedger
        self.selfUserId = selfUserId
        self.nowMs = nowMs
        self.localZoneId = localZoneId
        self.aloneTimeActive = aloneTimeActive
        self.playingVoiceBroadcastId = playingVoiceBroadcastId
        self.initialComposerOpen = initialComposerOpen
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
    public let onPublishRitual: (GreetingRitualKind, String, String?) -> Void
    public let onReciprocateRitual: (GreetingRitualKind, String?) -> Void

    public init(
        onReturnToHorizon: @escaping () -> Void = {},
        onCardSeen: @escaping (String) -> Void = { _ in },
        onSendPrivateDmReply: @escaping (String, String) -> Void = { _, _ in },
        onToggleVoicePlayback: @escaping (String) -> Void = { _ in },
        onPublishStatusNote: @escaping (String, String?) -> Void = { _, _ in },
        onPublishVoicePostcard: @escaping (Int64, [Int]) -> Void = { _, _ in },
        onPublishRitual: @escaping (GreetingRitualKind, String, String?) -> Void = { _, _, _ in },
        onReciprocateRitual: @escaping (GreetingRitualKind, String?) -> Void = { _, _ in }
    ) {
        self.onReturnToHorizon = onReturnToHorizon
        self.onCardSeen = onCardSeen
        self.onSendPrivateDmReply = onSendPrivateDmReply
        self.onToggleVoicePlayback = onToggleVoicePlayback
        self.onPublishStatusNote = onPublishStatusNote
        self.onPublishVoicePostcard = onPublishVoicePostcard
        self.onPublishRitual = onPublishRitual
        self.onReciprocateRitual = onReciprocateRitual
    }
}

/// Floor `+1` Broadcasts & Daily Rituals open-space horizontal SwiftUI stream (Guava & Ink).
///
/// Restraint & Spatial UX invariants:
/// - Renders directly across the **full open watercolor Solar Sky canvas** continuous with Floor
///   `+0.5 Horizon` (`HorizonSceneGeometry.resolveSkyWash`) — never collated into a corner box.
/// - Each item is ONE quiet single-layer postcard floating in horizontally scrollable space
///   (zero nested cards-in-cards, zero ALL-CAPS eyebrows, zero helper-subtitle clutter).
public struct Floor1BroadcastsView: View {
    public let state: Floor1BroadcastsUiState
    public let actions: Floor1BroadcastsActions

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var activeCardId: String?
    @State private var composerOpen: Bool = false
    @State private var didInitializeComposer: Bool = false

    public init(state: Floor1BroadcastsUiState, actions: Floor1BroadcastsActions) {
        self.state = state
        self.actions = actions
    }

    public var body: some View {
        let cards = state.deck.cards
        let resolvedIndex = resolveActiveIndex(in: cards)
        let skyWash = HorizonSceneGeometry.resolveSkyWash(
            localMinuteOfDay: state.localMinuteOfDay,
            darkTheme: colorScheme == .dark,
            aloneTimeActive: state.aloneTimeActive,
            activeRitualWindow: state.deck.activeRitualWindow.isActive,
            expandFraction: 1
        )

        ZStack {
            Floor1OpenSpatialSkyCanvasView(skyWash: skyWash)
                .ignoresSafeArea()

            VStack(spacing: 4) {
                minimalHeaderBar(
                    currentIndex: cards.isEmpty ? 0 : resolvedIndex + 1,
                    totalCards: cards.count
                )

                if composerOpen {
                    BroadcastComposerCardView(
                        activeRitualWindow: state.deck.activeRitualWindow,
                        onPublishStatusNote: { text, emoji in
                            actions.onPublishStatusNote(text, emoji)
                            composerOpen = false
                        },
                        onPublishVoicePostcard: { dur, wave in
                            actions.onPublishVoicePostcard(dur, wave)
                            composerOpen = false
                        },
                        onPublishRitual: { kind, scene, note in
                            actions.onPublishRitual(kind, scene, note)
                            composerOpen = false
                        },
                        onDismiss: { composerOpen = false }
                    )
                    .padding(.horizontal, 24)
                }

                if cards.isEmpty {
                    calmEmptySkyState
                        .padding(.horizontal, 32)
                        .frame(maxHeight: .infinity)
                } else {
                    editorialHairlineRail(cards: cards, currentIndex: resolvedIndex)
                        .padding(.horizontal, 32)

                    openSpaceHorizontalStream(cards: cards)
                }
            }
            .padding(.vertical, 14)
        }
        .onAppear {
            if !didInitializeComposer {
                composerOpen = state.initialComposerOpen
                didInitializeComposer = true
            }
            if activeCardId == nil, let first = cards.first {
                activeCardId = first.cardId
            }
            notifyCardSeen(at: resolvedIndex, in: cards)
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

    private func notifyCardSeen(at index: Int, in cards: [BroadcastDeckCard]) {
        guard cards.indices.contains(index) else { return }
        switch cards[index] {
        case .ritualClusterCard(let cluster):
            for entry in cluster.entries {
                actions.onCardSeen(entry.broadcastId)
            }
        default:
            actions.onCardSeen(cards[index].cardId)
        }
    }

    @ViewBuilder
    private func openSpaceHorizontalStream(cards: [BroadcastDeckCard]) -> some View {
        let reduce = reduceMotion
        GeometryReader { proxy in
            let cardWidth = max(280, proxy.size.width - 64)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 18) {
                    ForEach(cards, id: \.cardId) { card in
                        ScrollView(.vertical, showsIndicators: false) {
                            deckCardHost(card)
                                .padding(.bottom, 16)
                        }
                        .frame(width: cardWidth)
                        .scrollTransition(.animated) { content, phase in
                            content
                                .scaleEffect(reduce ? 1.0 : (phase.isIdentity ? 1.0 : 0.96))
                                .opacity(phase.isIdentity ? 1.0 : 0.84)
                                .offset(y: reduce ? 0 : (phase.isIdentity ? 0 : 10))
                        }
                    }
                }
                .scrollTargetLayout()
            }
            .contentMargins(.horizontal, 32, for: .scrollContent)
            .scrollTargetBehavior(.viewAligned)
            .scrollPosition(id: $activeCardId)
        }
    }

    @ViewBuilder
    private func minimalHeaderBar(currentIndex: Int, totalCards: Int) -> some View {
        HStack {
            Button {
                VipiHaptics.selectionChanged()
                actions.onReturnToHorizon()
            } label: {
                Text("↓ " + String(localized: "Back to Horizon"))
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.ink))
                    .frame(minWidth: 44, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle())

            Spacer()

            if totalCards > 0 {
                Text("\(currentIndex) / \(totalCards)")
                    .font(.footnote)
                    .foregroundStyle(VipiPalette.color(.secondary))
            }

            Spacer()

            Button {
                VipiHaptics.selectionChanged()
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    composerOpen.toggle()
                }
            } label: {
                Text("+ " + String(localized: "Share to Circle"))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.action))
                    .frame(minWidth: 44, minHeight: 44, alignment: .trailing)
                    .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle())
        }
        .padding(.horizontal, 28)
    }

    @ViewBuilder
    private func editorialHairlineRail(cards: [BroadcastDeckCard], currentIndex: Int) -> some View {
        let capped = min(cards.count, 24)
        HStack(spacing: 6) {
            ForEach(0..<capped, id: \.self) { idx in
                let isCurrent = idx == currentIndex
                Button {
                    stepToCard(at: idx, in: cards)
                } label: {
                    Capsule()
                        .fill(isCurrent ? VipiPalette.color(.action) : VipiPalette.color(.ink).opacity(0.16))
                        .frame(height: 3)
                        .frame(maxWidth: isCurrent ? .infinity : 24, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }

    @ViewBuilder
    private func deckCardHost(_ card: BroadcastDeckCard) -> some View {
        switch card {
        case .momentCard(let record, let moment):
            CircleMomentEditorialCardView(
                record: record,
                moment: moment,
                selfUserId: state.selfUserId,
                nowMs: state.nowMs,
                onSendPrivateReply: actions.onSendPrivateDmReply
            )
        case .voicePostcardCard(let record, let postcard):
            VoicePostcardEditorialCardView(
                record: record,
                postcard: postcard,
                isPlaying: state.playingVoiceBroadcastId == record.envelope.broadcastId,
                selfUserId: state.selfUserId,
                nowMs: state.nowMs,
                onTogglePlayback: actions.onToggleVoicePlayback,
                onSendPrivateReply: actions.onSendPrivateDmReply
            )
        case .statusNoteCard(let record, let note):
            StatusNoteEditorialCardView(
                record: record,
                statusNote: note,
                selfUserId: state.selfUserId,
                nowMs: state.nowMs,
                onSendPrivateReply: actions.onSendPrivateDmReply
            )
        case .ritualClusterCard(let cluster):
            DailyRitualClusterCardView(
                cluster: cluster,
                keepsakeLedger: state.keepsakeLedger,
                onReciprocateRitual: actions.onReciprocateRitual,
                onReplyPrivately: actions.onSendPrivateDmReply
            )
        case .sundayDigestCard(_, let digest):
            SundayDigestEditorialCardView(digest: digest)
        }
    }

    private var calmEmptySkyState: some View {
        VStack(spacing: 14) {
            Text(String(localized: "Quiet sky in your circle"))
                .font(.title3.weight(.medium))
                .foregroundStyle(VipiPalette.color(.ink))
                .multilineTextAlignment(.center)

            Button {
                composerOpen = true
            } label: {
                Text(String(localized: "Share to Circle"))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.action))
                    .padding(.horizontal, 12)
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle())
        }
        .frame(maxWidth: .infinity)
    }
}

private struct Floor1OpenSpatialSkyCanvasView: View {
    let skyWash: HorizonSkyWash

    var body: some View {
        Canvas { context, size in
            let rect = CGRect(origin: .zero, size: size)
            context.fill(
                Path(rect),
                with: .linearGradient(
                    Gradient(colors: [
                        DailyRitualProceduralCatalog.color(skyWash.zenithArgb),
                        DailyRitualProceduralCatalog.color(skyWash.upperMidArgb),
                        DailyRitualProceduralCatalog.color(skyWash.lowerMidArgb),
                        DailyRitualProceduralCatalog.color(skyWash.horizonGlowArgb)
                    ]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: 0, y: size.height)
                )
            )
            let haloR = min(size.width, size.height) * 0.42
            let haloCenter = CGPoint(x: size.width * 0.78, y: size.height * 0.18)
            context.fill(
                Path(
                    ellipseIn: CGRect(
                        x: haloCenter.x - haloR,
                        y: haloCenter.y - haloR,
                        width: haloR * 2,
                        height: haloR * 2
                    )
                ),
                with: .color(DailyRitualProceduralCatalog.color(skyWash.lampHaloArgb, opacity: 0.22))
            )
            var ridge = Path()
            ridge.move(to: CGPoint(x: 0, y: size.height * 0.91))
            ridge.addQuadCurve(
                to: CGPoint(x: size.width * 0.68, y: size.height * 0.90),
                control: CGPoint(x: size.width * 0.34, y: size.height * 0.85)
            )
            ridge.addQuadCurve(
                to: CGPoint(x: size.width, y: size.height * 0.88),
                control: CGPoint(x: size.width * 0.86, y: size.height * 0.93)
            )
            ridge.addLine(to: CGPoint(x: size.width, y: size.height))
            ridge.addLine(to: CGPoint(x: 0, y: size.height))
            ridge.closeSubpath()
            context.fill(
                ridge,
                with: .color(DailyRitualProceduralCatalog.color(skyWash.distantHillArgb, opacity: 0.24))
            )
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
