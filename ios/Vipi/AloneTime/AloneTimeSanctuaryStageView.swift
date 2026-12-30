import SwiftUI
import VipiCore

enum AloneTimeDialGeometry {
    static func dialSweepDegrees(for preset: AloneTimeDurationPreset) -> Double {
        switch preset {
        case .minutes25: return 95.0
        case .minutes45: return 165.0
        case .minutes90: return 255.0
        case .untilMorning: return 330.0
        }
    }

    static func dialDisplayNumerals(for preset: AloneTimeDurationPreset) -> String {
        switch preset {
        case .minutes25: return "25:00"
        case .minutes45: return "45:00"
        case .minutes90: return "90:00"
        case .untilMorning: return "07:00"
        }
    }

    static func stepNextPreset(_ current: AloneTimeDurationPreset) -> AloneTimeDurationPreset {
        let all = AloneTimeDurationPreset.allCases
        let idx = all.firstIndex(of: current) ?? 1
        return all[(idx + 1) % all.count]
    }

    static func preset(forClockwiseDegrees deg: Double) -> AloneTimeDurationPreset {
        let norm = (deg.truncatingRemainder(dividingBy: 360.0) + 360.0)
            .truncatingRemainder(dividingBy: 360.0)
        if norm < 115.0 { return .minutes25 }
        if norm < 210.0 { return .minutes45 }
        if norm < 295.0 { return .minutes90 }
        return .untilMorning
    }
}

/// Pure 4-4-6 breathing cadence model (`4s Inhale · 4s Hold · 6s Exhale = 14s` cycle).
enum SanctuaryBreathPhase: Equatable, Sendable {
    case inhale(secondsRemaining: Int)
    case hold(secondsRemaining: Int)
    case exhale(secondsRemaining: Int)

    static let cycleSeconds = 14.0

    var shortLabel: String {
        switch self {
        case .inhale: return String(localized: "Inhale")
        case .hold: return String(localized: "Hold")
        case .exhale: return String(localized: "Exhale")
        }
    }

    var label: String {
        switch self {
        case .inhale: return String(localized: "Inhale gently")
        case .hold: return String(localized: "Hold softly")
        case .exhale: return String(localized: "Exhale slowly")
        }
    }

    var countdownText: String {
        switch self {
        case .inhale(let s), .hold(let s), .exhale(let s):
            return "\(s)s"
        }
    }

    var phaseKey: String {
        switch self {
        case .inhale: return "inhale"
        case .hold: return "hold"
        case .exhale: return "exhale"
        }
    }

    static func evaluate(elapsedSeconds: Double) -> (phase: SanctuaryBreathPhase, expansion: Double) {
        let frame = evaluateFrame(elapsedSeconds: elapsedSeconds)
        return (frame.phase, frame.expansion)
    }

    static func evaluateFrame(elapsedSeconds: Double) -> SanctuaryBreathFrame {
        let raw = elapsedSeconds.truncatingRemainder(dividingBy: cycleSeconds)
        let norm = raw < 0 ? raw + cycleSeconds : raw
        let phase: SanctuaryBreathPhase
        let phaseProgress: Double
        let expansion: Double
        if norm < 4.0 {
            let p = norm / 4.0
            phase = .inhale(secondsRemaining: max(1, Int(ceil(4.0 - norm))))
            phaseProgress = p
            expansion = 0.5 - 0.5 * cos(p * .pi)
        } else if norm < 8.0 {
            phase = .hold(secondsRemaining: max(1, Int(ceil(8.0 - norm))))
            phaseProgress = (norm - 4.0) / 4.0
            expansion = 1.0
        } else {
            let p = (norm - 8.0) / 6.0
            phase = .exhale(secondsRemaining: max(1, Int(ceil(14.0 - norm))))
            phaseProgress = p
            expansion = 0.5 + 0.5 * cos(p * .pi)
        }
        return SanctuaryBreathFrame(
            phase: phase,
            phaseProgress: min(1.0, max(0.0, phaseProgress)),
            expansion: min(1.0, max(0.0, expansion)),
            orbScale: 0.88 + expansion * 0.22,
            horizonLift: expansion * 0.14,
            glowAlpha: 0.22 + expansion * 0.30
        )
    }
}

struct SanctuaryBreathFrame: Equatable, Sendable {
    let phase: SanctuaryBreathPhase
    let phaseProgress: Double
    let expansion: Double
    let orbScale: Double
    let horizonLift: Double
    let glowAlpha: Double

    static let calmRest = SanctuaryBreathFrame(
        phase: .inhale(secondsRemaining: 4),
        phaseProgress: 0.0,
        expansion: 0.08,
        orbScale: 0.94,
        horizonLift: 0.04,
        glowAlpha: 0.24
    )
}

extension SanctuarySoundscape {
    /// Display order matching Headspace/Calm serene rhythm (`Rain · Hearth · Breeze · Silence`).
    static let sanctuaryOrder: [SanctuarySoundscape] = [
        .rainOnRoof, .warmHearth, .nightBreeze, .stillSilence
    ]
}

/// Atmospheric twilight palette that shifts softly with each ambient soundscape.
struct SanctuaryAtmospherePalette: Equatable, Sendable {
    let skyTopHex: UInt32
    let skyMidHex: UInt32
    let skyHorizonHex: UInt32
    let waveBackHex: UInt32
    let waveFrontHex: UInt32
    let haloAccentHex: UInt32

    var skyTop: Color { Color(rgbHex: skyTopHex) }
    var skyMid: Color { Color(rgbHex: skyMidHex) }
    var skyHorizon: Color { Color(rgbHex: skyHorizonHex) }
    var waveBack: Color { Color(rgbHex: waveBackHex) }
    var waveFront: Color { Color(rgbHex: waveFrontHex) }
    var haloAccent: Color { Color(rgbHex: haloAccentHex) }
}

enum SanctuaryAtmospherePalettes {
    static let rain = SanctuaryAtmospherePalette(
        skyTopHex: 0x13192B,
        skyMidHex: 0x22334E,
        skyHorizonHex: 0x3E5974,
        waveBackHex: 0x1E2D45,
        waveFrontHex: 0x111928,
        haloAccentHex: 0xCDE0EF
    )
    static let hearth = SanctuaryAtmospherePalette(
        skyTopHex: 0x1D131F,
        skyMidHex: 0x422533,
        skyHorizonHex: 0x8A5045,
        waveBackHex: 0x341C29,
        waveFrontHex: 0x170F19,
        haloAccentHex: 0xF7D4A8
    )
    static let breeze = SanctuaryAtmospherePalette(
        skyTopHex: 0x111C1D,
        skyMidHex: 0x1F3638,
        skyHorizonHex: 0x3E635C,
        waveBackHex: 0x182C2E,
        waveFrontHex: 0x0E1718,
        haloAccentHex: 0xD0E5D9
    )
    static let silence = SanctuaryAtmospherePalette(
        skyTopHex: 0x171327,
        skyMidHex: 0x2E2448,
        skyHorizonHex: 0x604870,
        waveBackHex: 0x251B38,
        waveFrontHex: 0x130E20,
        haloAccentHex: 0xF3DBC4
    )

    static func forSoundscape(_ soundscape: SanctuarySoundscape) -> SanctuaryAtmospherePalette {
        switch soundscape {
        case .rainOnRoof: return rain
        case .warmHearth: return hearth
        case .nightBreeze: return breeze
        case .stillSilence: return silence
        }
    }
}

func formatSanctuaryCountdown(totalSeconds: Int) -> String {
    let remSec = max(0, totalSeconds)
    let hours = remSec / 3_600
    let mins = (remSec % 3_600) / 60
    let secs = remSec % 60
    if hours > 0 {
        return String(format: "%d:%02d:%02d", hours, mins, secs)
    }
    return String(format: "%02d:%02d", mins, secs)
}

private extension Color {
    init(rgbHex: UInt32) {
        let r = Double((rgbHex >> 16) & 0xFF) / 255.0
        let g = Double((rgbHex >> 8) & 0xFF) / 255.0
        let b = Double(rgbHex & 0xFF) / 255.0
        self.init(red: r, green: g, blue: b)
    }
}

/// Full-bleed slow-breathing twilight canvas shifting softly with the chosen ambient sound.
struct SanctuaryFullBleedAtmosphereCanvas: View {
    let soundscape: SanctuarySoundscape
    let breathFrame: SanctuaryBreathFrame
    let reduceMotion: Bool

    private static let starPoints: [(CGFloat, CGFloat)] = [
        (0.14, 0.14), (0.29, 0.09), (0.73, 0.12),
        (0.86, 0.21), (0.61, 0.19), (0.20, 0.26),
        (0.48, 0.07)
    ]

    var body: some View {
        let palette = SanctuaryAtmospherePalettes.forSoundscape(soundscape)
        ZStack {
            LinearGradient(
                stops: [
                    .init(color: palette.skyTop, location: 0.0),
                    .init(color: palette.skyMid, location: 0.44),
                    .init(color: palette.skyHorizon, location: 0.76),
                    .init(color: palette.waveFront, location: 1.0)
                ],
                startPoint: .top,
                endPoint: .bottom
            )

            Canvas { ctx, size in
                let lift = CGFloat(breathFrame.horizonLift)
                let drift = CGFloat(sin(breathFrame.phaseProgress * .pi * 2.0) * 0.018) * size.height
                let starAlpha = 0.20 + breathFrame.horizonLift * 0.65

                for (fx, fy) in Self.starPoints {
                    let radius: CGFloat = 1.6
                    let rect = CGRect(
                        x: size.width * fx - radius,
                        y: size.height * fy - radius,
                        width: radius * 2,
                        height: radius * 2
                    )
                    ctx.fill(Path(ellipseIn: rect), with: .color(palette.haloAccent.opacity(starAlpha)))
                }

                let haloCenter = CGPoint(x: size.width * 0.5, y: size.height * (0.41 - lift * 0.12))
                let haloRadius = min(size.width, size.height) * CGFloat(0.72 * breathFrame.orbScale)
                ctx.fill(
                    Path(
                        ellipseIn: CGRect(
                            x: haloCenter.x - haloRadius,
                            y: haloCenter.y - haloRadius,
                            width: haloRadius * 2,
                            height: haloRadius * 2
                        )
                    ),
                    with: .radialGradient(
                        Gradient(colors: [
                            palette.haloAccent.opacity(breathFrame.glowAlpha * 0.44),
                            palette.skyHorizon.opacity(breathFrame.glowAlpha * 0.24),
                            .clear
                        ]),
                        center: haloCenter,
                        startRadius: 4,
                        endRadius: haloRadius
                    )
                )

                var backWave = Path()
                let backBaseY = size.height * (0.78 - lift * 0.28)
                backWave.move(to: CGPoint(x: 0, y: backBaseY))
                backWave.addCurve(
                    to: CGPoint(x: size.width, y: size.height * (0.73 - lift * 0.26)),
                    control1: CGPoint(
                        x: size.width * 0.28,
                        y: size.height * (0.70 - lift * 0.34) + drift
                    ),
                    control2: CGPoint(
                        x: size.width * 0.68,
                        y: size.height * (0.81 - lift * 0.20) - drift
                    )
                )
                backWave.addLine(to: CGPoint(x: size.width, y: size.height))
                backWave.addLine(to: CGPoint(x: 0, y: size.height))
                backWave.closeSubpath()
                ctx.fill(backWave, with: .color(palette.waveBack.opacity(0.80)))

                var frontWave = Path()
                let frontBaseY = size.height * (0.85 - lift * 0.16)
                frontWave.move(to: CGPoint(x: 0, y: frontBaseY))
                frontWave.addCurve(
                    to: CGPoint(x: size.width, y: size.height * (0.84 - lift * 0.16)),
                    control1: CGPoint(
                        x: size.width * 0.35,
                        y: size.height * (0.90 - lift * 0.12) - drift
                    ),
                    control2: CGPoint(
                        x: size.width * 0.66,
                        y: size.height * (0.79 - lift * 0.20) + drift
                    )
                )
                frontWave.addLine(to: CGPoint(x: size.width, y: size.height))
                frontWave.addLine(to: CGPoint(x: 0, y: size.height))
                frontWave.closeSubpath()
                ctx.fill(frontWave, with: .color(palette.waveFront.opacity(0.94)))
            }
        }
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.9), value: soundscape)
        .ignoresSafeArea()
    }
}

/// Centered breathing halo and thin circular countdown ring cradling the resting character.
struct SanctuaryFocalHalo<Avatar: View>: View {
    let breathFrame: SanctuaryBreathFrame
    let isActive: Bool
    let progressFraction: Double
    let accentColor: Color
    @ViewBuilder let avatarContent: () -> Avatar

    var body: some View {
        let clamped = min(1.0, max(0.0, progressFraction))
        let ringWidth: CGFloat = isActive ? 2.5 : 1.25
        ZStack {
            Circle()
                .fill(
                    RadialGradient(
                        colors: [
                            accentColor.opacity(breathFrame.glowAlpha * 0.72),
                            accentColor.opacity(breathFrame.glowAlpha * 0.20),
                            .clear
                        ],
                        center: .center,
                        startRadius: 10,
                        endRadius: 120
                    )
                )
                .frame(width: 244, height: 244)
                .scaleEffect(breathFrame.orbScale)

            Circle()
                .stroke(accentColor.opacity(isActive ? 0.20 : 0.16), lineWidth: ringWidth)
                .frame(width: 200, height: 200)

            if isActive && clamped > 0.005 {
                Circle()
                    .trim(from: 0, to: clamped)
                    .stroke(
                        accentColor.opacity(0.88),
                        style: StrokeStyle(lineWidth: ringWidth + 0.5, lineCap: .round)
                    )
                    .rotationEffect(.degrees(-90))
                    .frame(width: 200, height: 200)
            }

            avatarContent()
                .frame(width: 142, height: 142)
                .clipShape(Circle())
                .padding(5)
                .background(accentColor.opacity(0.12), in: Circle())
                .overlay(Circle().stroke(accentColor.opacity(0.22), lineWidth: 1))
        }
        .frame(width: 244, height: 244)
    }
}

/// Calm duration pills (`15m · 30m · 1h · 2h`).
struct SanctuaryDurationPills: View {
    let selected: SanctuaryQuickDuration
    let accentColor: Color
    let onSelect: (SanctuaryQuickDuration) -> Void

    private let warmWhite = Color(red: 1.0, green: 0.973, blue: 0.933)

    var body: some View {
        HStack(spacing: 8) {
            ForEach(SanctuaryQuickDuration.sanctuaryPresets) { option in
                let active = option == selected
                Button {
                    VipiHaptics.selectionChanged()
                    onSelect(option)
                } label: {
                    Text(verbatim: option.label)
                        .font(.subheadline.weight(active ? .semibold : .regular))
                        .foregroundStyle(active ? warmWhite : warmWhite.opacity(0.68))
                        .padding(.horizontal, 16)
                        .frame(minWidth: 56, minHeight: 44)
                        .background(active ? accentColor.opacity(0.24) : .clear, in: Capsule())
                        .overlay(
                            Capsule().stroke(
                                active ? accentColor.opacity(0.72) : Color.white.opacity(0.16),
                                lineWidth: 1
                            )
                        )
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityAddTraits(active ? .isSelected : [])
                .accessibilityIdentifier("alone-time-duration-\(option.rawValue)")
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("alone-time-duration-pills")
    }
}

/// Minimal ambient sound selector (`Rain · Hearth · Breeze · Silence`) without boxy card walls.
struct SanctuarySoundSelector: View {
    let selected: SanctuarySoundscape
    let accentColor: Color
    let onSelect: (SanctuarySoundscape) -> Void

    private let warmWhite = Color(red: 1.0, green: 0.973, blue: 0.933)

    var body: some View {
        HStack(spacing: 4) {
            ForEach(SanctuarySoundscape.sanctuaryOrder) { item in
                let active = item == selected
                Button {
                    VipiHaptics.selectionChanged()
                    onSelect(item)
                } label: {
                    HStack(spacing: 6) {
                        if active {
                            Circle()
                                .fill(accentColor)
                                .frame(width: 6, height: 6)
                        }
                        Text(verbatim: item.shortLabel)
                            .font(.subheadline.weight(active ? .medium : .regular))
                            .foregroundStyle(active ? warmWhite : warmWhite.opacity(0.58))
                            .lineLimit(1)
                    }
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
                    .background(active ? Color.white.opacity(0.12) : .clear, in: Capsule())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityAddTraits(active ? .isSelected : [])
                .accessibilityIdentifier("alone-time-sound-\(item.rawValue)")
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("alone-time-sound-selector")
    }
}
