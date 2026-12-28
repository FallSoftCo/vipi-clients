import SwiftUI
import VipiCore

private enum AloneTimeAuxSheet: String, Identifiable {
    case allowThrough
    case quietIdeas

    var id: String { rawValue }
}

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
        let t = elapsedSeconds.truncatingRemainder(dividingBy: cycleSeconds)
        let norm = t < 0 ? t + cycleSeconds : t
        if norm < 4.0 {
            let p = norm / 4.0
            let eased = 0.5 - 0.5 * cos(p * .pi)
            return (.inhale(secondsRemaining: max(1, Int(ceil(4.0 - norm)))), eased)
        } else if norm < 8.0 {
            return (.hold(secondsRemaining: max(1, Int(ceil(8.0 - norm)))), 1.0)
        } else {
            let p = (norm - 8.0) / 6.0
            let eased = 0.5 + 0.5 * cos(p * .pi)
            return (.exhale(secondsRemaining: max(1, Int(ceil(14.0 - norm)))), eased)
        }
    }
}

/// Floor `-1` trailing sanctuary room **Alone Time** (Headspace / Calm / Opal-inspired):
/// - Full-bleed **Living Breathing Horizon Stage** pulsing in a real 4s Inhale / 4s Hold / 6s Exhale
///   cycle synced with gentle haptics (strictly respects Reduce Motion & `0.0%` idle CPU when paused).
/// - Real synthesized **Ambient Soundscapes** via `AVAudioEngine` + `AVAudioSourceNode` (`Rain`, `Hearth`,
///   `Breeze`, `Silence`) with zero bundled assets and clean teardown on dismiss.
/// - Tactile duration pills (`5m · 15m · 30m · 1h`) + Opal-style **Hold to Enter Sanctuary** orb
///   with animated progress ring & haptic commit.
/// - Real VIP Breakthrough gating persisted via `AloneTimeSanctuaryGate`.
struct AloneTimeSanctuaryView: View {
    let store: AloneTimeLocalStore
    var theme: MeSpaceAppTheme = .guavaCream
    var trustedContacts: [MeBotContact] = []
    var onBackToMe: @MainActor @Sendable () -> Void = {}
    var onForwardUnwindNoteToMe: @MainActor @Sendable (String) -> Void = { _ in }
    var onOpenShelfItem: @MainActor @Sendable (AloneTimeShelfItem) -> Void = { _ in }

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase
    @State private var unwindDraft = ""
    @State private var activeSheet: AloneTimeAuxSheet?
    @State private var selectedDuration: SanctuaryQuickDuration = .minutes30
    @State private var ambientEngine = SanctuaryAmbientAudioEngine()
    @State private var breathingGuideActive = false
    @State private var breathStartDate: Date = .now
    @State private var lastBreathPhaseKey = ""
    @State private var isHoldingOrb = false
    @State private var holdProgress: Double = 0
    @State private var holdTask: Task<Void, Never>?

    private let twilightInk = Color(red: 1.0, green: 0.965, blue: 0.925)
    private let twilightSecondary = Color(red: 0.859, green: 0.808, blue: 0.863)
    private let lunarGold = Color(red: 0.965, green: 0.824, blue: 0.624)
    private let amberHorizon = Color(red: 0.847, green: 0.569, blue: 0.435)
    private let holdDurationSeconds = 1.05

    private var sheetColors: MeThemeResolvedColors {
        theme.resolveColors(sanctuaryDesaturated: true)
    }

    private var shouldAnimateBreath: Bool {
        scenePhase == .active && (breathingGuideActive || store.sessionState.phase.isSanctuaryActive)
    }

    var body: some View {
        let animateBreath = shouldAnimateBreath && !reduceMotion
        GeometryReader { proxy in
            let topInset = proxy.safeAreaInsets.top
            TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !animateBreath)) { context in
                let elapsed = animateBreath ? max(0, context.date.timeIntervalSince(breathStartDate)) : 0
                let sample: (phase: SanctuaryBreathPhase?, expansion: Double) =
                    animateBreath
                    ? SanctuaryBreathPhase.evaluate(elapsedSeconds: elapsed)
                    : (
                        breathingGuideActive ? .inhale(secondsRemaining: 4) : nil,
                        store.sessionState.phase.isSanctuaryActive ? 0.55 : 0.25
                    )

                ZStack {
                    horizonCanvas(expansion: sample.expansion, topSafeAreaInset: topInset)
                        .ignoresSafeArea()

                    VStack(spacing: 16) {
                        topBar

                        Spacer(minLength: 4)

                        breathingOrbStage(
                            phase: sample.phase,
                            expansion: sample.expansion,
                            animateBreath: animateBreath,
                            nowDate: context.date
                        )

                        if !store.sessionState.phase.isSanctuaryActive {
                            durationPillStrip
                        }

                        soundscapeStrip

                        primaryActionBlock

                        Spacer(minLength: 4)

                        quietBottomBar
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 14)
                }
            }
        }
        .onChange(of: store.sessionState.phase) { _, phase in
            if phase.isSanctuaryActive {
                breathStartDate = .now
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                _ = store.advanceClock()
            } else {
                cancelHoldOrb()
                ambientEngine.stop()
            }
        }
        .task(
            id: (store.sessionState.phase == .active || store.sessionState.phase == .quickCheckPass)
                && scenePhase == .active
        ) {
            let needsTicker: () -> Bool = {
                (store.sessionState.phase == .active || store.sessionState.phase == .quickCheckPass)
                    && scenePhase == .active
            }
            guard needsTicker() else { return }
            while !Task.isCancelled && needsTicker() {
                _ = store.advanceClock()
                if !needsTicker() { break }
                try? await Task.sleep(for: .seconds(1))
            }
        }
        .onDisappear {
            cancelHoldOrb()
            breathingGuideActive = false
            ambientEngine.stop()
        }
        .sheet(item: $activeSheet) { sheet in
            switch sheet {
            case .allowThrough:
                allowThroughSheet.presentationDetents([.medium])
            case .quietIdeas:
                quietIdeasSheet.presentationDetents([.medium, .large])
            }
        }
    }

    private var topBar: some View {
        HStack {
            Button {
                VipiHaptics.selectionChanged()
                ambientEngine.stop()
                onBackToMe()
            } label: {
                Image(systemName: "arrow.backward")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(twilightInk)
                    .frame(width: 44, height: 44)
                    .background(Color.white.opacity(0.12), in: Circle())
                    .overlay(Circle().stroke(Color.white.opacity(0.22), lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Back to Me"))

            Spacer()

            Button {
                VipiHaptics.selectionChanged()
                breathingGuideActive.toggle()
                if breathingGuideActive {
                    breathStartDate = .now
                    lastBreathPhaseKey = ""
                }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: breathingGuideActive ? "pause.fill" : "wind")
                        .font(.caption.weight(.semibold))
                    Text(breathingGuideActive ? String(localized: "Pause breath") : String(localized: "4-4-6 Breath"))
                        .font(.caption.weight(.semibold))
                }
                .foregroundStyle(twilightInk)
                .padding(.horizontal, 14)
                .frame(minHeight: 38)
                .background(
                    breathingGuideActive ? lunarGold.opacity(0.28) : Color.white.opacity(0.12),
                    in: Capsule()
                )
                .overlay(
                    Capsule().stroke(
                        breathingGuideActive ? lunarGold.opacity(0.65) : Color.white.opacity(0.22),
                        lineWidth: 1
                    )
                )
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("alone-time-breath-toggle")
        }
    }

    private func horizonCanvas(expansion: Double, topSafeAreaInset: CGFloat) -> some View {
        let breath = CGFloat(expansion)
        return ZStack(alignment: .top) {
            Color(red: 0.086, green: 0.075, blue: 0.145)
            LinearGradient(
                stops: [
                    .init(color: Color(red: 0.086, green: 0.075, blue: 0.145), location: 0.0),
                    .init(color: Color(red: 0.173, green: 0.133, blue: 0.263), location: 0.42),
                    .init(color: Color(red: 0.345, green: 0.224, blue: 0.333), location: 0.72),
                    .init(
                        color: Color(
                            red: 0.44 + 0.12 * breath,
                            green: 0.27 + 0.08 * breath,
                            blue: 0.31 + 0.04 * breath
                        ),
                        location: 1.0
                    )
                ],
                startPoint: .top,
                endPoint: .bottom
            )

            Canvas { ctx, size in
                let stars: [(CGFloat, CGFloat, CGFloat)] = [
                    (0.16, 0.10, 2.5), (0.78, 0.09, 2.8), (0.86, 0.21, 2.0),
                    (0.10, 0.26, 2.2), (0.64, 0.17, 2.6), (0.31, 0.19, 1.9),
                    (0.49, 0.11, 2.1), (0.24, 0.33, 1.6), (0.72, 0.29, 1.8)
                ]
                for (fx, fy, r) in stars {
                    let pt = CGRect(x: size.width * fx, y: size.height * fy, width: r, height: r)
                    ctx.fill(Path(ellipseIn: pt), with: .color(lunarGold.opacity(0.28 + 0.24 * breath)))
                }

                // Rising sun / lunar glow synced with breath expansion.
                let sunY = size.height * (0.44 - 0.055 * breath)
                let sunR = min(size.width, size.height) * (0.28 + 0.10 * breath)
                let sunCenter = CGPoint(x: size.width * 0.5, y: sunY)
                ctx.fill(
                    Path(
                        ellipseIn: CGRect(
                            x: sunCenter.x - sunR, y: sunCenter.y - sunR,
                            width: sunR * 2, height: sunR * 2
                        )
                    ),
                    with: .radialGradient(
                        Gradient(colors: [
                            lunarGold.opacity(0.32 + 0.20 * breath),
                            amberHorizon.opacity(0.16 + 0.12 * breath),
                            .clear
                        ]),
                        center: sunCenter,
                        startRadius: 8,
                        endRadius: sunR
                    )
                )

                // Softly breathing distant ridge waves.
                func drawWave(baseY: CGFloat, amp: CGFloat, color: Color) {
                    var path = Path()
                    path.move(to: CGPoint(x: 0, y: size.height))
                    path.addLine(to: CGPoint(x: 0, y: baseY))
                    let steps = 4
                    for step in 1...steps {
                        let t = CGFloat(step) / CGFloat(steps)
                        let x = size.width * t
                        let cx = size.width * (t - 0.5 / CGFloat(steps))
                        let waveOffset = sin(t * .pi * 2.0 + breath * 1.4) * amp
                        path.addQuadCurve(
                            to: CGPoint(x: x, y: baseY + waveOffset * 0.4),
                            control: CGPoint(x: cx, y: baseY - amp + waveOffset)
                        )
                    }
                    path.addLine(to: CGPoint(x: size.width, y: size.height))
                    path.closeSubpath()
                    ctx.fill(path, with: .color(color))
                }
                drawWave(
                    baseY: size.height * 0.78 - 8 * breath,
                    amp: 18 + 6 * breath,
                    color: Color(red: 0.145, green: 0.110, blue: 0.212).opacity(0.62)
                )
                drawWave(
                    baseY: size.height * 0.85 - 5 * breath,
                    amp: 14 + 4 * breath,
                    color: Color(red: 0.098, green: 0.075, blue: 0.153).opacity(0.86)
                )
            }

            if colorScheme == .light && topSafeAreaInset > 0 {
                LinearGradient(
                    stops: [
                        .init(
                            color: Color(red: 0.945, green: 0.918, blue: 0.957).opacity(0.92),
                            location: 0.0
                        ),
                        .init(
                            color: Color(red: 0.945, green: 0.918, blue: 0.957).opacity(0.76),
                            location: 0.68
                        ),
                        .init(color: .clear, location: 1.0)
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .frame(height: topSafeAreaInset + 6)
                .allowsHitTesting(false)
            }
        }
    }

    @ViewBuilder
    private func breathingOrbStage(
        phase: SanctuaryBreathPhase?,
        expansion: Double,
        animateBreath: Bool,
        nowDate: Date
    ) -> some View {
        if animateBreath, let phase {
            orbContent(phase: phase, expansion: expansion, nowDate: nowDate)
                .onChange(of: phase.phaseKey) { _, nextKey in
                    fireBreathHaptic(nextKey)
                }
        } else if store.sessionState.phase.isSanctuaryActive {
            TimelineView(.periodic(from: .now, by: 1.0)) { context in
                orbContent(
                    phase: breathingGuideActive ? .inhale(secondsRemaining: 4) : nil,
                    expansion: expansion,
                    nowDate: context.date
                )
            }
        } else {
            orbContent(
                phase: phase,
                expansion: expansion,
                nowDate: nowDate
            )
        }
    }

    private func orbContent(phase: SanctuaryBreathPhase?, expansion: Double, nowDate: Date) -> some View {
        let isActive = store.sessionState.phase.isSanctuaryActive
        let scale = reduceMotion ? 1.0 : (0.86 + 0.24 * expansion)
        return ZStack {
            Circle()
                .fill(
                    RadialGradient(
                        colors: [
                            lunarGold.opacity(0.42 + 0.22 * expansion),
                            amberHorizon.opacity(0.16),
                            .clear
                        ],
                        center: .center,
                        startRadius: 12,
                        endRadius: 132
                    )
                )
                .frame(width: 248, height: 248)
                .scaleEffect(scale)

            Circle()
                .stroke(Color.white.opacity(0.16), lineWidth: 2)
                .frame(width: 214, height: 214)

            if isHoldingOrb && !isActive {
                Circle()
                    .trim(from: 0, to: holdProgress)
                    .stroke(
                        lunarGold,
                        style: StrokeStyle(lineWidth: 5, lineCap: .round)
                    )
                    .rotationEffect(.degrees(-90))
                    .frame(width: 214, height: 214)
            } else if isActive {
                Circle()
                    .trim(from: 0, to: remainingProgressFraction(now: nowDate))
                    .stroke(
                        lunarGold.opacity(0.85),
                        style: StrokeStyle(lineWidth: 3.5, lineCap: .round)
                    )
                    .rotationEffect(.degrees(-90))
                    .frame(width: 214, height: 214)
            }

            VStack(spacing: 6) {
                if isActive {
                    Text(verbatim: remainingCountdownText(now: nowDate))
                        .font(.system(size: 46, weight: .light).monospacedDigit())
                        .foregroundStyle(twilightInk)
                    Text(verbatim: phase?.label ?? String(localized: "Sanctuary active"))
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(lunarGold)
                } else if let phase, breathingGuideActive {
                    Text(verbatim: phase.countdownText)
                        .font(.system(size: 48, weight: .light).monospacedDigit())
                        .foregroundStyle(twilightInk)
                    Text(verbatim: phase.label)
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(lunarGold)
                } else {
                    Text(verbatim: "\(selectedDuration.label)")
                        .font(.system(size: 48, weight: .light).monospacedDigit())
                        .foregroundStyle(twilightInk)
                    Text(
                        verbatim: isHoldingOrb
                            ? String(localized: "Keep holding…")
                            : String(localized: "Hold orb to enter Sanctuary")
                    )
                    .font(.caption.weight(.medium))
                    .foregroundStyle(twilightSecondary)
                }
            }
        }
        .frame(width: 256, height: 256)
        .contentShape(Circle())
        .gesture(
            DragGesture(minimumDistance: 0)
                .onChanged { _ in
                    guard !isActive, !isHoldingOrb else { return }
                    beginHoldToEnter()
                }
                .onEnded { _ in
                    guard isHoldingOrb else { return }
                    cancelHoldOrb()
                }
        )
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(
            Text(
                isActive
                    ? String(localized: "Alone Time active")
                    : String(format: String(localized: "Hold to enter Sanctuary for %1$@"), selectedDuration.label)
            )
        )
        .accessibilityAction {
            if !isActive {
                commitEnterSanctuary()
            }
        }
    }

    private var durationPillStrip: some View {
        HStack(spacing: 10) {
            ForEach(SanctuaryQuickDuration.allCases) { pill in
                let active = selectedDuration == pill
                Button {
                    VipiHaptics.selectionChanged()
                    selectedDuration = pill
                } label: {
                    Text(verbatim: pill.label)
                        .font(.subheadline.weight(active ? .bold : .medium).monospacedDigit())
                        .foregroundStyle(
                            active ? Color(red: 0.133, green: 0.102, blue: 0.188) : twilightInk
                        )
                        .padding(.horizontal, 16)
                        .frame(minWidth: 56, minHeight: 44)
                        .background(
                            active ? lunarGold : Color.white.opacity(0.12),
                            in: Capsule()
                        )
                        .overlay(
                            Capsule().stroke(
                                active ? lunarGold : Color.white.opacity(0.20),
                                lineWidth: 1
                            )
                        )
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("alone-time-duration-\(pill.rawValue)")
            }
        }
    }

    private var soundscapeStrip: some View {
        HStack(spacing: 6) {
            ForEach(SanctuarySoundscape.allCases) { scape in
                let active =
                    (scape == .stillSilence && !ambientEngine.isPlaying)
                    || (ambientEngine.isPlaying && ambientEngine.activeSoundscape == scape)
                Button {
                    VipiHaptics.selectionChanged()
                    ambientEngine.select(scape)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: scape.systemImage)
                            .font(.caption2.weight(.semibold))
                        Text(verbatim: scape.shortLabel)
                            .font(.caption.weight(.semibold))
                            .lineLimit(1)
                            .minimumScaleFactor(0.82)
                    }
                    .foregroundStyle(active ? lunarGold : twilightSecondary)
                    .padding(.horizontal, 6)
                    .frame(maxWidth: .infinity, minHeight: 40)
                    .background(
                        active ? lunarGold.opacity(0.20) : Color.white.opacity(0.08),
                        in: Capsule()
                    )
                    .overlay(
                        Capsule().stroke(
                            active ? lunarGold.opacity(0.65) : Color.white.opacity(0.14),
                            lineWidth: 1
                        )
                    )
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("alone-time-sound-\(scape.rawValue)")
            }
        }
    }

    @ViewBuilder
    private var primaryActionBlock: some View {
        let phase = store.sessionState.phase
        VStack(spacing: 10) {
            if !phase.isSanctuaryActive {
                if phase == .cooldown {
                    Text(
                        String(
                            format: String(localized: "Gentle pause · auto-hold resumes in %1$lld min"),
                            Int64(store.remainingCooldownMinutes())
                        )
                    )
                    .font(.caption)
                    .foregroundStyle(twilightSecondary.opacity(0.88))
                } else {
                    Text(String(localized: "Only VIP friends break through while quiet"))
                        .font(.caption)
                        .foregroundStyle(twilightSecondary.opacity(0.85))
                }
            } else if phase == .reEntryReflection {
                TextField("Optional 10-second unwind note for Me…", text: $unwindDraft)
                    .foregroundStyle(twilightInk)
                    .padding(12)
                    .background(Color.white.opacity(0.12), in: RoundedRectangle(cornerRadius: 16))

                Button {
                    VipiHaptics.selectionChanged()
                    store.completeReflectionAndSaveUnwindNote(
                        unwindDraft,
                        onForwardNoteToMe: onForwardUnwindNoteToMe
                    )
                    unwindDraft = ""
                    ambientEngine.stop()
                } label: {
                    Text("Save & finish window")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(Color(red: 0.133, green: 0.102, blue: 0.188))
                        .padding(.horizontal, 24)
                        .frame(minWidth: 156, minHeight: 48)
                        .background(lunarGold, in: Capsule())
                }
                .buttonStyle(.plain)
            } else {
                HStack(spacing: 12) {
                    Button {
                        VipiHaptics.selectionChanged()
                        _ = store.earlyExitOneTap()
                        ambientEngine.stop()
                    } label: {
                        Text("Leave Sanctuary")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(twilightInk)
                            .padding(.horizontal, 22)
                            .frame(minWidth: 136, minHeight: 48)
                            .background(Color.white.opacity(0.14), in: Capsule())
                            .overlay(Capsule().stroke(Color.white.opacity(0.28), lineWidth: 1))
                    }
                    .buttonStyle(.plain)

                    Button {
                        VipiHaptics.selectionChanged()
                        _ = store.requestQuickCheckPass()
                    } label: {
                        Text("Quick check (5 min)")
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(twilightSecondary)
                            .padding(.horizontal, 12)
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private var quietBottomBar: some View {
        HStack {
            Button {
                VipiHaptics.selectionChanged()
                activeSheet = .allowThrough
            } label: {
                HStack(spacing: 5) {
                    Image(systemName: "bell.badge")
                        .font(.caption)
                    Text(
                        String(
                            format: String(localized: "Allow through · %1$lld"),
                            Int64(store.vipPeerIds.count)
                        )
                    )
                    .font(.footnote.weight(.medium))
                }
                .foregroundStyle(twilightSecondary)
                .padding(.horizontal, 12)
                .frame(minWidth: 48, minHeight: 44)
            }
            .buttonStyle(.plain)

            Spacer()

            Button {
                VipiHaptics.selectionChanged()
                activeSheet = .quietIdeas
            } label: {
                HStack(spacing: 5) {
                    Image(systemName: "sparkles")
                        .font(.caption)
                    Text("Quiet ideas")
                        .font(.footnote.weight(.medium))
                }
                .foregroundStyle(twilightSecondary)
                .padding(.horizontal, 12)
                .frame(minWidth: 48, minHeight: 44)
            }
            .buttonStyle(.plain)
        }
    }

    private var allowThroughSheet: some View {
        let eligiblePeers = trustedContacts.filter(\.trusted)
        let colors = sheetColors
        return ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                Text("VIP Breakthrough (up to 2)")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(colors.ink)
                Text("Trusted friends selected here still ring right through during Alone Time.")
                    .font(.subheadline)
                    .foregroundStyle(colors.secondaryInk)

                ForEach(eligiblePeers, id: \.id) { contact in
                    let selected = store.vipPeerIds.contains(contact.id)
                    Button {
                        var desired = store.vipPeerIds
                        if selected {
                            desired.removeAll { $0 == contact.id }
                        } else {
                            desired.append(contact.id)
                        }
                        let candidates = desired.map { id in
                            AloneTimeVipCandidate(
                                peerId: id,
                                trust: EtiquetteTrustContext(isTrusted: true)
                            )
                        }
                        let result = store.configureVipPeers(candidates)
                        if result.rejected.isEmpty {
                            VipiHaptics.selectionChanged()
                        } else {
                            VipiHaptics.validationFailed()
                        }
                    } label: {
                        HStack {
                            Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                .foregroundStyle(selected ? colors.accentSwatch : colors.secondaryInk)
                            Text(verbatim: contact.displayName)
                                .font(.body.weight(.medium))
                                .foregroundStyle(colors.ink)
                            Spacer()
                        }
                        .padding(.horizontal, 14)
                        .frame(minHeight: 48)
                        .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 14))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(20)
        }
        .background(colors.surface.ignoresSafeArea())
    }

    private var quietIdeasSheet: some View {
        let colors = sheetColors
        let ledger = store.momentsLedger
        let totalOffRamps =
            ledger.mediaOffRampsEnjoyed + ledger.offlineHobbiesEnjoyed + ledger.immersionBitesEnjoyed
        return ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("Quiet ideas")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(colors.ink)

                quietIdeaCard(
                    icon: "wind",
                    title: breathingGuideActive
                        ? String(localized: "Pause 4-4-6 breathing guide")
                        : String(localized: "Start 4-4-6 breathing guide"),
                    subtitle: String(localized: "Inhale 4s · Hold 4s · Exhale 6s with gentle haptics"),
                    colors: colors
                ) {
                    breathingGuideActive.toggle()
                    breathStartDate = .now
                    lastBreathPhaseKey = ""
                    activeSheet = nil
                }

                quietIdeaCard(
                    icon: ambientEngine.isPlaying ? "speaker.slash.fill" : "cloud.rain.fill",
                    title: ambientEngine.isPlaying
                        ? String(localized: "Mute ambient soundscape")
                        : String(localized: "Play Rain on Paper Roof"),
                    subtitle: String(localized: "Synthesized locally with zero downloads"),
                    colors: colors
                ) {
                    ambientEngine.toggle(preferred: .rainOnRoof)
                    activeSheet = nil
                }

                quietIdeaCard(
                    icon: "book.pages.fill",
                    title: String(localized: "Write a quiet note in Me"),
                    subtitle: String(localized: "Return to your private journal room"),
                    colors: colors
                ) {
                    activeSheet = nil
                    ambientEngine.stop()
                    onBackToMe()
                }

                Divider().background(colors.separator.opacity(0.45)).padding(.vertical, 4)

                ForEach(Array(store.shelf.items.enumerated()), id: \.element.id) { idx, item in
                    Button {
                        VipiHaptics.selectionChanged()
                        store.recordShelfOffRampEnjoyed(item.kind)
                        if item.kind == .mediaQueue {
                            ambientEngine.select(.rainOnRoof)
                        }
                        activeSheet = nil
                        onOpenShelfItem(item)
                    } label: {
                        HStack {
                            Text(verbatim: shelfItemTitle(item.kind))
                                .font(.body.weight(.medium))
                                .foregroundStyle(colors.ink)
                            Spacer()
                            Text(verbatim: "\(item.durationMinutes)m")
                                .font(.footnote)
                                .foregroundStyle(colors.secondaryInk)
                        }
                        .frame(minHeight: 44)
                    }
                    .buttonStyle(.plain)
                    if idx < store.shelf.items.count - 1 {
                        Divider().background(colors.separator.opacity(0.35))
                    }
                }

                Divider().background(colors.separator.opacity(0.55)).padding(.vertical, 4)

                let windowsLabel = String(
                    format: String(localized: "%1$lld quiet windows"),
                    Int64(ledger.quietWindowsKept)
                )
                let offRampsLabel = String(
                    format: String(localized: "%1$lld off-ramps enjoyed"),
                    Int64(totalOffRamps)
                )
                Text(verbatim: "\(windowsLabel) · \(offRampsLabel)")
                    .font(.footnote)
                    .foregroundStyle(colors.secondaryInk)
            }
            .padding(20)
        }
        .background(colors.surface.ignoresSafeArea())
    }

    private func quietIdeaCard(
        icon: String,
        title: String,
        subtitle: String,
        colors: MeThemeResolvedColors,
        action: @escaping () -> Void
    ) -> some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .font(.body.weight(.semibold))
                    .foregroundStyle(colors.accentSwatch)
                    .frame(width: 40, height: 40)
                    .background(colors.accentSwatch.opacity(0.14), in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(colors.ink)
                    Text(verbatim: subtitle)
                        .font(.caption)
                        .foregroundStyle(colors.secondaryInk)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(colors.secondaryInk)
            }
            .padding(12)
            .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(VipiPressStyle())
    }

    private func beginHoldToEnter() {
        cancelHoldOrb()
        isHoldingOrb = true
        holdProgress = 0
        VipiHaptics.prepareVoiceRecordStart()
        let startedAt = Date.now
        holdTask = Task { @MainActor in
            while !Task.isCancelled {
                let elapsed = Date.now.timeIntervalSince(startedAt)
                let progress = min(1.0, elapsed / holdDurationSeconds)
                holdProgress = progress
                if progress >= 1.0 {
                    commitEnterSanctuary()
                    return
                }
                try? await Task.sleep(for: .milliseconds(25))
            }
        }
    }

    private func cancelHoldOrb() {
        holdTask?.cancel()
        holdTask = nil
        isHoldingOrb = false
        holdProgress = 0
    }

    private func commitEnterSanctuary() {
        cancelHoldOrb()
        VipiHaptics.voiceLockSnap()
        breathStartDate = .now
        breathingGuideActive = true
        _ = store.startSession(customDurationMs: selectedDuration.durationMs)
    }

    private func fireBreathHaptic(_ phaseKey: String) {
        guard breathingGuideActive, !reduceMotion, lastBreathPhaseKey != phaseKey else { return }
        lastBreathPhaseKey = phaseKey
        switch phaseKey {
        case "inhale":
            VipiHaptics.immersionRevealHold()
        case "exhale":
            VipiHaptics.scriptSwitchDoubleTap()
        default:
            break
        }
    }

    private func remainingProgressFraction(now: Date) -> CGFloat {
        guard let endMs = store.effectiveSessionEndsAtMs,
            let startMs = store.sessionState.sessionStartedAtMs,
            endMs > startMs
        else { return 0 }
        let nowMs = Int64(now.timeIntervalSince1970 * 1_000)
        let total = Double(endMs - startMs)
        let remaining = Double(max(0, endMs - nowMs))
        return CGFloat(min(1.0, max(0.0, remaining / total)))
    }

    private func remainingCountdownText(now: Date) -> String {
        guard let endMs = store.effectiveSessionEndsAtMs else {
            return String(format: "%02d:00", max(1, store.remainingSessionMinutes()))
        }
        let nowMs = Int64(now.timeIntervalSince1970 * 1_000)
        let remSec = max(0, Int((endMs - nowMs + 999) / 1_000))
        let hours = remSec / 3_600
        let mins = (remSec % 3_600) / 60
        let secs = remSec % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, mins, secs)
        }
        return String(format: "%02d:%02d", mins, secs)
    }

    private func shelfItemTitle(_ kind: AloneTimeShelfKind) -> String {
        switch kind {
        case .mediaQueue:
            return String(localized: "Queued music & audio")
        case .offlineHobby:
            return String(localized: "Offline book, tea, or walk")
        case .immersionBite:
            return String(localized: "3-min calm language bite")
        }
    }
}
