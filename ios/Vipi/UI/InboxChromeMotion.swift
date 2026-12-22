import Observation
import SwiftUI
import VipiCore

/// Arms inbox row-reordering animations after initial layout so initial rows never jump.
private struct InboxReorderAnimationModifier<ID: Equatable>: ViewModifier {
    let ids: [ID]
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var gate = InboxReorderGate()

    func body(content: Content) -> some View {
        content
            .animation(
                gate.canAnimateReorder ? (reduceMotion ? VipiMotion.reducedFade : VipiMotion.smooth) : nil,
                value: ids
            )
            .onAppear {
                let hasItems = !ids.isEmpty
                Task { @MainActor in
                    gate.markInitialMountSettled(hasItems: hasItems)
                }
            }
            .onChange(of: ids) { _, next in
                let shouldArmAfterFirstBatch = !gate.canAnimateReorder
                _ = gate.handleItemsChanged(isEmpty: next.isEmpty)
                if shouldArmAfterFirstBatch && gate.hasLoadedOnce {
                    Task { @MainActor in
                        gate.armAfterInitialPopulate()
                    }
                }
            }
            .onDisappear {
                gate.reset()
            }
    }
}

private struct VipiBadgePopTransitionModifier: ViewModifier {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.transition(
            reduceMotion
                ? .opacity
                : .scale(scale: NavigationMotionMath.badgePopScale).combined(with: .opacity)
        )
    }
}

private struct VipiBadgePopAnimationModifier<Value: Equatable>: ViewModifier {
    let visible: Bool
    let value: Value
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.animation(
            reduceMotion
                ? VipiMotion.reducedFade
                : (visible ? VipiMotion.bouncyMicro : VipiMotion.exitFast),
            value: value
        )
    }
}

private struct VipiBannerTransitionModifier: ViewModifier {
    let edge: Edge
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.transition(
            reduceMotion
                ? .opacity
                : .move(edge: edge).combined(with: .opacity)
        )
    }
}

private struct VipiBannerAnimationModifier<Value: Equatable>: ViewModifier {
    let isPresented: Bool
    let value: Value
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var resolvedAnimation: Animation {
        switch NavigationMotionMath.bannerTransition(isPresented: isPresented, reduceMotion: reduceMotion) {
        case .enter: VipiMotion.snappy
        case .exit: VipiMotion.exitFast
        case .reduced: VipiMotion.reducedFade
        }
    }

    func body(content: Content) -> some View {
        content.animation(resolvedAnimation, value: value)
    }
}

private struct VipiDynamicBannerGroupModifier<Extra: Equatable>: ViewModifier {
    let activeFlags: [Bool]
    let extra: Extra
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var previousActiveCount = 0

    private var activeCount: Int { activeFlags.count(where: { $0 }) }

    func body(content: Content) -> some View {
        let isEntering = activeCount >= previousActiveCount
        content
            .animation(
                reduceMotion
                    ? VipiMotion.reducedFade
                    : (isEntering ? VipiMotion.snappy : VipiMotion.exitFast),
                value: activeFlags
            )
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: extra)
            .onAppear { previousActiveCount = activeCount }
            .onChange(of: activeCount) { _, next in previousActiveCount = next }
    }
}

private struct RootCrossfadeModifier<Value: Equatable>: ViewModifier {
    let value: Value
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade,
            value: value
        )
    }
}

/// Shared unread count pill with bouncy pop entrance and rolling monospaced digits.
struct InboxUnreadBadge: View {
    let count: Int
    var font: Font = .caption.weight(.semibold)
    var horizontalPadding: CGFloat = 7
    var minSize: CGFloat = 24
    var backgroundColor: Color = VipiDesign.highlight
    var foregroundColor: Color = VipiDesign.onHighlight
    var accessibilityLabelText: String? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let label = Text(count, format: .number)
            .font(font)
            .monospacedDigit()
            .contentTransition(.numericText(value: Double(count)))
            .foregroundStyle(foregroundColor)
            .padding(.horizontal, horizontalPadding)
            .frame(minWidth: minSize, minHeight: minSize)
            .background(backgroundColor, in: Capsule())
            .fixedSize()
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.bouncyMicro, value: count)

        if let accessibilityLabelText {
            label.accessibilityLabel(accessibilityLabelText)
        } else {
            label
        }
    }
}

/// Lightweight cross-surface bridge allowing full-screen overlays (such as the Immersion Browser)
/// to render active in-app message banners and dismiss cleanly when the user jumps to another thread.
@MainActor @Observable final class ForegroundBannerBridge {
    struct Banner: Identifiable, Equatable {
        let id: UUID
        let title: String
        let message: String
    }
    var activeBanner: Banner?
    var isModalOverlayOpen = false
    var dismissOverlayRequestID = UUID()
    @ObservationIgnored var onTapBanner: (() -> Void)?
}

/// Global window-coordinate exclusion registry for interactive horizontal controls inside message
/// bubbles (e.g. voice-note scrubbers) so scrubbing never hijacks swipe-to-reply or artifact paging.
@MainActor final class SwipeExclusionRegistry {
    static let shared = SwipeExclusionRegistry()
    private var regions: [String: CGRect] = [:]

    func register(id: String, frame: CGRect) {
        if frame.isNull || frame.isEmpty {
            regions.removeValue(forKey: id)
        } else {
            regions[id] = frame
        }
    }

    func unregister(id: String) {
        regions.removeValue(forKey: id)
    }

    func contains(_ windowPoint: CGPoint, padding: CGFloat = 8) -> Bool {
        regions.values.contains { $0.insetBy(dx: -padding, dy: -padding).contains(windowPoint) }
    }

    func clearAll() {
        regions.removeAll()
    }
}

/// Animated foreground message notification banner anchored at the top of `HomeView`.
struct ForegroundMessageBanner: View {
    let title: String
    let message: String
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: title)
                    .font(.headline)
                Text(verbatim: message)
                    .font(.body)
                    .lineLimit(2)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
            .contentShape(RoundedRectangle(cornerRadius: 16))
        }
        .buttonStyle(VipiPressStyle(scale: 0.98))
        .padding(.horizontal, 12)
        .privacySensitive()
        .accessibilityIdentifier("foreground-message-preview")
        .vipiBannerTransition()
    }
}

extension View {
    func vipiInboxReorderAnimation<ID: Equatable>(ids: [ID]) -> some View {
        modifier(InboxReorderAnimationModifier(ids: ids))
    }

    func vipiBadgePopTransition() -> some View {
        modifier(VipiBadgePopTransitionModifier())
    }

    func vipiBadgePopAnimation<Value: Equatable>(visible: Bool, value: Value) -> some View {
        modifier(VipiBadgePopAnimationModifier(visible: visible, value: value))
    }

    func vipiBannerTransition(edge: Edge = .top) -> some View {
        modifier(VipiBannerTransitionModifier(edge: edge))
    }

    func vipiBannerAnimation<Value: Equatable>(isPresented: Bool, value: Value) -> some View {
        modifier(VipiBannerAnimationModifier(isPresented: isPresented, value: value))
    }

    func vipiDynamicBannerGroup<Extra: Equatable>(activeFlags: [Bool], extra: Extra) -> some View {
        modifier(VipiDynamicBannerGroupModifier(activeFlags: activeFlags, extra: extra))
    }

    func vipiRootCrossfade<Value: Equatable>(value: Value) -> some View {
        modifier(RootCrossfadeModifier(value: value))
    }
}
