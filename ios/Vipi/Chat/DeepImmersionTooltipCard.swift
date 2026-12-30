import Foundation
import Observation
import SwiftUI
import VipiCore

/// Persists dismissal of the contextual header `"Switch to Shallow"` tooltip.
/// Cleared on fresh start, sign-out, and local account erasure.
enum DeepImmersionTooltipStore {
    static let defaultsKey = "deep-immersion-tooltip-v1-dismissed"

    static func isDismissed(defaults: UserDefaults = .standard) -> Bool {
        defaults.bool(forKey: defaultsKey)
    }

    static func markDismissed(defaults: UserDefaults = .standard) {
        defaults.set(true, forKey: defaultsKey)
    }

    static func reset(defaults: UserDefaults = .standard) {
        defaults.removeObject(forKey: defaultsKey)
    }
}

/// Behavioral stuck-detection state machine for the header `"Switch to Shallow"` tooltip.
///
/// Never triggers eagerly on chat open. Surfaces strictly when the user appears stuck in Deep
/// Immersion:
/// - An incoming foreign message has been visible for at least `stuckLingerMs` (`10_000 ms`) with
///   zero interaction (no reveal, no tap-to-hear, no reply), OR
/// - The user makes `hesitantTapThreshold` (`2`+) taps on foreign text without revealing.
///
/// Immediately suppresses on long-press reveal, reply, mode switch, or dismissal.
@MainActor @Observable final class DeepImmersionStuckTracker {
    static let stuckLingerMs: Int64 = 10_000
    static let hesitantTapThreshold: Int = 2

    private let lingerMs: Int64
    private let tapThreshold: Int
    private var foreignVisibleSinceMs: Int64?
    private var lastObservedNowMs: Int64 = 0
    private var foreignTapCount: Int = 0
    private var revealed: Bool = false
    private var replied: Bool = false
    private var dismissedThisSession: Bool = false
    private(set) var revision: Int = 0

    init(
        lingerMs: Int64 = DeepImmersionStuckTracker.stuckLingerMs,
        hesitantTapThreshold: Int = DeepImmersionStuckTracker.hesitantTapThreshold
    ) {
        self.lingerMs = lingerMs
        self.tapThreshold = hesitantTapThreshold
    }

    func syncObservation(eligible: Bool, nowMs: Int64) {
        if nowMs > lastObservedNowMs { lastObservedNowMs = nowMs }
        if !eligible {
            if foreignVisibleSinceMs != nullValue {
                foreignVisibleSinceMs = nil
                revision &+= 1
            }
            return
        }
        if foreignVisibleSinceMs == nil {
            foreignVisibleSinceMs = nowMs
            revision &+= 1
        }
    }

    func advanceClock(nowMs: Int64) {
        guard nowMs > lastObservedNowMs else { return }
        let previous = lastObservedNowMs
        lastObservedNowMs = nowMs
        if let started = foreignVisibleSinceMs,
            foreignTapCount == 0,
            !revealed,
            !replied,
            !dismissedThisSession,
            (previous - started) < lingerMs,
            (nowMs - started) >= lingerMs
        {
            revision &+= 1
        }
    }

    private var nullValue: Int64? { nil }

    func recordForeignTap() {
        foreignTapCount += 1
        revision &+= 1
    }

    func recordLongPressReveal() {
        guard !revealed else { return }
        revealed = true
        revision &+= 1
    }

    func recordReplySent() {
        guard !replied else { return }
        replied = true
        revision &+= 1
    }

    func recordDismissed() {
        guard !dismissedThisSession else { return }
        dismissedThisSession = true
        revision &+= 1
    }

    func resetForSession() {
        foreignVisibleSinceMs = nil
        lastObservedNowMs = 0
        foreignTapCount = 0
        revealed = false
        replied = false
        dismissedThisSession = false
        revision &+= 1
    }

    func suppressesCoachTooltip(
        deepModeActive: Bool,
        dismissed: Bool,
        blocked: Bool,
        isMessageRequest: Bool,
        hasVisibleForeignMessage: Bool,
        nowMs: Int64? = nil
    ) -> Bool {
        let _ = revision
        return shouldShow(
            deepModeActive: deepModeActive,
            dismissed: dismissed,
            blocked: blocked,
            isMessageRequest: isMessageRequest,
            hasImmersionModeAction: true,
            hasVisibleForeignMessage: hasVisibleForeignMessage,
            nowMs: nowMs ?? lastObservedNowMs
        )
    }

    func remainingLingerMs(eligible: Bool, nowMs: Int64) -> Int64? {
        guard eligible, !revealed, !replied, !dismissedThisSession, foreignTapCount == 0 else {
            return nil
        }
        guard let started = foreignVisibleSinceMs else { return lingerMs }
        return max(0, lingerMs - (nowMs - started))
    }

    func shouldShow(
        deepModeActive: Bool,
        dismissed: Bool,
        blocked: Bool,
        isMessageRequest: Bool,
        hasImmersionModeAction: Bool,
        hasVisibleForeignMessage: Bool,
        nowMs: Int64
    ) -> Bool {
        guard deepModeActive,
            !dismissed,
            !dismissedThisSession,
            !revealed,
            !replied,
            !blocked,
            !isMessageRequest,
            hasImmersionModeAction,
            hasVisibleForeignMessage
        else {
            return false
        }
        let hesitantTaps = foreignTapCount >= tapThreshold
        let lingeredWithoutInteraction: Bool
        if let started = foreignVisibleSinceMs, foreignTapCount == 0 {
            lingeredWithoutInteraction = (nowMs - started) >= lingerMs
        } else {
            lingeredWithoutInteraction = false
        }
        return hesitantTaps || lingeredWithoutInteraction
    }
}

/// Reports the global frame of the header Immersion toggle button so `DeepImmersionHeaderTooltip`
/// anchors directly beneath it without being clipped by the header or message scroll mask.
struct ImmersionToggleFramePreferenceKey: PreferenceKey {
    static let defaultValue: CGRect = .zero
    static func reduce(value: inout CGRect, nextValue: () -> CGRect) {
        let next = nextValue()
        if next != .zero { value = next }
    }
}

/// Lightweight, tap-reactive popover tooltip anchored directly beneath the header Immersion toggle.
/// Zero multi-button card chrome: tapping switches directly to Shallow mode and dismisses.
struct DeepImmersionHeaderTooltip: View {
    let onSwitchToShallow: () -> Void
    @State private var measuredWidth: CGFloat = 176
    var caretOffsetX: CGFloat = 88

    var body: some View {
        let shape = TooltipBubbleShape(
            caretEdge: .top,
            caretX: min(max(caretOffsetX, 24), max(24, measuredWidth - 24)),
            cornerRadius: 12,
            caretWidth: 14,
            caretHeight: 8
        )
        Button {
            VipiHaptics.selectionChanged()
            onSwitchToShallow()
        } label: {
            HStack(spacing: 7) {
                Image(systemName: "water.waves")
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundStyle(VipiDesign.canvas)
                    .accessibilityHidden(true)
                Text("Switch to Shallow")
                    .font(.system(size: 13.5, weight: .semibold))
                    .foregroundStyle(VipiDesign.canvas)
                    .lineLimit(1)
            }
            .padding(.horizontal, 12)
            .padding(.top, 16)
            .padding(.bottom, 10)
            .frame(minWidth: 120, minHeight: 48)
            .background {
                shape
                    .fill(VipiDesign.ink)
                    .shadow(color: Color.black.opacity(0.22), radius: 10, y: 4)
            }
            .overlay(shape.stroke(VipiDesign.highlight.opacity(0.72), lineWidth: 1))
            .contentShape(shape)
        }
        .buttonStyle(VipiPressStyle())
        .onGeometryChange(for: CGFloat.self) {
            $0.size.width
        } action: {
            if abs(measuredWidth - $0) > 1 { measuredWidth = $0 }
        }
        .accessibilityIdentifier("deep-immersion-header-tooltip")
    }
}

/// Hosts `DeepImmersionStuckTracker` observation and anchors `DeepImmersionHeaderTooltip`
/// directly beneath the header Immersion toggle button inside a non-clipping overlay.
struct DeepImmersionHeaderTooltipHost: View {
    let tracker: DeepImmersionStuckTracker
    let mode: ImmersionMode
    let blocked: Bool
    let isMessageRequest: Bool
    let hasVisibleForeignMessage: Bool
    let isRevealing: Bool
    let anchorFrame: CGRect
    let defaults: UserDefaults
    let onSwitchToShallow: () -> Void
    let onDismissed: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1_000)
    @State private var dismissed: Bool = false
    @State private var tooltipWidth: CGFloat = 176
    @State private var containerFrame: CGRect = .zero

    private var eligible: Bool {
        mode == .fullMessages && !dismissed && !blocked && !isMessageRequest && hasVisibleForeignMessage
    }

    private var visible: Bool {
        let _ = tracker.revision
        return tracker.shouldShow(
            deepModeActive: mode == .fullMessages,
            dismissed: dismissed,
            blocked: blocked,
            isMessageRequest: isMessageRequest,
            hasImmersionModeAction: true,
            hasVisibleForeignMessage: hasVisibleForeignMessage,
            nowMs: nowMs
        )
    }

    var body: some View {
        let margin: CGFloat = 8
        let gap: CGFloat = 6
        let localAnchorX = anchorFrame.midX - containerFrame.minX
        let localAnchorBottom = anchorFrame.maxY - containerFrame.minY
        let clampedX: CGFloat = {
            guard containerFrame.width > 0, anchorFrame != .zero else {
                return max(margin, containerFrame.width - tooltipWidth - margin)
            }
            let maxX = max(margin, containerFrame.width - tooltipWidth - margin)
            return min(max(localAnchorX - tooltipWidth / 2, margin), maxX)
        }()
        let caretX =
            anchorFrame != .zero
            ? (localAnchorX - clampedX)
            : (tooltipWidth - 28)
        let originY = anchorFrame != .zero ? max(44, localAnchorBottom + gap) : 96

        ZStack(alignment: .topLeading) {
            if visible {
                DeepImmersionHeaderTooltip(
                    onSwitchToShallow: {
                        tracker.recordDismissed()
                        DeepImmersionTooltipStore.markDismissed(defaults: defaults)
                        dismissed = true
                        onDismissed()
                        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                            onSwitchToShallow()
                        }
                    },
                    caretOffsetX: caretX
                )
                .onGeometryChange(for: CGFloat.self) {
                    $0.size.width
                } action: {
                    if abs(tooltipWidth - $0) > 1 { tooltipWidth = $0 }
                }
                .offset(x: clampedX, y: originY)
                .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.94, anchor: .top)))
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: {
            containerFrame = $0
        }
        .allowsHitTesting(visible)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: visible)
        .onAppear {
            dismissed = DeepImmersionTooltipStore.isDismissed(defaults: defaults)
        }
        .onChange(of: isRevealing) { _, revealing in
            if revealing {
                tracker.recordLongPressReveal()
                DeepImmersionTooltipStore.markDismissed(defaults: defaults)
                dismissed = true
                onDismissed()
            }
        }
        .task(id: "\(eligible)-\(tracker.revision)-\(mode.rawValue)") {
            let current = Int64(Date().timeIntervalSince1970 * 1_000)
            nowMs = current
            tracker.syncObservation(eligible: eligible, nowMs: current)
            guard let remainingMs = tracker.remainingLingerMs(eligible: eligible, nowMs: current),
                remainingMs > 0
            else { return }
            try? await Task.sleep(for: .milliseconds(remainingMs))
            guard !Task.isCancelled else { return }
            let woken = Int64(Date().timeIntervalSince1970 * 1_000)
            nowMs = woken
            tracker.advanceClock(nowMs: woken)
        }
    }
}
