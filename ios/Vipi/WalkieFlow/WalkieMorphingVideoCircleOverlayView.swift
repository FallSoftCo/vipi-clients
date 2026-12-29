import SwiftUI
import VipiCore

/// Warm live audio-level pulsing halo ring around the row's leading circular avatar during
/// short leading pull (`48–132pt`, Walkie PTT).
struct WalkieAvatarAudioPulseHaloView: View {
    let visualState: WalkieMorphingCircleVisualState

    var body: some View {
        let base: CGFloat = 46
        let clampedScale = min(1.26, max(1.0, visualState.avatarPulseScale))
        ZStack {
            Circle()
                .fill(VipiDesign.highlight.opacity(Double(visualState.avatarPulseAlpha) * 0.30))
                .frame(width: base, height: base)
                .scaleEffect(clampedScale)
            Circle()
                .stroke(
                    VipiDesign.highlight.opacity(Double(visualState.avatarPulseAlpha)),
                    lineWidth: 2
                )
                .frame(width: base, height: base)
                .scaleEffect(clampedScale)
        }
        .frame(width: base, height: base)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// Zero-reflow floating morphing-circle camera viewfinder (`52pt -> 172pt`) expanding directly from
/// the row's circular avatar position during deep leading pull (`>= 132pt`, Video Circle `<= 15s`).
///
/// Mounted inside `.overlay(alignment: .leading)` so vertical chat list layout height never shifts.
public struct WalkieMorphingVideoCircleOverlayView: View {
    public let visualState: WalkieMorphingCircleVisualState
    public let countdown: ExpressCaptureCountdown
    public let swipePhase: ChatRowSwipePhase
    public let cameraPreviewContent: AnyView?

    public init(
        visualState: WalkieMorphingCircleVisualState,
        countdown: ExpressCaptureCountdown,
        swipePhase: ChatRowSwipePhase = .expressVideoCircle,
        cameraPreviewContent: AnyView? = nil
    ) {
        self.visualState = visualState
        self.countdown = countdown
        self.swipePhase = swipePhase
        self.cameraPreviewContent = cameraPreviewContent
    }

    public var body: some View {
        let diameter = visualState.circleDiameterPt
        let leadingOffset = visualState.anchorCenterXPt - diameter * 0.5
        let recipientLabel = String(
            format: String(localized: "→ %1$@"),
            visualState.recipientFirstName
        )

        ZStack(alignment: .bottom) {
            ZStack {
                Circle()
                    .fill(
                        RadialGradient(
                            colors: [
                                VipiDesign.outgoingBubble.opacity(0.90),
                                VipiDesign.spokenFill
                            ],
                            center: .center,
                            startRadius: 8,
                            endRadius: max(24, diameter * 0.48)
                        )
                    )
                    .frame(width: max(36, diameter - 8), height: max(36, diameter - 8))
                    .shadow(color: VipiDesign.ink.opacity(0.18), radius: 12, y: 4)
                    .overlay {
                        if let cameraPreviewContent {
                            cameraPreviewContent
                                .clipShape(Circle())
                        } else {
                            WalkieVideoCircleCameraPreviewView(
                                swipePhase: swipePhase,
                                morphFraction: visualState.morphFraction
                            )
                        }
                    }
                    .overlay(alignment: .top) {
                        if visualState.morphFraction >= 0.72 {
                            Text(verbatim: countdown.formattedElapsed)
                                .font(.caption2.monospacedDigit().weight(.bold))
                                .foregroundStyle(VipiDesign.highlight)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 2)
                                .background(VipiDesign.surface.opacity(0.9), in: Capsule())
                                .padding(.top, 10)
                        }
                    }

                Circle()
                    .stroke(VipiDesign.separator.opacity(0.75), lineWidth: 3.5)
                    .frame(width: diameter, height: diameter)

                Circle()
                    .trim(from: 0, to: countdown.progressFraction)
                    .stroke(
                        VipiDesign.highlight,
                        style: StrokeStyle(lineWidth: 3.5, lineCap: .round)
                    )
                    .rotationEffect(.degrees(-90))
                    .frame(width: diameter, height: diameter)
            }
            .padding(.bottom, visualState.morphFraction >= 0.65 ? 10 : 0)

            if visualState.morphFraction >= 0.65 {
                HStack(spacing: 6) {
                    ZStack {
                        Circle()
                            .fill(VipiDesign.highlight.opacity(0.18))
                            .frame(width: 20, height: 20)
                        Text(verbatim: visualState.recipientInitials)
                            .font(.system(size: 9.5, weight: .bold))
                            .foregroundStyle(VipiDesign.highlight)
                    }
                    Text(verbatim: recipientLabel)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(1)
                }
                .padding(.leading, 5)
                .padding(.trailing, 10)
                .padding(.vertical, 4)
                .background(VipiDesign.surface, in: Capsule())
                .overlay(Capsule().stroke(VipiDesign.separator, lineWidth: 1))
                .shadow(color: VipiDesign.ink.opacity(0.14), radius: 6, y: 2)
            }
        }
        .offset(x: leadingOffset)
        .allowsHitTesting(false)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(
            Text("Instant Video Circle viewfinder, \(Int64(countdown.remainingSecondsCeil)) seconds remaining")
        )
        .accessibilityIdentifier("video-circle-viewfinder")
    }
}

struct WalkieTriageTrailingTrayView: View {
    let config: ChatRowSwipeConfig
    let onSelect: (TriageActionKind) -> Void

    var body: some View {
        let items = ChatRowSwipeEngine.triageActionsForRow(isGuest: config.isGuest)
        let totalWidth = CGFloat(
            config.isGuest
                ? WalkieFlowPolicy.triageGuestTrayWidthDp
                : WalkieFlowPolicy.triageTrayWidthDp
        )
        let tileWidth = totalWidth / CGFloat(max(1, items.count))

        HStack(spacing: 0) {
            Spacer(minLength: 0)
            ForEach(items, id: \.rawValue) { kind in
                triageButton(kind: kind, width: tileWidth)
            }
        }
    }

    private func triageButton(kind: TriageActionKind, width: CGFloat) -> some View {
        let spec = visuals(for: kind)
        return Button {
            onSelect(kind)
        } label: {
            VStack(spacing: 4) {
                Image(systemName: spec.icon)
                    .font(.subheadline.weight(.semibold))
                Text(spec.title)
                    .font(.caption2.weight(.semibold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }
            .foregroundStyle(spec.fg)
            .frame(width: width)
            .frame(maxHeight: .infinity)
            .background(spec.bg)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func visuals(
        for kind: TriageActionKind
    ) -> (title: LocalizedStringKey, icon: String, bg: Color, fg: Color) {
        switch kind {
        case .pin:
            return (
                config.isPinned ? "Unpin" : "Pin",
                config.isPinned ? "pin.slash.fill" : "pin.fill",
                VipiDesign.highlight,
                VipiDesign.onHighlight
            )
        case .unread:
            return (
                config.isUnread ? "Read" : "Unread",
                config.isUnread ? "envelope.open.fill" : "envelope.badge.fill",
                VipiDesign.practiceFill,
                VipiDesign.practiceInk
            )
        case .mute:
            return (
                config.isMuted ? "Unmute" : "Mute",
                config.isMuted ? "bell.fill" : "bell.slash.fill",
                VipiDesign.subdued,
                VipiDesign.ink
            )
        case .archive:
            return (
                config.isArchived ? "Unarchive" : "Archive",
                config.isArchived ? "tray.and.arrow.up.fill" : "archivebox.fill",
                VipiDesign.focus,
                VipiDesign.onHighlight
            )
        }
    }
}

struct WalkieRowAccessibilityModifier: ViewModifier {
    let enabled: Bool
    let config: ChatRowSwipeConfig
    let actions: WalkieSwipeRowActions

    func body(content: Content) -> some View {
        if !enabled {
            content
        } else if config.effectiveSupportsCallMe {
            triageModified(content)
                .accessibilityAction(named: Text("Walkie-talkie")) {
                    actions.onQuickWalkieAction()
                }
                .accessibilityAction(named: Text("Video circle")) {
                    actions.onQuickVideoCircleAction()
                }
                .accessibilityAction(named: Text("Call me")) {
                    actions.onCallMeTap()
                }
        } else if config.isTrusted && !config.isGuest {
            triageModified(content)
                .accessibilityAction(named: Text("Walkie-talkie")) {
                    actions.onQuickWalkieAction()
                }
                .accessibilityAction(named: Text("Video circle")) {
                    actions.onQuickVideoCircleAction()
                }
        } else {
            triageModified(content)
        }
    }

    @ViewBuilder
    private func triageModified(_ content: Content) -> some View {
        let unreadKey: LocalizedStringKey = config.isUnread ? "Mark read" : "Mark unread"
        let muteKey: LocalizedStringKey = config.isMuted ? "Unmute" : "Mute"
        if config.isGuest {
            content
                .accessibilityAction(named: Text(unreadKey)) { actions.onTriageAction(.unread) }
                .accessibilityAction(named: Text(muteKey)) { actions.onTriageAction(.mute) }
        } else {
            let pinKey: LocalizedStringKey = config.isPinned ? "Unpin" : "Pin"
            let archiveKey: LocalizedStringKey = config.isArchived ? "Unarchive" : "Archive"
            content
                .accessibilityAction(named: Text(pinKey)) { actions.onTriageAction(.pin) }
                .accessibilityAction(named: Text(unreadKey)) { actions.onTriageAction(.unread) }
                .accessibilityAction(named: Text(muteKey)) { actions.onTriageAction(.mute) }
                .accessibilityAction(named: Text(archiveKey)) { actions.onTriageAction(.archive) }
        }
    }
}
