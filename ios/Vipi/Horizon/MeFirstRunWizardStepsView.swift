import SwiftUI
import VipiCore

enum MeWizardLocalizedLabels {
    static func daytimeLabel(_ anchor: MeDaytimeAnchor) -> String {
        switch anchor {
        case .workFromHome: return String(localized: "Work from Home")
        case .office: return String(localized: "Office")
        case .schoolCampus: return String(localized: "School / Campus")
        case .studioWorkshop: return String(localized: "Studio / Workshop")
        case .cafe: return String(localized: "Cafe")
        case .clinicShift: return String(localized: "Clinic / Shift")
        case .outdoors: return String(localized: "Outdoors")
        }
    }

    static func morningLabel(_ vibe: MeMorningVibe) -> String {
        switch vibe {
        case .home: return String(localized: "Home")
        case .coffeeRun: return String(localized: "Coffee Run")
        case .morningWalk: return String(localized: "Morning Walk")
        }
    }

    static func commuteLabel(_ mode: MeCommuteMode) -> String {
        switch mode {
        case .none: return String(localized: "No commute")
        case .walk: return String(localized: "Walk")
        case .bike: return String(localized: "Bike")
        case .trainSubway: return String(localized: "Train / Subway")
        case .drive: return String(localized: "Drive")
        }
    }

    static func eveningLabel(_ anchor: MeEveningAnchor) -> String {
        switch anchor {
        case .gymRun: return String(localized: "Gym / Run")
        case .cookingDinner: return String(localized: "Cooking / Dinner")
        case .parkWalk: return String(localized: "Park Walk")
        case .readingWindDown: return String(localized: "Reading / Wind-Down")
        case .lateStudio: return String(localized: "Late Studio")
        }
    }

    static func scrubLabel(_ stop: MeDayScrubStop) -> String {
        switch stop {
        case .morning0800: return String(localized: "Morning 08:00")
        case .midday1300: return String(localized: "Midday 13:00")
        case .evening1830: return String(localized: "Evening 18:30")
        case .night2300: return String(localized: "Night 23:00")
        }
    }

    static func formatClock(_ totalMinutes: Int) -> String {
        let norm = ((totalMinutes % 1_440) + 1_440) % 1_440
        return String(format: "%02d:%02d", norm / 60, norm % 60)
    }
}

struct MeWizardStep3PlaceHorizonView: View {
    let store: MeSpaceStore
    let colors: MeThemeResolvedColors
    let identity: MirrorIdentityDescriptor
    let catalog: MirrorCatalog

    @State private var searchQuery = ""
    @State private var activeParentId: String?

    private var activePlaceId: String {
        store.horizonRhythm.primaryPlaceId ?? MeRoutinePlacementResolver.defaultPreviewPlaceId
    }

    private var places: [HorizonResolvedPlaceBiome] {
        MeRoutinePlacementResolver.browsePlaces(
            atlas: .worldAtlasV1,
            query: searchQuery,
            parentId: activeParentId,
            limit: 10
        )
    }

    var body: some View {
        let atlas = HorizonGeoBiomeAtlas.worldAtlasV1
        VStack(alignment: .leading, spacing: 12) {
            Text("Place your Horizon")
                .font(.system(size: 28, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            ZStack(alignment: .bottom) {
                LivingHorizonCanvas(
                    state: LivingHorizonUiState(
                        expandFraction: 0.72,
                        fullFillHeightPt: 196,
                        localMinuteOfDay: 1_050,
                        showInSpaceBroadcastStrip: false,
                        placeId: activePlaceId
                    ),
                    actions: LivingHorizonActions(),
                    reduceMotionOverride: true
                )
                MirrorAvatarCanvas(
                    identity: identity,
                    catalog: catalog,
                    surface: .mirrorStudio,
                    activeClips: [],
                    explicitReduceMotion: true,
                    showHybridCornerBadge: false,
                    borderless: true,
                    framing: .fullBody
                )
                .frame(width: 64, height: 64)
                .padding(.bottom, 10)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 156)
            .clipShape(RoundedRectangle(cornerRadius: 24))
            .overlay(RoundedRectangle(cornerRadius: 24).stroke(colors.separator, lineWidth: 1))
            .accessibilityIdentifier("me-wizard-step3-horizon-preview")

            Text(
                "Neighborhood only · only people you choose · never exact coordinates · never public"
            )
            .font(.footnote)
            .foregroundStyle(colors.secondaryInk)

            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(colors.secondaryInk)
                TextField(String(localized: "Search city or neighborhood…"), text: $searchQuery)
                    .foregroundStyle(colors.ink)
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 46)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(colors.separator, lineWidth: 1))

            if let parentId = activeParentId,
                searchQuery.trimmingCharacters(in: .whitespaces).isEmpty,
                let resolvedParent = atlas.resolveById(parentId)
            {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        MeTactileChoiceChipView(
                            label: String(localized: "All places"),
                            selected: false,
                            colors: colors
                        ) {
                            activeParentId = nil
                        }
                        MeTactileChoiceChipView(
                            label: resolvedParent.breadcrumb.joined(separator: " → "),
                            selected: true,
                            colors: colors
                        ) {
                            activeParentId = atlas.nodeById(resolvedParent.id)?.parentId
                        }
                    }
                }
            }

            VStack(spacing: 8) {
                ForEach(places, id: \.id) { place in
                    let isSelected = store.horizonRhythm.primaryPlaceId == place.id
                    let hasChildren = MeRoutinePlacementResolver.hasChildPlaces(placeId: place.id)
                    Button {
                        VipiHaptics.selectionChanged()
                        var next = store.horizonRhythm
                        next.primaryPlaceId = place.id
                        store.updateHorizonRhythm(next)
                        if hasChildren && searchQuery.trimmingCharacters(in: .whitespaces).isEmpty {
                            activeParentId = place.id
                        }
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(verbatim: place.name)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(colors.ink)
                                Text(verbatim: place.breadcrumb.joined(separator: " → "))
                                    .font(.caption)
                                    .foregroundStyle(colors.secondaryInk)
                                    .lineLimit(1)
                            }
                            Spacer()
                            if isSelected {
                                Image(systemName: "checkmark")
                                    .font(.footnote.weight(.bold))
                                    .foregroundStyle(colors.accentSwatch)
                            } else if hasChildren && searchQuery.isEmpty {
                                Image(systemName: "chevron.right")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(colors.secondaryInk)
                            }
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .frame(minHeight: 52)
                        .background(colors.surface, in: RoundedRectangle(cornerRadius: 16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16)
                                .stroke(
                                    isSelected ? colors.accentSwatch : colors.separator,
                                    lineWidth: isSelected ? 2 : 1
                                )
                        )
                    }
                    .buttonStyle(.plain)
                }
            }

            Toggle(
                isOn: Binding(
                    get: { store.horizonRhythm.gpsAutoUpdateOptIn },
                    set: { optIn in
                        var next = store.horizonRhythm
                        next.gpsAutoUpdateOptIn = optIn
                        store.updateHorizonRhythm(next)
                    }
                )
            ) {
                Text("Optional later: update neighborhood with GPS")
                    .font(.footnote)
                    .foregroundStyle(colors.secondaryInk)
            }
            .tint(colors.accentSwatch)
            .frame(minHeight: 44)
        }
    }
}

struct MeWizardStep4YourRhythmView: View {
    let store: MeSpaceStore
    let colors: MeThemeResolvedColors
    let identity: MirrorIdentityDescriptor
    let catalog: MirrorCatalog

    @State private var scrubStop: MeDayScrubStop = .morning0800

    private var placement: MeResolvedRoutinePlacement {
        MeRoutinePlacementResolver.resolve(
            config: store.horizonRhythm,
            dayOfWeekIso1To7: 3,
            localMinuteOfDay: scrubStop.minuteOfDay
        )
    }

    var body: some View {
        let cfg = store.horizonRhythm
        let currentPlacement = placement
        let packBuilding = HorizonBuildingPackCodec.buildingsPackV1.byId(currentPlacement.buildingId)

        VStack(alignment: .leading, spacing: 14) {
            Text("Your Rhythm")
                .font(.system(size: 28, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            Text(
                "Scrub the day above to watch your Horizon shift from morning coffee to quiet night lantern."
            )
            .font(.subheadline)
            .foregroundStyle(colors.secondaryInk)

            dayScrubPreview(placement: currentPlacement, packBuilding: packBuilding)
            morningAndCommuteControls(cfg: cfg)
            daytimeAndEveningControls(cfg: cfg)
        }
    }

    private func dayScrubPreview(
        placement: MeResolvedRoutinePlacement,
        packBuilding: HorizonPackBuilding?
    ) -> some View {
        VStack(spacing: 8) {
            ZStack(alignment: .bottomLeading) {
                LivingHorizonCanvas(
                    state: LivingHorizonUiState(
                        expandFraction: 0.68,
                        fullFillHeightPt: 188,
                        localMinuteOfDay: scrubStop.minuteOfDay,
                        aloneTimeActive: placement.dimmedLantern,
                        showInSpaceBroadcastStrip: false,
                        placeId: placement.neighborhoodId
                    ),
                    actions: LivingHorizonActions(),
                    reduceMotionOverride: true
                )
                if let packBuilding {
                    Canvas { context, size in
                        HorizonBuildingPackPainter.draw(
                            packBuilding,
                            centerX: size.width * 0.62,
                            baselineY: size.height * 0.86,
                            targetWidth: 96,
                            nightGlow: placement.dimmedLantern ? 0.92 : 0.12,
                            in: &context
                        )
                    }
                    .allowsHitTesting(false)
                }
                MirrorAvatarCanvas(
                    identity: identity,
                    catalog: catalog,
                    surface: .mirrorStudio,
                    activeClips: [],
                    explicitReduceMotion: true,
                    showHybridCornerBadge: false,
                    borderless: true,
                    framing: .fullBody
                )
                .frame(width: 58, height: 58)
                .padding(.leading, 52)
                .padding(.bottom, 10)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 148)
            .clipShape(RoundedRectangle(cornerRadius: 22))
            .overlay(RoundedRectangle(cornerRadius: 22).stroke(colors.separator, lineWidth: 1))
            .accessibilityIdentifier("me-wizard-step4-day-scrub-horizon")

            HStack(spacing: 6) {
                ForEach(MeDayScrubStop.allCases, id: \.rawValue) { stop in
                    let active = stop == scrubStop
                    Button {
                        VipiHaptics.selectionChanged()
                        scrubStop = stop
                    } label: {
                        Text(verbatim: MeWizardLocalizedLabels.scrubLabel(stop))
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(active ? colors.onAction : colors.ink)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .background(active ? colors.actionFill : colors.surface, in: Capsule())
                            .overlay(
                                Capsule().stroke(
                                    active ? colors.actionFill : colors.separator,
                                    lineWidth: 1
                                )
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func morningAndCommuteControls(cfg: MeHorizonRhythmConfig) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Morning start")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(colors.ink)
                Spacer()
                MeTactileChoiceChipView(
                    label: MeWizardLocalizedLabels.formatClock(cfg.wakeMinuteOfDay),
                    selected: false,
                    colors: colors
                ) {
                    var next = cfg
                    next.wakeMinuteOfDay = cfg.wakeMinuteOfDay >= 540 ? 390 : cfg.wakeMinuteOfDay + 30
                    store.updateHorizonRhythm(next)
                }
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MeMorningVibe.allCases, id: \.rawValue) { vibe in
                        MeTactileChoiceChipView(
                            label: MeWizardLocalizedLabels.morningLabel(vibe),
                            selected: cfg.morningVibe == vibe,
                            colors: colors
                        ) {
                            var next = cfg
                            next.morningVibe = vibe
                            store.updateHorizonRhythm(next)
                        }
                    }
                }
            }

            Text("Transit")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(colors.ink)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MeCommuteMode.allCases, id: \.rawValue) { mode in
                        MeTactileChoiceChipView(
                            label: MeWizardLocalizedLabels.commuteLabel(mode),
                            selected: cfg.commuteMode == mode,
                            colors: colors
                        ) {
                            var next = cfg
                            next.commuteMode = mode
                            store.updateHorizonRhythm(next)
                        }
                    }
                }
            }
        }
    }

    private func daytimeAndEveningControls(cfg: MeHorizonRhythmConfig) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Daytime anchor")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(colors.ink)
                Spacer()
                Text(
                    verbatim:
                        "\(MeWizardLocalizedLabels.formatClock(cfg.daytimeStartMinute))–\(MeWizardLocalizedLabels.formatClock(cfg.daytimeEndMinute))"
                )
                .font(.footnote.weight(.medium))
                .foregroundStyle(colors.secondaryInk)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MeDaytimeAnchor.allCases, id: \.rawValue) { anchor in
                        MeTactileChoiceChipView(
                            label: MeWizardLocalizedLabels.daytimeLabel(anchor),
                            selected: cfg.daytimeAnchor == anchor,
                            colors: colors
                        ) {
                            var next = cfg
                            next.daytimeAnchor = anchor
                            store.updateHorizonRhythm(next)
                        }
                    }
                }
            }

            let secondLabel =
                cfg.secondaryDaytimePlaceId.flatMap {
                    HorizonGeoBiomeAtlas.worldAtlasV1.resolveById($0)?.name
                } ?? String(localized: "Second daytime neighborhood")
            MeTactileChoiceChipView(
                label: secondLabel,
                selected: cfg.secondaryDaytimePlaceId != nil,
                colors: colors
            ) {
                let cycle: [String?] = [
                    nil,
                    "us/nyc/manhattan/midtown",
                    "us/nyc/brooklyn/park_slope",
                    "jp/kyoto/higashiyama/gion"
                ]
                let idx = cycle.firstIndex(where: { $0 == cfg.secondaryDaytimePlaceId }) ?? 0
                var next = cfg
                next.secondaryDaytimePlaceId = cycle[(idx + 1) % cycle.count]
                store.updateHorizonRhythm(next)
            }

            Text("Evening anchors")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(colors.ink)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MeEveningAnchor.allCases, id: \.rawValue) { anchor in
                        MeTactileChoiceChipView(
                            label: MeWizardLocalizedLabels.eveningLabel(anchor),
                            selected: cfg.eveningAnchors.contains(anchor),
                            colors: colors
                        ) {
                            store.updateHorizonRhythm(cfg.toggleEveningAnchor(anchor))
                        }
                    }
                }
            }

            MeTactileChoiceChipView(
                label: String(localized: "Slower weekends · later mornings, parks & cafes"),
                selected: cfg.slowerWeekends,
                colors: colors
            ) {
                var next = cfg
                next.slowerWeekends.toggle()
                store.updateHorizonRhythm(next)
            }

            HStack {
                Text("Quiet sanctuary & dimmed lantern")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(colors.ink)
                Spacer()
                MeTactileChoiceChipView(
                    label:
                        "\(MeWizardLocalizedLabels.formatClock(cfg.sleepStartMinute))–\(MeWizardLocalizedLabels.formatClock(cfg.wakeMinuteOfDay))",
                    selected: true,
                    colors: colors
                ) {
                    var next = cfg
                    next.sleepStartMinute = cfg.sleepStartMinute >= 1_410 ? 1_290 : cfg.sleepStartMinute + 30
                    store.updateHorizonRhythm(next)
                }
            }
        }
    }
}

struct MeTactileChoiceChipView: View {
    let label: String
    let selected: Bool
    let colors: MeThemeResolvedColors
    let action: () -> Void

    var body: some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            Text(verbatim: label)
                .font(.footnote.weight(selected ? .semibold : .medium))
                .foregroundStyle(selected ? colors.ink : colors.secondaryInk)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .frame(minHeight: 44)
                .background(
                    selected ? colors.accentSwatch.opacity(0.16) : colors.surface,
                    in: Capsule()
                )
                .overlay(
                    Capsule().stroke(
                        selected ? colors.accentSwatch : colors.separator,
                        lineWidth: selected ? 1.5 : 1
                    )
                )
        }
        .buttonStyle(.plain)
    }
}
