import SwiftUI
import VipiCore

/// Floor `-1` trailing full-screen serene sanctuary room **Alone time** (Headspace / Calm aesthetic):
/// - Full-bleed slow-breathing twilight atmosphere shifting softly per ambient soundscape.
/// - Single centered focal halo + resting `"stargaze"` character + thin countdown ring + one Play/Stop toggle.
/// - Minimal top bar (`"Alone time"` serif whisper + crisp `44×44pt` white `×` dismiss).
/// - Duration pills (`15m · 30m · 1h · 2h`) fade away while active; clean sound selector stays calm.
/// - Zero drawer sheets, zero VIP pickers, zero settings clutter, zero shelf bars.
struct AloneTimeSanctuaryView: View {
    let store: AloneTimeLocalStore
    var theme: MeSpaceAppTheme = .guavaCream
    /// Retained for source compatibility; reachability exceptions live on Floor `-2` / Etiquette.
    var trustedContacts: [MeBotContact] = []
    var onBackToMe: @MainActor @Sendable () -> Void = {}
    var onForwardUnwindNoteToMe: @MainActor @Sendable (String) -> Void = { _ in }
    /// Retained for source compatibility; sanctuary renders zero shelf bars or auxiliary drawers.
    var onOpenShelfItem: @MainActor @Sendable (AloneTimeShelfItem) -> Void = { _ in }
    /// Optional resting character slot supplied by `App/` so `AloneTime` keeps zero `Mirror` DAG edge.
    var restingCharacterView: AnyView? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase
    @State private var unwindDraft = ""
    @State private var selectedDuration: SanctuaryQuickDuration = .minutes15
    @State private var selectedSoundscape: SanctuarySoundscape = .stillSilence
    @State private var ambientEngine = SanctuaryAmbientAudioEngine()
    @State private var breathStartDate: Date = .now
    @State private var nowTickDate: Date = .now
    @State private var lastBreathPhaseKey = ""

    private let twilightInk = Color(red: 1.0, green: 0.973, blue: 0.933)
    private let darkGlyphInk = Color(red: 0.118, green: 0.090, blue: 0.161)

    private var phase: AloneTimePhase { store.sessionState.phase }
    private var isRunning: Bool { phase == .active || phase == .quickCheckPass }
    private var isReflecting: Bool { phase == .reEntryReflection }
    private var isActive: Bool { phase.isSanctuaryActive }
    private var shouldAnimateBreath: Bool {
        scenePhase == .active && isRunning && !reduceMotion
    }

    var body: some View {
        let _ = theme.resolveColors(sanctuaryDesaturated: true)
        let palette = SanctuaryAtmospherePalettes.forSoundscape(selectedSoundscape)
        let animateBreath = shouldAnimateBreath

        TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !animateBreath)) { context in
            let sample = resolveBreathFrame(at: context.date, animateBreath: animateBreath)
            let nowMs = Int64(nowTickDate.timeIntervalSince1970 * 1_000)
            let countdownSeconds =
                isRunning
                ? store.remainingSessionSeconds(nowMs: nowMs)
                : Int(selectedDuration.durationMs / 1_000)
            let progressFraction = isRunning ? store.remainingSessionFraction(nowMs: nowMs) : 1.0
            let statusWord = resolveStatusWord(frame: sample, animateBreath: animateBreath)

            ZStack {
                SanctuaryFullBleedAtmosphereCanvas(
                    soundscape: selectedSoundscape,
                    breathFrame: sample,
                    reduceMotion: reduceMotion
                )

                VStack(spacing: 0) {
                    minimalTopBar

                    Spacer(minLength: 16)

                    focalStage(
                        palette: palette,
                        breathFrame: sample,
                        progressFraction: progressFraction,
                        countdownText: formatSanctuaryCountdown(totalSeconds: countdownSeconds),
                        statusWord: statusWord
                    )

                    Spacer(minLength: 16)

                    bottomControls(palette: palette)
                }
                .padding(.horizontal, 24)
                .padding(.vertical, 14)
            }
            .onChange(of: sample.phase.phaseKey) { _, nextKey in
                fireBreathHaptic(nextKey, animateBreath: animateBreath)
            }
        }
        .preferredColorScheme(.dark)
        .toolbar(.hidden, for: .navigationBar)
        .onChange(of: phase) { _, nextPhase in
            if nextPhase.isSanctuaryActive {
                breathStartDate = .now
                nowTickDate = .now
                lastBreathPhaseKey = ""
            }
        }
        .onChange(of: scenePhase) { _, nextScene in
            if nextScene == .active {
                let now = Date.now
                nowTickDate = now
                _ = store.advanceClock(nowMs: Int64(now.timeIntervalSince1970 * 1_000))
                if selectedSoundscape != .stillSilence {
                    ambientEngine.select(selectedSoundscape)
                }
            } else {
                ambientEngine.stop()
            }
        }
        .task(id: isRunning && scenePhase == .active) {
            guard isRunning && scenePhase == .active else { return }
            while !Task.isCancelled && isRunning && scenePhase == .active {
                let now = Date.now
                nowTickDate = now
                _ = store.advanceClock(nowMs: Int64(now.timeIntervalSince1970 * 1_000))
                if !isRunning { break }
                try? await Task.sleep(for: .seconds(1))
            }
        }
        .onDisappear {
            ambientEngine.stop()
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("alone-time-sanctuary")
    }

    private var minimalTopBar: some View {
        HStack {
            Text("Alone time")
                .font(.system(size: 18, weight: .regular, design: .serif))
                .foregroundStyle(twilightInk.opacity(0.80))

            Spacer()

            Button {
                VipiHaptics.selectionChanged()
                ambientEngine.stop()
                onBackToMe()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(twilightInk)
                    .frame(width: 44, height: 44)
                    .background(Color.white.opacity(0.12), in: Circle())
                    .overlay(Circle().stroke(Color.white.opacity(0.20), lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Back"))
            .accessibilityIdentifier("alone-time-close")
        }
    }

    private func focalStage(
        palette: SanctuaryAtmospherePalette,
        breathFrame: SanctuaryBreathFrame,
        progressFraction: Double,
        countdownText: String,
        statusWord: String
    ) -> some View {
        return VStack(spacing: 0) {
            SanctuaryFocalHalo(
                breathFrame: breathFrame,
                isActive: isRunning,
                progressFraction: progressFraction,
                accentColor: palette.haloAccent
            ) {
                if let restingCharacterView {
                    restingCharacterView
                } else {
                    Image(systemName: "moon.stars")
                        .font(.system(size: 46, weight: .ultraLight))
                        .foregroundStyle(palette.haloAccent.opacity(0.84))
                        .accessibilityLabel(Text("Quiet night sky"))
                }
            }

            Spacer().frame(height: 18)

            if !isReflecting {
                Text(verbatim: countdownText)
                    .font(.system(size: 46, weight: .light, design: .serif).monospacedDigit())
                    .foregroundStyle(twilightInk)
                    .accessibilityIdentifier("alone-time-countdown")
                Spacer().frame(height: 6)
            }

            Text(verbatim: statusWord)
                .font(.system(size: 15, weight: .regular))
                .foregroundStyle(twilightInk.opacity(0.84))

            Spacer().frame(height: 26)

            if isReflecting {
                reflectionBlock(accentColor: palette.haloAccent)
            } else {
                primaryToggleButton(accentColor: palette.haloAccent)
            }
        }
    }

    private func primaryToggleButton(accentColor: Color) -> some View {
        Button {
            if isRunning {
                VipiHaptics.selectionChanged()
                _ = store.earlyExitOneTap()
                ambientEngine.stop()
            } else {
                VipiHaptics.voiceLockSnap()
                let now = Date.now
                nowTickDate = now
                breathStartDate = now
                lastBreathPhaseKey = ""
                _ = store.startSession(
                    customDurationMs: selectedDuration.durationMs,
                    nowMs: Int64(now.timeIntervalSince1970 * 1_000)
                )
                if selectedSoundscape != .stillSilence {
                    ambientEngine.select(selectedSoundscape)
                }
            }
        } label: {
            Image(systemName: isRunning ? "stop.fill" : "play.fill")
                .font(.system(size: isRunning ? 22 : 24, weight: .semibold))
                .foregroundStyle(isRunning ? twilightInk : darkGlyphInk)
                .offset(x: isRunning ? 0 : 1.5)
                .frame(width: 68, height: 68)
                .background(
                    isRunning ? Color.white.opacity(0.16) : accentColor,
                    in: Circle()
                )
                .overlay(
                    Circle().stroke(
                        isRunning ? accentColor.opacity(0.45) : .clear,
                        lineWidth: 1
                    )
                )
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(Text(isRunning ? "End" : "Begin"))
        .accessibilityIdentifier("alone-time-primary-toggle")
    }

    private func reflectionBlock(accentColor: Color) -> some View {
        VStack(spacing: 18) {
            TextField(
                "",
                text: $unwindDraft,
                prompt: Text("A short note for later…")
                    .foregroundStyle(twilightInk.opacity(0.48))
            )
            .multilineTextAlignment(.center)
            .foregroundStyle(twilightInk)
            .tint(accentColor)
            .submitLabel(.done)
            .frame(maxWidth: 320)

            Rectangle()
                .fill(accentColor.opacity(0.34))
                .frame(maxWidth: 320)
                .frame(height: 0.5)

            Button {
                VipiHaptics.selectionChanged()
                store.completeReflectionAndSaveUnwindNote(
                    unwindDraft,
                    onForwardNoteToMe: onForwardUnwindNoteToMe
                )
                unwindDraft = ""
                ambientEngine.stop()
            } label: {
                Text("Done")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(darkGlyphInk)
                    .padding(.horizontal, 28)
                    .frame(minWidth: 124, minHeight: 48)
                    .background(accentColor, in: Capsule())
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("alone-time-reflection-done")
        }
    }

    private func bottomControls(palette: SanctuaryAtmospherePalette) -> some View {
        VStack(spacing: 10) {
            if !isActive {
                SanctuaryDurationPills(
                    selected: selectedDuration,
                    accentColor: palette.haloAccent
                ) { next in
                    selectedDuration = next
                }
                .transition(.opacity)
            }

            SanctuarySoundSelector(
                selected: selectedSoundscape,
                accentColor: palette.haloAccent
            ) { next in
                if selectedSoundscape == next {
                    selectedSoundscape = .stillSilence
                    ambientEngine.stop()
                } else {
                    selectedSoundscape = next
                    if next == .stillSilence {
                        ambientEngine.stop()
                    } else {
                        ambientEngine.select(next)
                    }
                }
            }
        }
        .animation(reduceMotion ? nil : .easeInOut(duration: 0.25), value: isActive)
    }

    private func resolveBreathFrame(at date: Date, animateBreath: Bool) -> SanctuaryBreathFrame {
        if animateBreath {
            let elapsed = max(0, date.timeIntervalSince(breathStartDate))
            return SanctuaryBreathPhase.evaluateFrame(elapsedSeconds: elapsed)
        }
        if isRunning {
            return SanctuaryBreathPhase.evaluateFrame(elapsedSeconds: 2.0)
        }
        return .calmRest
    }

    private func resolveStatusWord(frame: SanctuaryBreathFrame, animateBreath: Bool) -> String {
        if isReflecting {
            return String(localized: "Welcome back")
        }
        if isRunning && animateBreath {
            return frame.phase.shortLabel
        }
        return String(localized: "Quiet")
    }

    private func fireBreathHaptic(_ nextKey: String, animateBreath: Bool) {
        guard animateBreath, !nextKey.isEmpty, lastBreathPhaseKey != nextKey else { return }
        lastBreathPhaseKey = nextKey
        VipiHaptics.selectionChanged()
    }
}
