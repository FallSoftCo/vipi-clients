import SwiftUI
import VipiCore

/// Visual Place / Vibe presets shown on the Home top-left Place Pill and Place & Rituals Studio Sheet.
enum StudioPlaceVibe: String, CaseIterable, Identifiable, Sendable {
    case home
    case cafe
    case walking
    case studio
    case traveling

    var id: String { rawValue }

    var label: String {
        switch self {
        case .home: return String(localized: "Home")
        case .cafe: return String(localized: "Cafe")
        case .walking: return String(localized: "Walking")
        case .studio: return String(localized: "Studio")
        case .traveling: return String(localized: "Traveling")
        }
    }

    var systemImage: String {
        switch self {
        case .home: return "house.fill"
        case .cafe: return "cup.and.saucer.fill"
        case .walking: return "figure.walk"
        case .studio: return "paintpalette.fill"
        case .traveling: return "airplane"
        }
    }

    func apply(to config: inout MeHorizonRhythmConfig) {
        switch self {
        case .home:
            config.morningVibe = .home
            config.daytimeAnchor = .workFromHome
        case .cafe:
            config.morningVibe = .coffeeRun
            config.daytimeAnchor = .cafe
        case .walking:
            config.morningVibe = .morningWalk
            config.daytimeAnchor = .outdoors
        case .studio:
            config.morningVibe = .home
            config.daytimeAnchor = .studioWorkshop
        case .traveling:
            config.morningVibe = .coffeeRun
            config.daytimeAnchor = .outdoors
            config.commuteMode = .trainSubway
        }
    }
}

/// Deterministic helpers keeping the Home top-left Place/Sky pill and Studio Sheet in sync.
enum PlaceAndRitualsPolicy {
    static func activeVibe(for config: MeHorizonRhythmConfig) -> StudioPlaceVibe {
        if config.daytimeAnchor == .cafe { return .cafe }
        if config.daytimeAnchor == .studioWorkshop { return .studio }
        if config.daytimeAnchor == .outdoors {
            return config.morningVibe == .coffeeRun ? .traveling : .walking
        }
        return .home
    }

    static func shortBuildingName(for config: MeHorizonRhythmConfig) -> String {
        let resolved = MeRoutinePlacementResolver.effectiveHomeBuilding(config: config)
        let full = (HorizonBuildingPackCodec.buildingsPackV1.byId(resolved.id)?.name ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !full.isEmpty else { return "" }
        let words = full.split(separator: " ").map(String.init)
        if words.count <= 2, full.count <= 14 { return full }
        return words.first(where: { $0.count >= 5 }) ?? words.last ?? full
    }

    static func pillLabel(for config: MeHorizonRhythmConfig) -> String {
        let vibe = activeVibe(for: config)
        if vibe == .home {
            let shortName = shortBuildingName(for: config)
            return shortName.isEmpty ? vibe.label : "\(vibe.label) · \(shortName)"
        }
        return vibe.label
    }

    static func formatMinute(_ minute: Int) -> String {
        let norm = ((minute % 1_440) + 1_440) % 1_440
        return String(format: "%02d:%02d", norm / 60, norm % 60)
    }

    /// Updates or appends the `.downtime` quiet window block inside `LocalRoutineSchedule` while
    /// preserving every other routine block untouched.
    static func updatingSleepWindow(
        in schedule: LocalRoutineSchedule,
        wakeMinuteOfDay: Int,
        sleepStartMinute: Int
    ) -> LocalRoutineSchedule {
        let clampedWake = ((wakeMinuteOfDay % 1_440) + 1_440) % 1_440
        let clampedSleep = ((sleepStartMinute % 1_440) + 1_440) % 1_440
        let sleepBlock = LocalRoutineBlock(
            id: "studio_sleep_window",
            kind: .downtime,
            zone: .sleeping,
            vibe: .quiet,
            days: WeekdayMask.allDays,
            startMin: clampedSleep,
            endMin: clampedWake == clampedSleep ? (clampedWake + 60) % 1_440 : clampedWake
        )
        var blocks = schedule.blocks.filter { $0.kind != .downtime }
        blocks.append(sleepBlock)
        return LocalRoutineSchedule(
            tz: schedule.tz,
            blocks: blocks,
            shareRoutineHint: schedule.shareRoutineHint,
            serverQuietWindowEnabled: schedule.serverQuietWindowEnabled,
            exception: schedule.exception
        )
    }
}

/// Tactile visual Studio Sheet opened by tapping the live Place/Sky pill on Floor `0` Home.
/// Zero `Form`/`List` rows — live mini-Horizon preview, illustrated building carousel,
/// Place/Vibe tiles, and an interactive Sun & Moon ritual arc.
struct PlaceAndRitualsStudioSheet: View {
    let meStore: MeSpaceStore
    let mirrorVault: MirrorLocalVault
    let chat: ChatSession?
    let broadcastsStore: BroadcastsLocalStore?

    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme
    @State private var previewMinute: Int
    @State private var activeRitualSheet: DailyRitualSheetPresentation?

    init(
        meStore: MeSpaceStore,
        mirrorVault: MirrorLocalVault,
        chat: ChatSession? = nil,
        broadcastsStore: BroadcastsLocalStore? = BroadcastsLocalStore.activeInstanceOrNull()
    ) {
        self.meStore = meStore
        self.mirrorVault = mirrorVault
        self.chat = chat
        self.broadcastsStore = broadcastsStore
        let comps = Calendar.current.dateComponents([.hour, .minute], from: Date())
        _previewMinute = State(initialValue: (comps.hour ?? 9) * 60 + (comps.minute ?? 0))
    }

    private var colors: MeThemeResolvedColors {
        meStore.activeTheme.resolvedForAppearance(darkMode: colorScheme == .dark, sanctuaryDesaturated: false)
    }

    var body: some View {
        let cfg = meStore.horizonRhythm
        let vibe = PlaceAndRitualsPolicy.activeVibe(for: cfg)
        let selectedHomeId = MeRoutinePlacementResolver.effectiveHomeBuilding(config: cfg).id
        let previewIdentity = mirrorVault.state.activeIdentity ?? mirrorVault.loadOrDefaultIdentity()
        let ritualWindow = BroadcastsDeckEngine.activeRitualWindowForMinuteOfDay(previewMinute)

        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    // 1. Live Mini-Horizon Preview
                    ZStack(alignment: .bottomLeading) {
                        LivingHorizonCanvas(
                            state: LivingHorizonUiState(
                                expandFraction: 0.72,
                                fullFillHeightPt: 176,
                                localMinuteOfDay: previewMinute,
                                activeRitualWindow: ritualWindow.isActive,
                                placeId: meStore.effectiveHorizonPlaceId(),
                                selfActiveBuildingId: selectedHomeId,
                                selfMirrorIdentity: previewIdentity,
                                forceStudioPlaceScene: true,
                                fixedHeightPt: 176,
                                enableWrapAroundPan: false
                            ),
                            actions: LivingHorizonActions(
                                onLampTapped: {
                                    activeRitualSheet = .current(for: previewMinute)
                                }
                            )
                        )
                        .frame(height: 176)
                        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 22, style: .continuous)
                                .strokeBorder(colors.separator.opacity(0.65), lineWidth: 1)
                        )

                        HStack(spacing: 6) {
                            Image(systemName: vibe.systemImage)
                                .font(.caption.weight(.bold))
                            Text(verbatim: PlaceAndRitualsPolicy.pillLabel(for: cfg))
                                .font(.caption.weight(.semibold))
                            Text(verbatim: "· \(PlaceAndRitualsPolicy.formatMinute(previewMinute))")
                                .font(.caption.monospacedDigit())
                                .opacity(0.8)
                        }
                        .foregroundStyle(colors.ink)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(colors.surface.opacity(0.90), in: Capsule())
                        .padding(12)
                    }
                    .accessibilityIdentifier("place-studio-preview")

                    // 2. Illustrated Building / Home Style Carousel
                    MeRhythmHomeStylePickerView(
                        cfg: cfg,
                        colors: colors,
                        onSelectHomeBuilding: { chosenId in
                            var next = meStore.horizonRhythm
                            next.homeBuildingId = chosenId
                            meStore.updateHorizonRhythm(next)
                        }
                    )

                    // 3. Current Place / Vibe Tiles
                    VStack(alignment: .leading, spacing: 10) {
                        Text("Current place & vibe")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(colors.ink)

                        LazyVGrid(
                            columns: [GridItem(.adaptive(minimum: 98), spacing: 10)],
                            spacing: 10
                        ) {
                            ForEach(StudioPlaceVibe.allCases) { option in
                                let selected = option == vibe
                                Button {
                                    VipiHaptics.selectionChanged()
                                    var next = meStore.horizonRhythm
                                    option.apply(to: &next)
                                    meStore.updateHorizonRhythm(next)
                                } label: {
                                    VStack(spacing: 6) {
                                        Image(systemName: option.systemImage)
                                            .font(.system(size: 18, weight: .semibold))
                                            .foregroundStyle(selected ? colors.accentSwatch : colors.secondaryInk)
                                        Text(verbatim: option.label)
                                            .font(.caption.weight(selected ? .semibold : .medium))
                                            .foregroundStyle(selected ? colors.ink : colors.secondaryInk)
                                    }
                                    .frame(maxWidth: .infinity, minHeight: 68)
                                    .background(
                                        selected ? colors.accentSwatch.opacity(0.14) : colors.surface,
                                        in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    )
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                                            .strokeBorder(
                                                selected ? colors.accentSwatch : colors.separator,
                                                lineWidth: selected ? 2 : 1
                                            )
                                    )
                                }
                                .buttonStyle(VipiPressStyle())
                                .accessibilityIdentifier("place-studio-vibe-\(option.rawValue)")
                            }
                        }
                    }

                    // 4. Interactive Sun & Moon Ritual Arc
                    StudioSunMoonRitualArcCard(
                        wakeMinute: cfg.wakeMinuteOfDay,
                        sleepMinute: cfg.sleepStartMinute,
                        colors: colors,
                        onWakeChanged: { wake in
                            saveRitualSchedule(wakeMinute: wake, sleepMinute: cfg.sleepStartMinute)
                            previewMinute = wake
                        },
                        onSleepChanged: { sleep in
                            saveRitualSchedule(wakeMinute: cfg.wakeMinuteOfDay, sleepMinute: sleep)
                            previewMinute = sleep
                        },
                        onOpenMorningRitual: {
                            activeRitualSheet = DailyRitualSheetPresentation(
                                kind: .morning, sceneId: GreetingRitualKind.morning.defaultSceneId)
                        },
                        onOpenEveningRitual: {
                            activeRitualSheet = DailyRitualSheetPresentation(
                                kind: .goodnight, sceneId: GreetingRitualKind.goodnight.defaultSceneId)
                        }
                    )
                }
                .padding(18)
            }
            .background(colors.canvas.ignoresSafeArea())
            .navigationTitle("Place & Rituals")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .sheet(item: $activeRitualSheet) { presentation in
            DailyRitualMomentSheet(
                initialKind: presentation.kind,
                initialSceneId: presentation.sceneId,
                broadcastsStore: broadcastsStore,
                onPublishRitual: { content, store in
                    let selfId = chat?.profile?.id.uuidString.lowercased() ?? store.selfUserId
                    let selfName = chat?.profile?.display_name ?? store.selfDisplayName
                    return await CircleBroadcastPublisher.publish(
                        content: content, chat: chat, store: store, selfId: selfId, selfName: selfName
                    )
                }
            )
        }
        .presentationDetents([.large])
        .accessibilityIdentifier("place-and-rituals-studio-sheet")
    }

    private func saveRitualSchedule(wakeMinute: Int, sleepMinute: Int) {
        var next = meStore.horizonRhythm
        next.wakeMinuteOfDay = wakeMinute
        next.sleepStartMinute = sleepMinute
        meStore.updateHorizonRhythm(next)
        if let chat {
            let current = chat.localRoutineSchedule()
            let updated = PlaceAndRitualsPolicy.updatingSleepWindow(
                in: current, wakeMinuteOfDay: wakeMinute, sleepStartMinute: sleepMinute
            )
            try? chat.saveLocalRoutineSchedule(updated, syncServer: updated.serverQuietWindowEnabled)
        }
    }
}

private struct StudioSunMoonRitualArcCard: View {
    let wakeMinute: Int
    let sleepMinute: Int
    let colors: MeThemeResolvedColors
    let onWakeChanged: (Int) -> Void
    let onSleepChanged: (Int) -> Void
    let onOpenMorningRitual: () -> Void
    let onOpenEveningRitual: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("Sun & Moon Rituals")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(colors.ink)
                Spacer()
                Text(
                    verbatim:
                        "\(PlaceAndRitualsPolicy.formatMinute(wakeMinute)) – \(PlaceAndRitualsPolicy.formatMinute(sleepMinute))"
                )
                .font(.caption.monospacedDigit().weight(.medium))
                .foregroundStyle(colors.secondaryInk)
            }

            // Visual 24-hour celestial arc showing Dawn Sun & Evening Moon positions
            Canvas { context, size in
                let pad: CGFloat = 20
                let w = max(1, size.width - pad * 2)
                let baseY = size.height - 14
                let apexY: CGFloat = 14
                var arc = Path()
                arc.move(to: CGPoint(x: pad, y: baseY))
                arc.addQuadCurve(
                    to: CGPoint(x: pad + w, y: baseY),
                    control: CGPoint(x: pad + w * 0.5, y: apexY - 8)
                )
                context.stroke(
                    arc,
                    with: .color(colors.separator),
                    style: StrokeStyle(lineWidth: 2.5, lineCap: .round, dash: [5, 5])
                )

                func arcPoint(minute: Int) -> CGPoint {
                    let t = min(max(Double(((minute % 1_440) + 1_440) % 1_440) / 1_440.0, 0), 1)
                    let oneMinus = 1 - t
                    let x = oneMinus * oneMinus * pad + 2 * oneMinus * t * (pad + w * 0.5) + t * t * (pad + w)
                    let y = oneMinus * oneMinus * baseY + 2 * oneMinus * t * (apexY - 8) + t * t * baseY
                    return CGPoint(x: x, y: y)
                }

                let sunPt = arcPoint(minute: wakeMinute)
                context.fill(
                    Path(ellipseIn: CGRect(x: sunPt.x - 13, y: sunPt.y - 13, width: 26, height: 26)),
                    with: .color(Color.orange.opacity(0.24))
                )
                context.fill(
                    Path(ellipseIn: CGRect(x: sunPt.x - 8, y: sunPt.y - 8, width: 16, height: 16)),
                    with: .color(Color.orange)
                )

                let moonPt = arcPoint(minute: sleepMinute)
                context.fill(
                    Path(ellipseIn: CGRect(x: moonPt.x - 13, y: moonPt.y - 13, width: 26, height: 26)),
                    with: .color(Color.indigo.opacity(0.26))
                )
                context.fill(
                    Path(ellipseIn: CGRect(x: moonPt.x - 7, y: moonPt.y - 7, width: 14, height: 14)),
                    with: .color(Color.indigo)
                )
            }
            .frame(height: 76)
            .accessibilityHidden(true)

            VStack(spacing: 10) {
                HStack {
                    Label("Dawn Sun", systemImage: "sun.horizon.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(colors.ink)
                    Spacer()
                    Text(verbatim: PlaceAndRitualsPolicy.formatMinute(wakeMinute))
                        .font(.caption.monospacedDigit().weight(.semibold))
                        .foregroundStyle(colors.secondaryInk)
                }
                Slider(
                    value: Binding(
                        get: { Double(wakeMinute) },
                        set: { onWakeChanged(Int(($0 / 30).rounded()) * 30) }
                    ),
                    in: 240...660,
                    step: 30
                )
                .tint(Color.orange)
                .accessibilityLabel("Dawn Sun window")

                HStack {
                    Label("Evening Moon", systemImage: "moon.stars.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(colors.ink)
                    Spacer()
                    Text(verbatim: PlaceAndRitualsPolicy.formatMinute(sleepMinute))
                        .font(.caption.monospacedDigit().weight(.semibold))
                        .foregroundStyle(colors.secondaryInk)
                }
                Slider(
                    value: Binding(
                        get: { Double(sleepMinute) },
                        set: { onSleepChanged(Int(($0 / 30).rounded()) * 30) }
                    ),
                    in: 1_140...1_410,
                    step: 30
                )
                .tint(Color.indigo)
                .accessibilityLabel("Evening Moon window")
            }

            HStack(spacing: 10) {
                Button {
                    VipiHaptics.selectionChanged()
                    onOpenMorningRitual()
                } label: {
                    Label("Sun Ritual", systemImage: "sun.horizon.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(colors.ink)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(colors.canvas, in: Capsule())
                        .overlay(Capsule().strokeBorder(colors.separator, lineWidth: 1))
                }
                .buttonStyle(VipiPressStyle())

                Button {
                    VipiHaptics.selectionChanged()
                    onOpenEveningRitual()
                } label: {
                    Label("Moon Ritual", systemImage: "moon.stars.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(colors.ink)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(colors.canvas, in: Capsule())
                        .overlay(Capsule().strokeBorder(colors.separator, lineWidth: 1))
                }
                .buttonStyle(VipiPressStyle())
            }
        }
        .padding(16)
        .background(colors.surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(colors.separator, lineWidth: 1)
        )
    }
}
