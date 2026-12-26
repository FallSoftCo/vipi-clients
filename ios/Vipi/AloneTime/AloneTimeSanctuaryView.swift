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

/// Floor `-1` trailing sanctuary room **Alone Time** (modeled on Waking Up, TIDE, and Forest):
/// - Full-bleed atmospheric twilight Horizon sky wash.
/// - Single floating translucent circular `←` top-left.
/// - Large centered interactive lunar ring dial (`256pt`) showing crisp light display numerals
///   (`45:00`) — tap or drag around the lunar ring to step across `25m / 45m / 90m / Until morning`.
/// - Single serene pill CTA (`Begin` / `Leave`) directly beneath the dial.
/// - Single quiet bottom bar (`Allow through · N` and `Quiet ideas`) opening clean modal sheets
///   only on demand.
struct AloneTimeSanctuaryView: View {
    let store: AloneTimeLocalStore
    var theme: MeSpaceAppTheme = .guavaCream
    var trustedContacts: [MeBotContact] = []
    var onBackToMe: @MainActor @Sendable () -> Void = {}
    var onForwardUnwindNoteToMe: @MainActor @Sendable (String) -> Void = { _ in }
    var onOpenShelfItem: @MainActor @Sendable (AloneTimeShelfItem) -> Void = { _ in }

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var unwindDraft = ""
    @State private var breathExpanded = false
    @State private var activeSheet: AloneTimeAuxSheet?

    private let twilightInk = Color(red: 1.0, green: 0.965, blue: 0.925)
    private let twilightSecondary = Color(red: 0.851, green: 0.796, blue: 0.847)
    private let lunarGold = Color(red: 0.961, green: 0.820, blue: 0.635)

    private var sheetColors: MeThemeResolvedColors {
        theme.resolveColors(sanctuaryDesaturated: true)
    }

    var body: some View {
        ZStack {
            twilightSkyBackground

            VStack {
                HStack {
                    Button {
                        VipiHaptics.selectionChanged()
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
                }

                Spacer()

                VStack(spacing: 24) {
                    interactiveLunarDial
                    primaryActionBlock
                }

                Spacer()

                quietBottomBar
            }
            .padding(.horizontal, 22)
            .padding(.vertical, 14)
        }
        .onAppear {
            if !reduceMotion {
                withAnimation(.easeInOut(duration: 4.8).repeatForever(autoreverses: true)) {
                    breathExpanded = true
                }
            }
        }
        .sheet(item: $activeSheet) { sheet in
            switch sheet {
            case .allowThrough:
                allowThroughSheet
                    .presentationDetents([.medium])
            case .quietIdeas:
                quietIdeasSheet
                    .presentationDetents([.medium])
            }
        }
    }

    private var twilightSkyBackground: some View {
        ZStack {
            LinearGradient(
                stops: [
                    .init(color: Color(red: 0.114, green: 0.094, blue: 0.173), location: 0.0),
                    .init(color: Color(red: 0.188, green: 0.149, blue: 0.275), location: 0.46),
                    .init(color: Color(red: 0.306, green: 0.216, blue: 0.333), location: 0.82),
                    .init(color: Color(red: 0.420, green: 0.282, blue: 0.365), location: 1.0)
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            Canvas { ctx, size in
                let stars: [(CGFloat, CGFloat)] = [
                    (0.18, 0.14), (0.76, 0.12), (0.84, 0.24),
                    (0.12, 0.32), (0.64, 0.20), (0.32, 0.22)
                ]
                for (fx, fy) in stars {
                    let rect = CGRect(x: size.width * fx, y: size.height * fy, width: 2.8, height: 2.8)
                    ctx.fill(Path(ellipseIn: rect), with: .color(lunarGold.opacity(0.32)))
                }
            }
            .ignoresSafeArea()
        }
    }

    private var interactiveLunarDial: some View {
        let isActive = store.sessionState.phase.isSanctuaryActive
        let preset = store.selectedPreset
        let sweepDeg = isActive ? 300.0 : AloneTimeDialGeometry.dialSweepDegrees(for: preset)
        let numeralText: String = {
            if isActive {
                let mins = max(1, store.remainingSessionMinutes())
                return String(format: "%02d:00", mins)
            }
            return AloneTimeDialGeometry.dialDisplayNumerals(for: preset)
        }()
        let dialA11y = String(
            format: String(localized: "Quiet timer, %1$@. Tap or drag to adjust"),
            preset.localizedLabel
        )

        return ZStack {
            Canvas { ctx, size in
                let center = CGPoint(x: size.width * 0.5, y: size.height * 0.5)
                let radius = min(size.width, size.height) * 0.43
                let glowAlpha = (isActive && !reduceMotion && breathExpanded) ? 0.44 : 0.24
                let glowR = radius * 1.18
                ctx.fill(
                    Path(
                        ellipseIn: CGRect(
                            x: center.x - glowR,
                            y: center.y - glowR,
                            width: glowR * 2,
                            height: glowR * 2
                        )
                    ),
                    with: .radialGradient(
                        Gradient(colors: [lunarGold.opacity(glowAlpha), .clear]),
                        center: center,
                        startRadius: 0,
                        endRadius: glowR
                    )
                )

                let trackRect = CGRect(
                    x: center.x - radius,
                    y: center.y - radius,
                    width: radius * 2,
                    height: radius * 2
                )
                ctx.stroke(
                    Path(ellipseIn: trackRect),
                    with: .color(Color.white.opacity(0.16)),
                    lineWidth: 2
                )

                var arc = Path()
                arc.addArc(
                    center: center,
                    radius: radius,
                    startAngle: .degrees(-90),
                    endAngle: .degrees(-90 + sweepDeg),
                    clockwise: false
                )
                ctx.stroke(
                    arc,
                    with: .color(lunarGold),
                    style: StrokeStyle(lineWidth: 3, lineCap: .round)
                )

                let rad = (sweepDeg - 90.0) * .pi / 180.0
                let knob = CGPoint(
                    x: center.x + CGFloat(cos(rad)) * radius,
                    y: center.y + CGFloat(sin(rad)) * radius
                )
                ctx.fill(
                    Path(ellipseIn: CGRect(x: knob.x - 13, y: knob.y - 13, width: 26, height: 26)),
                    with: .color(lunarGold.opacity(0.34))
                )
                ctx.fill(
                    Path(ellipseIn: CGRect(x: knob.x - 6.5, y: knob.y - 6.5, width: 13, height: 13)),
                    with: .color(twilightInk)
                )
            }

            VStack(spacing: 4) {
                Text(verbatim: numeralText)
                    .font(.system(size: 50, weight: .light).monospacedDigit())
                    .foregroundStyle(twilightInk)
                Text(
                    verbatim: isActive
                        ? String(localized: "Breathe in 4s · exhale gently 6s")
                        : preset.localizedLabel
                )
                .font(.footnote.weight(.medium))
                .foregroundStyle(twilightSecondary)
            }
        }
        .frame(width: 256, height: 256)
        .contentShape(Circle())
        .onTapGesture {
            guard !isActive else { return }
            store.selectPreset(AloneTimeDialGeometry.stepNextPreset(preset))
            VipiHaptics.selectionChanged()
        }
        .gesture(
            DragGesture(minimumDistance: 6)
                .onChanged { value in
                    guard !isActive else { return }
                    let dx = Double(value.location.x - 128.0)
                    let dy = Double(value.location.y - 128.0)
                    let deg = atan2(dx, -dy) * 180.0 / .pi
                    let next = AloneTimeDialGeometry.preset(forClockwiseDegrees: deg)
                    if store.selectedPreset != next {
                        store.selectPreset(next)
                        VipiHaptics.selectionChanged()
                    }
                }
        )
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: dialA11y))
        .accessibilityAddTraits(.isButton)
    }

    @ViewBuilder
    private var primaryActionBlock: some View {
        let phase = store.sessionState.phase
        VStack(spacing: 12) {
            if !phase.isSanctuaryActive {
                Button {
                    VipiHaptics.selectionChanged()
                    _ = store.startSession()
                } label: {
                    Text("Begin")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(Color(red: 0.133, green: 0.102, blue: 0.188))
                        .padding(.horizontal, 36)
                        .frame(minWidth: 156, minHeight: 50)
                        .background(lunarGold, in: Capsule())
                }
                .buttonStyle(VipiPressStyle())

                if phase == .cooldown {
                    Text(
                        String(
                            format: String(localized: "Gentle pause · auto-hold resumes in %1$lld min"),
                            Int64(store.remainingCooldownMinutes())
                        )
                    )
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
                    } label: {
                        Text("Leave")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(twilightInk)
                            .padding(.horizontal, 24)
                            .frame(minWidth: 128, minHeight: 48)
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
                Text(
                    String(
                        format: String(localized: "Allow through · %1$lld"),
                        Int64(store.vipPeerIds.count)
                    )
                )
                .font(.footnote.weight(.medium))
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
                Text("Quiet ideas")
                    .font(.footnote.weight(.medium))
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
            VStack(alignment: .leading, spacing: 6) {
                Text("Quiet ideas")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(colors.ink)
                    .padding(.bottom, 4)

                ForEach(Array(store.shelf.items.enumerated()), id: \.element.id) { idx, item in
                    Button {
                        VipiHaptics.selectionChanged()
                        store.recordShelfOffRampEnjoyed(item.kind)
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
                        .frame(minHeight: 48)
                    }
                    .buttonStyle(.plain)
                    if idx < store.shelf.items.count - 1 {
                        Divider().background(colors.separator.opacity(0.45))
                    }
                }

                Divider().background(colors.separator.opacity(0.55)).padding(.vertical, 6)

                Text(
                    verbatim:
                        "\(String(format: String(localized: "%1$lld quiet windows"), Int64(ledger.quietWindowsKept))) · "
                        + String(format: String(localized: "%1$lld off-ramps enjoyed"), Int64(totalOffRamps))
                )
                .font(.footnote)
                .foregroundStyle(colors.secondaryInk)
            }
            .padding(20)
        }
        .background(colors.surface.ignoresSafeArea())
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
