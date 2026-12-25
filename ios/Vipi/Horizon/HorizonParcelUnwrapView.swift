import SwiftUI
import VipiCore

/// Callbacks for the transient First-Friday `Parcel` Horizon badge & unwrap playground.
@MainActor
public struct HorizonParcelActions {
    public let onUnwrap: () -> Void
    public let onSelectCard: (Int) -> Void
    public let onTryCard: (String) -> Void
    public let onDismissPermanently: () -> Void
    public let onCompletePermanently: () -> Void
    public let onAcknowledgeArchiveNote: () -> Void

    public init(
        onUnwrap: @escaping () -> Void = {},
        onSelectCard: @escaping (Int) -> Void = { _ in },
        onTryCard: @escaping (String) -> Void = { _ in },
        onDismissPermanently: @escaping () -> Void = {},
        onCompletePermanently: @escaping () -> Void = {},
        onAcknowledgeArchiveNote: @escaping () -> Void = {}
    ) {
        self.onUnwrap = onUnwrap
        self.onSelectCard = onSelectCard
        self.onTryCard = onTryCard
        self.onDismissPermanently = onDismissPermanently
        self.onCompletePermanently = onCompletePermanently
        self.onAcknowledgeArchiveNote = onAcknowledgeArchiveNote
    }
}

/// Prominent Guava & Ink wrapped First-Friday `Parcel` resting on the Floor `+0.5` Horizon meadow.
/// Only mounts while `session.isMountedInHorizon` is `true`; vanishes permanently on 1-tap dismiss.
public struct HorizonWrappedParcelBadge: View {
    public let session: HorizonParcelSessionState
    public let expandFraction: CGFloat
    public let actions: HorizonParcelActions
    public var reduceMotionOverride: Bool?

    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    public init(
        session: HorizonParcelSessionState,
        expandFraction: CGFloat,
        actions: HorizonParcelActions,
        reduceMotionOverride: Bool? = nil
    ) {
        self.session = session
        self.expandFraction = expandFraction
        self.actions = actions
        self.reduceMotionOverride = reduceMotionOverride
    }

    private var reduceMotion: Bool {
        reduceMotionOverride ?? systemReduceMotion
    }

    public var body: some View {
        if session.isMountedInHorizon, let parcel = session.parcel {
            let summary = parcel.toSummary()
            let compact = expandFraction < 0.35 && !dynamicTypeSize.isAccessibilitySize
            Button {
                VipiHaptics.selectionChanged()
                actions.onUnwrap()
            } label: {
                HStack(spacing: 10) {
                    waxSealOrnament(compact: compact)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: summary.title)
                            .font((compact ? Font.footnote : Font.subheadline).weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(dynamicTypeSize.isAccessibilitySize ? 2 : 1)
                        if !compact {
                            Text("\(Int64(summary.cardCount)) quick things to try · under 60 sec")
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                                .lineLimit(dynamicTypeSize.isAccessibilitySize ? 2 : 1)
                        }
                    }
                    Spacer(minLength: 4)
                    Text("Unwrap")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.onHighlight)
                        .padding(.horizontal, 12)
                        .padding(.vertical, compact ? 5 : 7)
                        .background(VipiDesign.highlight, in: Capsule())
                }
                .padding(.horizontal, compact ? 12 : 14)
                .padding(.vertical, compact ? 7 : 10)
                .background(
                    VipiDesign.surface,
                    in: RoundedRectangle(cornerRadius: compact ? 18 : 22, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: compact ? 18 : 22, style: .continuous)
                        .strokeBorder(VipiPalette.color(.outgoingEdge), lineWidth: 1)
                )
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityElement(children: .combine)
            .accessibilityLabel(
                Text("First-Friday Parcel: \(summary.title). Double-tap to unwrap")
            )
        }
    }

    private func waxSealOrnament(compact: Bool) -> some View {
        let diameter: CGFloat = compact ? 26 : 34
        let scale: CGFloat = (session.waxSealPopAnimated && !reduceMotion) ? 1.08 : 1.0
        return ZStack {
            Circle()
                .fill(VipiDesign.practiceFill)
                .overlay(
                    Circle().strokeBorder(VipiPalette.color(.outgoingEdge), lineWidth: 1)
                )
            VipiMark(size: compact ? 16 : 20)
        }
        .frame(width: diameter, height: diameter)
        .scaleEffect(scale)
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.bouncyMicro,
            value: session.waxSealPopAnimated
        )
    }
}

/// Transient First-Friday `Parcel` unwrap slot between Floor `+0.5` Horizon and `+1` Broadcasts.
/// Enforces `<= 3` interactive try-it cards (`<= 60s`), 1-tap permanent vanish, `0` badge delta,
/// `0` telemetry, and Dynamic Type `AX3` layout scaling.
public struct HorizonParcelUnwrapView: View {
    public let session: HorizonParcelSessionState
    public let actions: HorizonParcelActions
    public var reduceMotionOverride: Bool?

    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    public init(
        session: HorizonParcelSessionState,
        actions: HorizonParcelActions,
        reduceMotionOverride: Bool? = nil
    ) {
        self.session = session
        self.actions = actions
        self.reduceMotionOverride = reduceMotionOverride
    }

    private var reduceMotion: Bool {
        reduceMotionOverride ?? systemReduceMotion
    }

    public var body: some View {
        VStack(spacing: 8) {
            if session.isMountedInHorizon && session.isUnwrapOpen, let parcel = session.parcel {
                playgroundCard(parcel: parcel, cards: session.visibleCards)
                    .transition(.opacity)
            } else if !session.isMountedInHorizon && session.showsQuietArchiveNote {
                quietArchiveBanner
                    .transition(.opacity)
            }
        }
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.gentle,
            value: session.isUnwrapOpen
        )
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade,
            value: session.isMountedInHorizon
        )
    }

    @ViewBuilder
    private func playgroundCard(
        parcel: HorizonParcelSpec,
        cards: [HorizonParcelCardSpec]
    ) -> some View {
        if !cards.isEmpty {
            let activeIdx = min(max(session.activeCardIndex, 0), cards.count - 1)
            let currentCard = cards[activeIdx]
            let isTried = session.triedCardIds.contains(currentCard.cardId)

            VStack(alignment: .leading, spacing: 14) {
                playgroundHeader(parcel: parcel, cardCount: cards.count)
                stepRail(cards: cards, activeIndex: activeIdx)
                interactiveSandboxCard(card: currentCard, isTried: isTried)
                playgroundFooter(activeIndex: activeIdx, totalCards: cards.count)
            }
            .padding(18)
            .background(
                VipiDesign.surface,
                in: RoundedRectangle(cornerRadius: 24, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 24, style: .continuous)
                    .strokeBorder(VipiPalette.color(.outgoingEdge), lineWidth: 1)
            )
            .padding(.horizontal, 16)
            .padding(.vertical, 6)
        }
    }

    private func playgroundHeader(parcel: HorizonParcelSpec, cardCount: Int) -> some View {
        let stackVertically = dynamicTypeSize.isAccessibilitySize
        return Group {
            if stackVertically {
                VStack(alignment: .leading, spacing: 10) {
                    headerIdentity(parcel: parcel, cardCount: cardCount)
                    dismissArchiveButton
                }
            } else {
                HStack(alignment: .center, spacing: 10) {
                    headerIdentity(parcel: parcel, cardCount: cardCount)
                    Spacer(minLength: 8)
                    dismissArchiveButton
                }
            }
        }
    }

    private func headerIdentity(parcel: HorizonParcelSpec, cardCount: Int) -> some View {
        HStack(spacing: 10) {
            ZStack {
                Circle()
                    .fill(VipiDesign.practiceFill)
                    .overlay(Circle().strokeBorder(VipiPalette.color(.outgoingEdge), lineWidth: 1))
                VipiMark(size: 18)
            }
            .frame(width: 32, height: 32)

            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: parcel.title)
                    .font(.headline.weight(.bold))
                    .foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                Text("\(Int64(cardCount)) quick things to try · under 60 sec")
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private var dismissArchiveButton: some View {
        Button {
            VipiHaptics.selectionChanged()
            actions.onDismissPermanently()
        } label: {
            Text("Archive for later")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func stepRail(cards: [HorizonParcelCardSpec], activeIndex: Int) -> some View {
        HStack(spacing: 8) {
            ForEach(Array(cards.enumerated()), id: \.element.cardId) { index, card in
                let isSelected = index == activeIndex
                let isDone = session.triedCardIds.contains(card.cardId)
                Button {
                    VipiHaptics.selectionChanged()
                    actions.onSelectCard(index)
                } label: {
                    Capsule()
                        .fill(
                            isSelected
                                ? VipiDesign.highlight
                                : (isDone ? VipiDesign.practiceFill : VipiDesign.separator)
                        )
                        .frame(height: 6)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text(verbatim: card.title))
            }
            Text("\(Int64(activeIndex + 1)) of \(Int64(cards.count))")
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.secondary)
        }
    }

    private func interactiveSandboxCard(card: HorizonParcelCardSpec, isTried: Bool) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                Text(verbatim: card.title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 4)
                if isTried {
                    Text("Tried")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(VipiDesign.practiceInk)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 3)
                        .background(VipiDesign.practiceFill, in: Capsule())
                }
            }
            Text(verbatim: card.prompt)
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            Button {
                VipiHaptics.selectionChanged()
                actions.onTryCard(card.cardId)
            } label: {
                Text(isTried ? LocalizedStringKey("Tried") : LocalizedStringKey("Try it here"))
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(isTried ? VipiDesign.practiceInk : VipiDesign.highlight)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .frame(minHeight: 44)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .strokeBorder(
                                isTried ? VipiDesign.practiceInk : VipiDesign.highlight,
                                lineWidth: 1
                            )
                    )
            }
            .buttonStyle(VipiPressStyle())
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            VipiDesign.subdued,
            in: RoundedRectangle(cornerRadius: 18, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(VipiDesign.separator, lineWidth: 1)
        )
    }

    private func playgroundFooter(activeIndex: Int, totalCards: Int) -> some View {
        let isLast = activeIndex >= totalCards - 1
        return HStack(spacing: 12) {
            Text("Archived quietly in Me and Atlas")
                .font(.caption)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 8)
            Button {
                VipiHaptics.selectionChanged()
                if isLast {
                    actions.onCompletePermanently()
                } else {
                    actions.onSelectCard(activeIndex + 1)
                }
            } label: {
                Text(isLast ? LocalizedStringKey("Done") : LocalizedStringKey("Next card"))
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.onHighlight)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .frame(minHeight: 44)
                    .background(
                        VipiDesign.highlight,
                        in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                    )
            }
            .buttonStyle(VipiPressStyle())
        }
    }

    private var quietArchiveBanner: some View {
        Button {
            actions.onAcknowledgeArchiveNote()
        } label: {
            HStack(spacing: 10) {
                Text("Archived quietly in Me and Atlas")
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 8)
                Text("Done")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .frame(minHeight: 44)
            .background(
                VipiDesign.subdued,
                in: RoundedRectangle(cornerRadius: 16, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(VipiDesign.separator, lineWidth: 1)
            )
            .padding(.horizontal, 16)
        }
        .buttonStyle(.plain)
    }
}
