import Foundation
import SwiftUI
import VipiCore

/// Persists dismissal of the in-chat Deep Immersion onboarding card (`"deep-immersion-tooltip-v1-dismissed"`).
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

/// Editorial in-chat card explaining Deep Immersion the first time a user enters a DM or Group chat.
/// Shows only when `mode == .fullMessages` and the user has not yet chosen Shallow or Keep Deep.
struct DeepImmersionTooltipCard: View {
    let onSwitchToShallow: () -> Void
    let onKeepDeep: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center, spacing: 10) {
                Image(systemName: "water.waves")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .frame(width: 32, height: 32)
                    .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                    .accessibilityHidden(true)

                Text("Deep Immersion is on")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .accessibilityAddTraits(.isHeader)

                Spacer(minLength: 0)
            }

            Text(
                "Messages appear in your friend's language first. Hold anywhere to peek in your language — or switch to Shallow for side-by-side translation."
            )
            .font(.footnote)
            .foregroundStyle(VipiDesign.secondary)
            .fixedSize(horizontal: false, vertical: true)

            HStack(spacing: 10) {
                Button {
                    VipiHaptics.selectionChanged()
                    onSwitchToShallow()
                } label: {
                    Text("Switch to Shallow")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(VipiDesign.onHighlight)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 44)
                        .frame(maxWidth: .infinity)
                        .background(VipiDesign.highlight, in: Capsule())
                        .contentShape(Capsule())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("deep-immersion-switch-shallow")

                Button {
                    VipiHaptics.selectionChanged()
                    onKeepDeep()
                } label: {
                    Text("Keep Deep")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 44)
                        .frame(maxWidth: .infinity)
                        .background(VipiDesign.canvas, in: Capsule())
                        .overlay(
                            Capsule().strokeBorder(VipiDesign.outline.opacity(0.55), lineWidth: 1)
                        )
                        .contentShape(Capsule())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("deep-immersion-keep-deep")
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(VipiDesign.highlight.opacity(0.28), lineWidth: 1)
        )
        .shadow(color: Color.black.opacity(0.06), radius: 8, y: 2)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("deep-immersion-tooltip")
    }
}

/// Self-contained host banner that hides automatically after dismissal or switching to Shallow.
struct DeepImmersionTooltipBanner: View {
    let mode: ImmersionMode
    let onSwitchToShallow: () -> Void
    var defaults: UserDefaults = .standard
    var onDismissed: (() -> Void)? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var dismissed: Bool

    init(
        mode: ImmersionMode,
        onSwitchToShallow: @escaping () -> Void,
        defaults: UserDefaults = .standard,
        onDismissed: (() -> Void)? = nil
    ) {
        self.mode = mode
        self.onSwitchToShallow = onSwitchToShallow
        self.defaults = defaults
        self.onDismissed = onDismissed
        _dismissed = State(initialValue: DeepImmersionTooltipStore.isDismissed(defaults: defaults))
    }

    var body: some View {
        if mode == .fullMessages && !dismissed {
            DeepImmersionTooltipCard(
                onSwitchToShallow: {
                    DeepImmersionTooltipStore.markDismissed(defaults: defaults)
                    onDismissed?()
                    withVipiAnimation(
                        .spring(response: 0.34, dampingFraction: 0.86),
                        reduceMotion: reduceMotion,
                        reduced: VipiMotion.reducedFade
                    ) {
                        dismissed = true
                        onSwitchToShallow()
                    }
                },
                onKeepDeep: {
                    DeepImmersionTooltipStore.markDismissed(defaults: defaults)
                    onDismissed?()
                    withVipiAnimation(
                        .spring(response: 0.34, dampingFraction: 0.86),
                        reduceMotion: reduceMotion,
                        reduced: VipiMotion.reducedFade
                    ) {
                        dismissed = true
                    }
                }
            )
            .transition(
                reduceMotion
                    ? .opacity
                    : .opacity.combined(with: .move(edge: .top)).combined(with: .scale(scale: 0.97))
            )
            .onAppear {
                dismissed = DeepImmersionTooltipStore.isDismissed(defaults: defaults)
            }
        }
    }
}
