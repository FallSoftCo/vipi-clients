import SwiftUI
import VipiCore

/// Pure pulse state driving the Custom Sounds animated character vignette.
struct CustomSoundPulseState: Equatable, Sendable {
    let isAnimating: Bool
    let isRecording: Bool
    let isPreviewing: Bool
    let ringCount: Int
    let showMusicalNotes: Bool
    let statusCaption: String

    nonisolated static func resolve(
        phase: CustomSoundAudioEngine.Phase,
        isPlayingPreview: Bool,
        selectedPreset: CustomSoundPreset?,
        pulseBurstActive: Bool = false
    ) -> CustomSoundPulseState {
        let isRecording = phase == .recording
        let isPreviewing = isPlayingPreview || pulseBurstActive
        let isAnimating = isRecording || isPreviewing
        let caption: String
        if isRecording {
            caption = String(localized: "Listening… keep it calm and brief")
        } else if isPlayingPreview || pulseBurstActive {
            if let selectedPreset {
                caption = String(
                    format: String(localized: "Playing %1$@"), selectedPreset.localizedTitle
                )
            } else {
                caption = String(localized: "Playing preview")
            }
        } else if let selectedPreset {
            caption = selectedPreset.localizedTitle
        } else if phase == .ready {
            caption = String(localized: "Ready to preview")
        } else {
            caption = String(localized: "Tap a chime or record your own")
        }
        return CustomSoundPulseState(
            isAnimating: isAnimating,
            isRecording: isRecording,
            isPreviewing: isPreviewing,
            ringCount: isAnimating ? 3 : 1,
            showMusicalNotes: isPreviewing,
            statusCaption: caption
        )
    }

    nonisolated static func ringScale(ringIndex: Int, wavePhase: CGFloat, isAnimating: Bool) -> CGFloat {
        guard isAnimating else { return 0.72 + CGFloat(ringIndex) * 0.08 }
        let base = fmod(wavePhase + CGFloat(ringIndex) / 3.0, 1.0)
        return 0.62 + base * 0.56
    }

    nonisolated static func ringOpacity(ringIndex: Int, wavePhase: CGFloat, isAnimating: Bool) -> Double {
        guard isAnimating else { return 0.16 }
        let base = fmod(wavePhase + CGFloat(ringIndex) / 3.0, 1.0)
        return Double(max(0, (1.0 - base) * 0.68))
    }
}

/// Lush animated character centerpiece rendering the user's real Mirror character with expanding
/// concentric chime sound-wave arcs and floating musical notes (`♪ ♫`) reacting live to previews
/// and recording.
struct CustomSoundCharacterVignetteView: View {
    let identity: MirrorIdentityDescriptor
    let catalog: MirrorCatalog
    let pulseState: CustomSoundPulseState
    let pulseToken: Int
    let colors: MeThemeResolvedColors
    var meterSamples: [Float] = []
    var compact: Bool = false

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var waveProgress: CGFloat = 0
    @State private var noteProgress: CGFloat = 0

    private var stageHeight: CGFloat { compact ? 116 : 244 }
    private var avatarSize: CGFloat { compact ? 84 : 186 }
    private var isFullBody: Bool { catalog.species[identity.speciesId]?.fullBody == true }

    var body: some View {
        let shouldAnimate = pulseState.isAnimating && !reduceMotion
        ZStack {
            // Soft warm halo behind character
            Circle()
                .fill(
                    RadialGradient(
                        colors: [
                            (pulseState.isRecording ? VipiDesign.destructiveText : colors.accentSwatch)
                                .opacity(pulseState.isAnimating ? 0.28 : 0.16),
                            colors.horizonSky.skyHorizon.opacity(0.24),
                            .clear
                        ],
                        center: .center,
                        startRadius: compact ? 8 : 20,
                        endRadius: compact ? 62 : 124
                    )
                )
                .frame(width: stageHeight * 1.05, height: stageHeight * 1.05)
                .accessibilityHidden(true)

            // Concentric chime sound-wave arcs
            ForEach(0..<pulseState.ringCount, id: \.self) { idx in
                let scale = CustomSoundPulseState.ringScale(
                    ringIndex: idx, wavePhase: waveProgress, isAnimating: shouldAnimate
                )
                let opacity = CustomSoundPulseState.ringOpacity(
                    ringIndex: idx, wavePhase: waveProgress, isAnimating: shouldAnimate
                )
                Circle()
                    .strokeBorder(
                        pulseState.isRecording ? VipiDesign.destructiveText : colors.accentSwatch,
                        lineWidth: pulseState.isAnimating ? 2.4 : 1.2
                    )
                    .frame(width: avatarSize * 1.22, height: avatarSize * 1.22)
                    .scaleEffect(scale)
                    .opacity(opacity)
                    .accessibilityHidden(true)
            }

            // Floating musical notes reacting live on chime taps & previews
            if pulseState.showMusicalNotes && !compact {
                floatingNote("♪", xOffset: -86, baseY: -20, delayPhase: 0.0, size: 24)
                floatingNote("♫", xOffset: 84, baseY: -36, delayPhase: 0.28, size: 26)
                floatingNote("♪", xOffset: 62, baseY: 32, delayPhase: 0.56, size: 20)
                floatingNote("♫", xOffset: -64, baseY: 42, delayPhase: 0.78, size: 19)
            }

            // Live Mirror character
            MirrorAvatarCanvas(
                identity: identity,
                catalog: catalog,
                surface: .mirrorStudio,
                activeClips: pulseState.isAnimating && !reduceMotion
                    ? MirrorVectorGraphics.defaultIdleClips
                    : [],
                explicitReduceMotion: reduceMotion || !pulseState.isAnimating,
                showHybridCornerBadge: false,
                borderless: isFullBody,
                framing: isFullBody ? .fullBody : .portrait
            )
            .frame(width: avatarSize, height: avatarSize)
            .scaleEffect(
                pulseState.isPreviewing && !reduceMotion
                    ? (1.0 + 0.045 * sin(Double(noteProgress) * .pi * 2))
                    : 1.0
            )
            .accessibilityIdentifier("custom-sound-character-avatar")

            if !compact {
                VStack {
                    Spacer()
                    if pulseState.isRecording && !meterSamples.isEmpty {
                        CustomSoundLiveMeterStrip(
                            samples: meterSamples,
                            tint: VipiDesign.destructiveText
                        )
                        .frame(maxWidth: 200, maxHeight: 24)
                        .padding(.bottom, 2)
                    }
                    Text(verbatim: pulseState.statusCaption)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(colors.ink)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 5)
                        .background(colors.surface.opacity(0.88), in: Capsule())
                        .overlay(Capsule().strokeBorder(colors.separator, lineWidth: 0.75))
                }
                .padding(.bottom, 4)
            }
        }
        .frame(maxWidth: .infinity)
        .frame(height: stageHeight)
        .onChange(of: pulseState.isAnimating, initial: true) { _, animating in
            syncAnimations(animating: animating)
        }
        .onChange(of: pulseToken) { _, _ in
            guard !reduceMotion else { return }
            waveProgress = 0
            noteProgress = 0
            withAnimation(.easeOut(duration: 0.95)) {
                waveProgress = 1
                noteProgress = 1
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("custom-sound-character-vignette")
    }

    private func floatingNote(
        _ glyph: String,
        xOffset: CGFloat,
        baseY: CGFloat,
        delayPhase: CGFloat,
        size: CGFloat
    ) -> some View {
        let localPhase = fmod(noteProgress + delayPhase, 1.0)
        let driftY = reduceMotion ? CGFloat(0) : -localPhase * 34
        let alpha = reduceMotion ? 0.8 : Double(sin(localPhase * .pi)) * 0.92
        return Text(verbatim: glyph)
            .font(.system(size: size, weight: .bold))
            .foregroundStyle(colors.accentSwatch)
            .offset(x: xOffset, y: baseY + driftY)
            .opacity(alpha)
            .accessibilityHidden(true)
    }

    private func syncAnimations(animating: Bool) {
        guard animating, !reduceMotion else {
            withAnimation(.easeOut(duration: 0.2)) {
                waveProgress = 0
                noteProgress = 0
            }
            return
        }
        waveProgress = 0
        noteProgress = 0
        withAnimation(.linear(duration: 1.45).repeatForever(autoreverses: false)) {
            waveProgress = 1
        }
        withAnimation(.linear(duration: 1.8).repeatForever(autoreverses: false)) {
            noteProgress = 1
        }
    }
}

private struct CustomSoundLiveMeterStrip: View {
    let samples: [Float]
    let tint: Color

    var body: some View {
        HStack(alignment: .center, spacing: 2.5) {
            ForEach(Array(samples.suffix(24).enumerated()), id: \.offset) { _, value in
                Capsule()
                    .fill(tint.opacity(0.9))
                    .frame(width: 3, height: max(4, 22 * CGFloat(min(1, max(0.1, value)))))
            }
        }
    }
}
