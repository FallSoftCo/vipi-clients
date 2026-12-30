import SwiftUI

/// Calm 1200ms sinusoidal halo ring pulsing behind the held inline voice button (30fps cap).
/// Pauses automatically when inactive, offscreen, backgrounded, or under Reduce Motion.
struct VoiceRecordingHalo: View {
    let active: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.vipiThemeId) private var themeId
    @State private var appeared = false

    private static let cycleSeconds: Double = 1.2

    private var shouldPulse: Bool {
        active && appeared && scenePhase == .active && !reduceMotion
    }

    var body: some View {
        let accent = VipiPalette.color(.waveformPlayed, theme: themeId)
        Group {
            if active {
                if reduceMotion {
                    Circle()
                        .stroke(accent.opacity(0.32), lineWidth: 2)
                        .frame(width: 60, height: 60)
                        .transition(.opacity)
                } else {
                    TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !shouldPulse)) { context in
                        let phase = (context.date.timeIntervalSinceReferenceDate / Self.cycleSeconds) * (2.0 * .pi)
                        let wave = 0.5 * (1.0 + sin(phase))
                        Circle()
                            .stroke(accent.opacity(0.36 - 0.22 * wave), lineWidth: 2.5)
                            .fill(accent.opacity(0.16 - 0.10 * wave))
                            .frame(width: 46, height: 46)
                            .scaleEffect(1.24 + 0.36 * wave)
                    }
                    .transition(.opacity)
                }
            }
        }
        .frame(width: 46, height: 46)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .onAppear { appeared = true }
        .onDisappear { appeared = false }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.exitFast, value: active)
    }
}

@MainActor private final class VoiceWaveformRing {
    private(set) var bars: [Double]
    private var smoothed: Double = 0
    private var lastSampleTime: TimeInterval = 0

    init(count: Int) {
        self.bars = Array(repeating: 0, count: count)
    }

    func sample(at time: TimeInterval, rawLevel: Double) {
        guard time - lastSampleTime >= (1.0 / 36.0) else { return }
        lastSampleTime = time
        let clamped = rawLevel.isFinite ? min(1.0, max(0.0, rawLevel)) : 0
        smoothed = smoothed * 0.52 + clamped * 0.48
        bars.removeFirst()
        bars.append(smoothed)
    }

    func reset() {
        smoothed = 0
        lastSampleTime = 0
        for index in bars.indices {
            bars[index] = 0
        }
    }
}

/// 30fps rolling waveform strip for active inline voice recording.
/// Paused when not recording, offscreen, backgrounded, or under Reduce Motion.
struct VoiceLevelVisualizer: View {
    let isRecording: Bool
    let level: () -> Double

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.vipiThemeId) private var themeId
    @State private var appeared = false
    @State private var ring = VoiceWaveformRing(count: 14)

    private var shouldTick: Bool {
        isRecording && appeared && scenePhase == .active && !reduceMotion
    }

    var body: some View {
        let activeColor = VipiPalette.color(.waveformPlayed, theme: themeId)
        let restingColor = VipiPalette.color(.waveformUnplayed, theme: themeId)
        Group {
            if isRecording {
                TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !shouldTick)) { context in
                    let bars = currentBars(at: context.date.timeIntervalSinceReferenceDate)
                    HStack(spacing: 2) {
                        ForEach(bars.indices, id: \.self) { index in
                            let magnitude = bars[index]
                            let progress = Double(index + 1) / Double(bars.count)
                            let barHeight: CGFloat = reduceMotion ? 6 : CGFloat(4 + magnitude * 16)
                            Capsule()
                                .fill(
                                    magnitude > 0.08
                                        ? activeColor.opacity(0.45 + 0.55 * progress)
                                        : restingColor
                                )
                                .frame(width: 2.5, height: barHeight)
                        }
                    }
                    .frame(height: 22, alignment: .center)
                }
                .accessibilityHidden(true)
            }
        }
        .onAppear { appeared = true }
        .onDisappear {
            appeared = false
            ring.reset()
        }
        .onChange(of: isRecording) { _, active in
            if !active {
                ring.reset()
            }
        }
    }

    private func currentBars(at timestamp: TimeInterval) -> [Double] {
        if shouldTick {
            ring.sample(at: timestamp, rawLevel: level())
        }
        return ring.bars
    }
}
