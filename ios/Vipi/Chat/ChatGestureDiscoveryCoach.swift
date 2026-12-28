import Foundation
import Observation
import SwiftUI
import VipiCore

/// Persists progressive gesture discovery state and hold-to-reveal disambiguation impressions.
/// Every method accepts an injectable `UserDefaults` store for isolated testing.
enum GestureDiscoveryCoachStore {
    static let learnedTapToHearKey = "gesture-coach-v1-learned-tap-to-hear"
    static let learnedHoldToRevealKey = "gesture-coach-v1-learned-hold-to-reveal"
    static let learnedPinchForGrammarKey = "gesture-coach-v1-learned-pinch-for-grammar"
    static let dismissedKey = "gesture-coach-v1-dismissed"
    static let holdDisambiguationShownCountKey = "gesture-coach-v1-hold-disambiguation-count"
    static let maxHoldDisambiguationCount = 3

    enum Step: Equatable, Sendable {
        case tapToHear
        case holdToReveal
        case pinchForGrammar

        var stepNumber: Int {
            switch self {
            case .tapToHear: return 1
            case .holdToReveal: return 2
            case .pinchForGrammar: return 3
            }
        }
    }

    static func isLearnedTapToHear(defaults: UserDefaults = .standard) -> Bool {
        defaults.bool(forKey: learnedTapToHearKey)
    }

    static func isLearnedHoldToReveal(defaults: UserDefaults = .standard) -> Bool {
        defaults.bool(forKey: learnedHoldToRevealKey)
    }

    static func isLearnedPinchForGrammar(defaults: UserDefaults = .standard) -> Bool {
        defaults.bool(forKey: learnedPinchForGrammarKey)
    }

    static func isDismissed(defaults: UserDefaults = .standard) -> Bool {
        defaults.bool(forKey: dismissedKey)
    }

    static func holdDisambiguationShownCount(defaults: UserDefaults = .standard) -> Int {
        max(0, defaults.integer(forKey: holdDisambiguationShownCountKey))
    }

    static func markLearnedTapToHear(defaults: UserDefaults = .standard) {
        defaults.set(true, forKey: learnedTapToHearKey)
    }

    static func markLearnedHoldToReveal(defaults: UserDefaults = .standard) {
        defaults.set(true, forKey: learnedHoldToRevealKey)
    }

    static func markLearnedPinchForGrammar(defaults: UserDefaults = .standard) {
        defaults.set(true, forKey: learnedPinchForGrammarKey)
    }

    static func dismiss(defaults: UserDefaults = .standard) {
        defaults.set(true, forKey: dismissedKey)
    }

    @discardableResult
    static func incrementHoldDisambiguationShownCount(defaults: UserDefaults = .standard) -> Int {
        let next = min(maxHoldDisambiguationCount, holdDisambiguationShownCount(defaults: defaults) + 1)
        defaults.set(next, forKey: holdDisambiguationShownCountKey)
        return next
    }

    static func currentStep(defaults: UserDefaults = .standard) -> Step? {
        guard !isDismissed(defaults: defaults) else { return nil }
        if !isLearnedTapToHear(defaults: defaults) { return .tapToHear }
        if !isLearnedHoldToReveal(defaults: defaults) { return .holdToReveal }
        if !isLearnedPinchForGrammar(defaults: defaults) { return .pinchForGrammar }
        return nil
    }

    static func shouldShowHoldDisambiguation(defaults: UserDefaults = .standard) -> Bool {
        holdDisambiguationShownCount(defaults: defaults) < maxHoldDisambiguationCount
    }

    static func reset(defaults: UserDefaults = .standard) {
        defaults.removeObject(forKey: learnedTapToHearKey)
        defaults.removeObject(forKey: learnedHoldToRevealKey)
        defaults.removeObject(forKey: learnedPinchForGrammarKey)
        defaults.removeObject(forKey: dismissedKey)
        defaults.removeObject(forKey: holdDisambiguationShownCountKey)
    }
}

/// Observable coordinator bridging `ChatReadingState` gesture events to `GestureDiscoveryCoachStore`.
@MainActor @Observable final class GestureDiscoveryCoach {
    @ObservationIgnored private let defaults: UserDefaults
    private(set) var learnedTapToHear: Bool
    private(set) var learnedHoldToReveal: Bool
    private(set) var learnedPinchForGrammar: Bool
    private(set) var dismissed: Bool
    private(set) var holdDisambiguationShownCount: Int
    private(set) var deepImmersionTooltipDismissed: Bool
    private(set) var isDisambiguationActiveForCurrentHold = false

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        learnedTapToHear = GestureDiscoveryCoachStore.isLearnedTapToHear(defaults: defaults)
        learnedHoldToReveal = GestureDiscoveryCoachStore.isLearnedHoldToReveal(defaults: defaults)
        learnedPinchForGrammar = GestureDiscoveryCoachStore.isLearnedPinchForGrammar(defaults: defaults)
        dismissed = GestureDiscoveryCoachStore.isDismissed(defaults: defaults)
        holdDisambiguationShownCount = GestureDiscoveryCoachStore.holdDisambiguationShownCount(defaults: defaults)
        deepImmersionTooltipDismissed = DeepImmersionTooltipStore.isDismissed(defaults: defaults)
    }

    var currentStep: GestureDiscoveryCoachStore.Step? {
        guard !dismissed else { return nil }
        if !learnedTapToHear { return .tapToHear }
        if !learnedHoldToReveal { return .holdToReveal }
        if !learnedPinchForGrammar { return .pinchForGrammar }
        return nil
    }

    var canShowHoldDisambiguation: Bool {
        isDisambiguationActiveForCurrentHold
            || holdDisambiguationShownCount < GestureDiscoveryCoachStore.maxHoldDisambiguationCount
    }

    func bind(to reading: ChatReadingState) {
        reading.onTapToHearLearned = { [weak self] in
            self?.markLearnedTapToHear()
        }
        reading.onHoldToRevealStarted = { [weak self] in
            self?.beginHoldToRevealSession()
        }
        reading.onHoldToRevealEnded = { [weak self] in
            self?.endHoldToRevealSession()
        }
    }

    func markLearnedTapToHear() {
        guard !learnedTapToHear else { return }
        learnedTapToHear = true
        GestureDiscoveryCoachStore.markLearnedTapToHear(defaults: defaults)
    }

    func markLearnedHoldToReveal() {
        guard !learnedHoldToReveal else { return }
        learnedHoldToReveal = true
        GestureDiscoveryCoachStore.markLearnedHoldToReveal(defaults: defaults)
    }

    func markLearnedPinchForGrammar() {
        guard !learnedPinchForGrammar else { return }
        learnedPinchForGrammar = true
        GestureDiscoveryCoachStore.markLearnedPinchForGrammar(defaults: defaults)
    }

    func dismiss() {
        guard !dismissed else { return }
        dismissed = true
        GestureDiscoveryCoachStore.dismiss(defaults: defaults)
    }

    func beginHoldToRevealSession() {
        markLearnedHoldToReveal()
        isDisambiguationActiveForCurrentHold =
            holdDisambiguationShownCount < GestureDiscoveryCoachStore.maxHoldDisambiguationCount
    }

    func endHoldToRevealSession() {
        guard isDisambiguationActiveForCurrentHold else { return }
        isDisambiguationActiveForCurrentHold = false
        holdDisambiguationShownCount = GestureDiscoveryCoachStore.incrementHoldDisambiguationShownCount(
            defaults: defaults
        )
    }

    func markDeepImmersionTooltipDismissed() {
        if !deepImmersionTooltipDismissed {
            deepImmersionTooltipDismissed = true
        }
    }

    func reloadFromDefaults() {
        learnedTapToHear = GestureDiscoveryCoachStore.isLearnedTapToHear(defaults: defaults)
        learnedHoldToReveal = GestureDiscoveryCoachStore.isLearnedHoldToReveal(defaults: defaults)
        learnedPinchForGrammar = GestureDiscoveryCoachStore.isLearnedPinchForGrammar(defaults: defaults)
        dismissed = GestureDiscoveryCoachStore.isDismissed(defaults: defaults)
        holdDisambiguationShownCount = GestureDiscoveryCoachStore.holdDisambiguationShownCount(defaults: defaults)
        deepImmersionTooltipDismissed = DeepImmersionTooltipStore.isDismissed(defaults: defaults)
    }

    func reset() {
        GestureDiscoveryCoachStore.reset(defaults: defaults)
        learnedTapToHear = false
        learnedHoldToReveal = false
        learnedPinchForGrammar = false
        dismissed = false
        holdDisambiguationShownCount = 0
        deepImmersionTooltipDismissed = false
        isDisambiguationActiveForCurrentHold = false
    }
}

/// True anchored popover tooltip silhouette with a triangular pointer beak merged seamlessly
/// into either its top edge (pointing up at a target bubble) or bottom edge (pointing down).
struct TooltipBubbleShape: Shape {
    enum CaretEdge: Sendable {
        case top
        case bottom
    }

    let caretEdge: CaretEdge
    var caretX: CGFloat = 34
    var cornerRadius: CGFloat = 16
    var caretWidth: CGFloat = 18
    var caretHeight: CGFloat = 10

    func path(in rect: CGRect) -> Path {
        let r = min(cornerRadius, min(rect.width, max(0, rect.height - caretHeight)) / 2)
        let topY = caretEdge == .top ? rect.minY + caretHeight : rect.minY
        let bottomY = caretEdge == .bottom ? rect.maxY - caretHeight : rect.maxY
        let halfCaret = caretWidth / 2
        let minCaretX = rect.minX + r + halfCaret + 4
        let maxCaretX = rect.maxX - r - halfCaret - 4
        let cx = min(max(rect.minX + caretX, minCaretX), max(minCaretX, maxCaretX))

        var p = Path()
        // Start right after the top-left corner arc.
        p.move(to: CGPoint(x: rect.minX + r, y: topY))
        if caretEdge == .top {
            p.addLine(to: CGPoint(x: cx - halfCaret, y: topY))
            p.addLine(to: CGPoint(x: cx, y: rect.minY))
            p.addLine(to: CGPoint(x: cx + halfCaret, y: topY))
        }
        p.addLine(to: CGPoint(x: rect.maxX - r, y: topY))
        p.addArc(
            center: CGPoint(x: rect.maxX - r, y: topY + r),
            radius: r,
            startAngle: .degrees(-90),
            endAngle: .degrees(0),
            clockwise: false
        )
        p.addLine(to: CGPoint(x: rect.maxX, y: bottomY - r))
        p.addArc(
            center: CGPoint(x: rect.maxX - r, y: bottomY - r),
            radius: r,
            startAngle: .degrees(0),
            endAngle: .degrees(90),
            clockwise: false
        )
        if caretEdge == .bottom {
            p.addLine(to: CGPoint(x: cx + halfCaret, y: bottomY))
            p.addLine(to: CGPoint(x: cx, y: rect.maxY))
            p.addLine(to: CGPoint(x: cx - halfCaret, y: bottomY))
        }
        p.addLine(to: CGPoint(x: rect.minX + r, y: bottomY))
        p.addArc(
            center: CGPoint(x: rect.minX + r, y: bottomY - r),
            radius: r,
            startAngle: .degrees(90),
            endAngle: .degrees(180),
            clockwise: false
        )
        p.addLine(to: CGPoint(x: rect.minX, y: topY + r))
        p.addArc(
            center: CGPoint(x: rect.minX + r, y: topY + r),
            radius: r,
            startAngle: .degrees(180),
            endAngle: .degrees(270),
            clockwise: false
        )
        p.closeSubpath()
        return p
    }
}

/// High-contrast pointer-caret tooltip physically anchored directly beneath the latest foreign
/// message bubble. Teaches one gesture at a time (`1 of 3` -> `2 of 3` -> `3 of 3`), never overlaps
/// `DeepImmersionTooltipCard`, and permanently disappears the moment each gesture is performed.
struct AnchoredGestureTooltip: View {
    let coach: GestureDiscoveryCoach
    let reading: ChatReadingState
    let mode: ImmersionMode
    let nativeLanguageCode: String
    let composing: Bool
    let voiceActive: Bool
    let onOpenGuide: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.layoutDirection) private var layoutDirection
    @State private var owner = UUID()
    @State private var measuredWidth: CGFloat = 312

    private var tooltipVisible: Bool {
        mode == .fullMessages && !coach.deepImmersionTooltipDismissed
    }

    private var activeStep: GestureDiscoveryCoachStore.Step? {
        guard !tooltipVisible, !composing, !voiceActive, !reading.revealing else {
            return nil
        }
        return coach.currentStep
    }

    private var nativeLanguageName: String {
        let name = VipiLanguage.named(nativeLanguageCode).localizedName
        return name.isEmpty ? String(localized: "your language") : name
    }

    private func content(
        for step: GestureDiscoveryCoachStore.Step
    ) -> (symbol: String, headline: String, body: String, progress: String) {
        switch step {
        case .tapToHear:
            return (
                "speaker.wave.2.fill",
                String(localized: "Tap to hear aloud"),
                String(localized: "Tap this message to hear natural pronunciation."),
                String(localized: "1/3")
            )
        case .holdToReveal:
            return (
                "hand.point.up.left.fill",
                String(localized: "Hold anywhere to peek in \(nativeLanguageName)"),
                String(localized: "Press and hold anywhere on screen — no need to aim."),
                String(localized: "2/3")
            )
        case .pinchForGrammar:
            return (
                "arrow.up.left.and.arrow.down.right",
                String(localized: "Pinch with 2 fingers for grammar"),
                String(localized: "Spread 2 fingers on a message for instant sentence anatomy."),
                String(localized: "3/3")
            )
        }
    }

    private var caretOffset: CGFloat {
        layoutDirection == .rightToLeft ? max(36, measuredWidth - 42) : 42
    }

    var body: some View {
        Group {
            if let step = activeStep {
                let copy = content(for: step)
                let bubbleShape = TooltipBubbleShape(caretEdge: .top, caretX: caretOffset)
                HStack(spacing: 0) {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(alignment: .top, spacing: 10) {
                            Image(systemName: copy.symbol)
                                .font(.system(size: 15, weight: .bold))
                                .foregroundStyle(VipiDesign.ink)
                                .frame(width: 32, height: 32)
                                .background(VipiDesign.canvas, in: Circle())
                                .accessibilityHidden(true)

                            VStack(alignment: .leading, spacing: 3) {
                                HStack(alignment: .firstTextBaseline, spacing: 8) {
                                    Text(copy.headline)
                                        .font(.system(size: 15.5, weight: .bold))
                                        .foregroundStyle(VipiDesign.canvas)
                                        .fixedSize(horizontal: false, vertical: true)
                                        .accessibilityAddTraits(.isHeader)
                                    Spacer(minLength: 4)
                                    Text(copy.progress)
                                        .font(.caption2.weight(.bold))
                                        .foregroundStyle(VipiDesign.canvas.opacity(0.72))
                                        .monospacedDigit()
                                }
                                Text(copy.body)
                                    .font(.system(size: 13.5, weight: .regular))
                                    .foregroundStyle(VipiDesign.canvas.opacity(0.86))
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                        }

                        HStack(spacing: 10) {
                            Button {
                                VipiHaptics.selectionChanged()
                                withVipiAnimation(VipiMotion.exitFast, reduceMotion: reduceMotion) {
                                    coach.dismiss()
                                }
                            } label: {
                                Text("Got it")
                                    .font(.system(size: 13.5, weight: .bold))
                                    .foregroundStyle(VipiDesign.ink)
                                    .padding(.horizontal, 14)
                                    .frame(minHeight: 36)
                                    .background(VipiDesign.canvas, in: Capsule())
                                    .contentShape(Capsule())
                            }
                            .buttonStyle(VipiPressStyle())
                            .accessibilityIdentifier("gesture-coach-dismiss-button")

                            Button {
                                VipiHaptics.selectionChanged()
                                onOpenGuide()
                            } label: {
                                Text("All gestures")
                                    .font(.system(size: 13.5, weight: .semibold))
                                    .foregroundStyle(VipiDesign.canvas)
                                    .padding(.horizontal, 12)
                                    .frame(minHeight: 36)
                                    .background(VipiDesign.canvas.opacity(0.14), in: Capsule())
                                    .overlay(
                                        Capsule().strokeBorder(VipiDesign.canvas.opacity(0.28), lineWidth: 1)
                                    )
                                    .contentShape(Capsule())
                            }
                            .buttonStyle(VipiPressStyle())
                            .accessibilityIdentifier("gesture-coach-guide-button")

                            Spacer(minLength: 0)
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.top, 22)
                    .padding(.bottom, 13)
                    .frame(maxWidth: 312, alignment: .leading)
                    .background {
                        bubbleShape
                            .fill(VipiDesign.ink)
                            .shadow(color: Color.black.opacity(0.24), radius: 14, y: 5)
                    }
                    .overlay(
                        bubbleShape.stroke(VipiDesign.highlight.opacity(0.7), lineWidth: 1.25)
                    )
                    .onGeometryChange(for: CGFloat.self) {
                        $0.size.width
                    } action: {
                        if abs(measuredWidth - $0) > 1 { measuredWidth = $0 }
                    }
                    .onGeometryChange(for: CGRect.self) {
                        $0.frame(in: .global)
                    } action: {
                        reading.setHintFrame($0, owner: owner)
                    }
                    .onDisappear {
                        reading.removeHintFrame(owner: owner)
                    }
                    .accessibilityElement(children: .contain)
                    .accessibilityIdentifier("gesture-coach-tooltip")
                    Spacer(minLength: 0)
                }
                .padding(.top, 1)
                .padding(.bottom, 4)
                .transition(
                    reduceMotion
                        ? .opacity
                        : .opacity.combined(with: .scale(scale: 0.94, anchor: .topLeading))
                            .combined(with: .move(edge: .top))
                )
            } else {
                EmptyView()
            }
        }
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy,
            value: activeStep
        )
    }
}

/// Large, high-contrast, non-interactive pointer-caret tooltip floating cleanly above the composer
/// pointing upward toward the revealed messages during the user's first three Hold-to-Reveal gestures.
struct LongPressDisambiguationTooltip: View {
    let coach: GestureDiscoveryCoach
    let reading: ChatReadingState

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var measuredWidth: CGFloat = 312

    private var visible: Bool {
        reading.revealing && coach.canShowHoldDisambiguation
    }

    @ViewBuilder
    private func legendItem(text: LocalizedStringKey) -> some View {
        Text(text)
            .font(.system(size: 12.5, weight: .semibold))
            .foregroundStyle(VipiDesign.canvas)
            .padding(.horizontal, 9)
            .padding(.vertical, 5)
            .background(VipiDesign.canvas.opacity(0.14), in: Capsule())
            .lineLimit(1)
    }

    var body: some View {
        ZStack {
            if visible {
                let bubbleShape = TooltipBubbleShape(caretEdge: .top, caretX: measuredWidth / 2)
                VStack(alignment: .leading, spacing: 10) {
                    HStack(spacing: 10) {
                        Image(systemName: "hand.point.up.left.fill")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(VipiDesign.ink)
                            .frame(width: 32, height: 32)
                            .background(VipiDesign.canvas, in: Circle())
                            .accessibilityHidden(true)
                        Text("Holding anywhere peeks the original")
                            .font(.system(size: 15.5, weight: .bold))
                            .foregroundStyle(VipiDesign.canvas)
                            .fixedSize(horizontal: false, vertical: true)
                    }

                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 6) {
                            legendItem(text: "Tap → Hear")
                            legendItem(text: "Tap + → React")
                            legendItem(text: "Pinch → Grammar")
                        }
                        VStack(alignment: .leading, spacing: 6) {
                            HStack(spacing: 6) {
                                legendItem(text: "Tap → Hear")
                                legendItem(text: "Tap + → React")
                            }
                            legendItem(text: "Pinch → Grammar")
                        }
                        VStack(alignment: .leading, spacing: 6) {
                            legendItem(text: "Tap → Hear")
                            legendItem(text: "Tap + → React")
                            legendItem(text: "Pinch → Grammar")
                        }
                    }
                }
                .padding(.horizontal, 14)
                .padding(.top, 22)
                .padding(.bottom, 13)
                .frame(maxWidth: 312, alignment: .leading)
                .background {
                    bubbleShape
                        .fill(VipiDesign.ink)
                        .shadow(color: Color.black.opacity(0.28), radius: 16, y: 6)
                }
                .overlay(bubbleShape.stroke(VipiDesign.highlight.opacity(0.85), lineWidth: 1.5))
                .onGeometryChange(for: CGFloat.self) {
                    $0.size.width
                } action: {
                    if abs(measuredWidth - $0) > 1 { measuredWidth = $0 }
                }
                .accessibilityIdentifier("long-press-disambiguation-tooltip")
                .transition(
                    reduceMotion
                        ? .opacity
                        : .opacity.combined(with: .move(edge: .bottom)).combined(with: .scale(scale: 0.95))
                )
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(!visible)
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy,
            value: visible
        )
    }
}
