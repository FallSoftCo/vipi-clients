import SwiftUI
import VipiCore

/// Interactive full-screen First-Run Setup Wizard on Floor `-1` (`{user name}`):
/// 1. `Private notes & settings` (Private offline clarity — never a public profile or feed)
/// 2. `Your look on friends’ Horizons` / `{name} on friends’ Horizons` (Large Mirror stage + look spin)
/// 3. `Place your Horizon` (Visual Horizon artwork grid + live streetscape)
/// 4. `Your Rhythm` (Live `08:00 -> 23:00` day-scrub Horizon + illustrated home styles)
/// 5. `Your theme` (Live 4-theme paper/sky swatches + gentle sound comfort -> `Open {name}`)
struct MeFirstRunWizardView: View {
    let store: MeSpaceStore
    let colors: MeThemeResolvedColors
    var mirrorVault: MirrorLocalVault?
    var userDisplayName: String? = nil
    var onOpenYourLook: () -> Void = {}

    @Environment(\.colorScheme) private var colorScheme
    @State private var spinSeed = 1
    @State private var spunOverrideIdentity: MirrorIdentityDescriptor?

    private var catalog: MirrorCatalog {
        mirrorVault?.currentCatalog() ?? MirrorV3CatalogCodec.corePackV3
    }

    private var activeIdentity: MirrorIdentityDescriptor {
        if let spunOverrideIdentity { return spunOverrideIdentity }
        if let mirrorVault {
            let base = mirrorVault.state.activeIdentity ?? mirrorVault.loadOrDefaultIdentity()
            return MirrorIdentityDescriptor(
                version: base.version,
                revision: base.revision,
                mode: .avatar,
                speciesId: base.speciesId,
                parts: base.parts,
                tints: base.tints,
                fallbacks: base.fallbacks,
                phaseSeed: base.phaseSeed
            )
        }
        return MirrorIdentityDescriptor(
            version: MirrorPolicy.schemaVersion,
            revision: 1,
            mode: .avatar,
            speciesId: "red_fox",
            parts: ["outfit_outer": "trench_editorial", "glasses": "glasses_round"]
        )
    }

    var body: some View {
        VStack(spacing: 0) {
            wizardTopBar
            GeometryReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 16) {
                        switch store.wizardStep {
                        case .justYours:
                            step1JustYours
                        case .yourLook:
                            step2YourLook
                        case .placeHorizon:
                            MeWizardStep3PlaceHorizonView(
                                store: store,
                                colors: colors,
                                identity: activeIdentity,
                                catalog: catalog
                            )
                        case .yourRhythm:
                            MeWizardStep4YourRhythmView(
                                store: store,
                                colors: colors,
                                identity: activeIdentity,
                                catalog: catalog
                            )
                        case .yourFeel:
                            step5YourTheme
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 8)
                    .frame(minHeight: proxy.size.height, alignment: .bottom)
                }
            }
            wizardBottomBar
        }
        .background(colors.canvas.ignoresSafeArea())
        .onChange(of: mirrorVault?.state.activeIdentity) { _, newIdentity in
            if newIdentity != nil, newIdentity != spunOverrideIdentity {
                spunOverrideIdentity = nil
            }
        }
        .accessibilityIdentifier("me-first-run-wizard")
    }

    private var wizardTopBar: some View {
        HStack {
            if store.wizardStep.stepIndex > 0 {
                Button {
                    VipiHaptics.selectionChanged()
                    store.stepBackWizard()
                } label: {
                    Image(systemName: "arrow.left")
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(colors.ink)
                        .frame(width: 44, height: 44)
                        .background(colors.surface.opacity(0.9), in: Circle())
                        .overlay(Circle().stroke(colors.separator, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Back"))
            } else {
                Color.clear.frame(width: 44, height: 44)
            }

            Spacer()

            HStack(spacing: 6) {
                ForEach(MeWizardStep.allCases, id: \.rawValue) { candidate in
                    let isActive = candidate == store.wizardStep
                    let isPassed = candidate.stepIndex < store.wizardStep.stepIndex
                    Capsule()
                        .fill(
                            isActive
                                ? colors.accentSwatch
                                : (isPassed ? colors.accentSwatch.opacity(0.45) : colors.separator)
                        )
                        .frame(width: isActive ? 24 : 8, height: 6)
                }
            }

            Spacer()

            Button {
                VipiHaptics.selectionChanged()
                store.skipFirstRunWizard()
            } label: {
                Text("Skip for now")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(colors.secondaryInk)
                    .frame(minHeight: 44)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("me-wizard-skip")
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
    }

    private var wizardBottomBar: some View {
        Button {
            VipiHaptics.selectionChanged()
            store.advanceWizardStep()
        } label: {
            Text(
                verbatim: store.wizardStep == .yourFeel
                    ? PersonalFloorLabel.openSpaceButtonTitle(displayName: userDisplayName)
                    : String(localized: "Continue")
            )
            .font(.body.weight(.semibold))
            .foregroundStyle(colors.onAction)
            .frame(maxWidth: .infinity, minHeight: 54)
            .background(colors.actionFill, in: Capsule())
        }
        .buttonStyle(VipiPressStyle())
        .padding(.horizontal, 20)
        .padding(.vertical, 12)
        .accessibilityIdentifier("me-wizard-continue")
    }

    private var step1JustYours: some View {
        VStack(alignment: .leading, spacing: 18) {
            ZStack {
                RoundedRectangle(cornerRadius: 28, style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [
                                colors.horizonSky.skyTop.opacity(0.65),
                                colors.horizonSky.skyMid.opacity(0.45),
                                colors.surface
                            ],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                VStack(spacing: 12) {
                    MirrorAvatarCanvas(
                        identity: activeIdentity,
                        catalog: catalog,
                        surface: .mirrorStudio,
                        activeClips: [],
                        explicitReduceMotion: true,
                        showHybridCornerBadge: false,
                        borderless: true,
                        framing: .fullBody
                    )
                    .frame(width: 196, height: 196)
                    Image(systemName: "lock.fill")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(colors.accentSwatch)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(colors.surface.opacity(0.92), in: Capsule())
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: 258)
            .overlay(
                RoundedRectangle(cornerRadius: 28, style: .continuous)
                    .strokeBorder(colors.separator, lineWidth: 1)
            )

            Text(verbatim: PersonalFloorLabel.justYoursTitle(displayName: userDisplayName))
                .font(.system(size: 32, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            Text(
                "Jot private notes, keep a checklist, and adjust your Vipi settings in one place. Everything here stays offline on this phone — never a public profile or feed."
            )
            .font(.system(size: 17, design: .serif))
            .lineSpacing(5)
            .foregroundStyle(colors.secondaryInk)

            HStack(spacing: 8) {
                promisePill(String(localized: "On-device"))
                promisePill(String(localized: "Private"))
                promisePill(String(localized: "No feed"))
            }
        }
    }

    private func promisePill(_ title: String) -> some View {
        Text(verbatim: title)
            .font(.subheadline.weight(.medium))
            .foregroundStyle(colors.ink)
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(colors.surface, in: Capsule())
            .overlay(Capsule().stroke(colors.separator, lineWidth: 1))
    }

    private var step2YourLook: some View {
        VStack(alignment: .leading, spacing: 16) {
            ZStack {
                RoundedRectangle(cornerRadius: 28, style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [
                                colors.horizonSky.skyTop,
                                colors.horizonSky.skyMid,
                                colors.horizonSky.skyHorizon
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                MirrorAvatarCanvas(
                    identity: activeIdentity,
                    catalog: catalog,
                    surface: .mirrorStudio,
                    activeClips: [],
                    explicitReduceMotion: true,
                    showHybridCornerBadge: false,
                    borderless: true,
                    framing: .fullBody
                )
                .frame(width: 232, height: 232)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 262)
            .overlay(RoundedRectangle(cornerRadius: 28, style: .continuous).stroke(colors.separator, lineWidth: 1))

            Text(verbatim: PersonalFloorLabel.lookOnFriendsHorizonsTitle(displayName: userDisplayName))
                .font(.system(size: 28, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            Text(
                "Only close friends you accept see you strolling along the Horizon. Spin a quick look or open the full wardrobe."
            )
            .font(.subheadline)
            .lineSpacing(4)
            .foregroundStyle(colors.secondaryInk)

            HStack(spacing: 10) {
                Button {
                    VipiHaptics.selectionChanged()
                    spinSeed += 1
                    let next = MirrorStudioCatalog.randomizeLook(
                        from: activeIdentity,
                        catalog: catalog,
                        seed: spinSeed
                    )
                    spunOverrideIdentity = next
                    if let mirrorVault {
                        _ = try? mirrorVault.saveActiveIdentity(next)
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "arrow.triangle.2.circlepath")
                            .font(.footnote.weight(.semibold))
                        Text("Try another look")
                            .font(.subheadline.weight(.semibold))
                    }
                    .foregroundStyle(colors.ink)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .background(colors.surface, in: Capsule())
                    .overlay(Capsule().stroke(colors.separator, lineWidth: 1))
                }
                .buttonStyle(.plain)

                Button {
                    VipiHaptics.selectionChanged()
                    spunOverrideIdentity = nil
                    onOpenYourLook()
                } label: {
                    Text("Open Your Look")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(colors.accentSwatch)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(colors.surface, in: Capsule())
                        .overlay(
                            Capsule().stroke(colors.accentSwatch.opacity(0.65), lineWidth: 1.5)
                        )
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var step5YourTheme: some View {
        VStack(alignment: .leading, spacing: 14) {
            ZStack {
                RoundedRectangle(cornerRadius: 26, style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [
                                colors.horizonSky.skyTop,
                                colors.horizonSky.skyMid,
                                colors.horizonSky.skyHorizon
                            ],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                MirrorAvatarCanvas(
                    identity: activeIdentity,
                    catalog: catalog,
                    surface: .mirrorStudio,
                    activeClips: [],
                    explicitReduceMotion: true,
                    showHybridCornerBadge: false,
                    borderless: true,
                    framing: .fullBody
                )
                .frame(width: 196, height: 196)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 224)
            .overlay(RoundedRectangle(cornerRadius: 26, style: .continuous).stroke(colors.separator, lineWidth: 1))

            Text("Your theme")
                .font(.system(size: 28, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            Text("Chat colors and wallpaper update together")
                .font(.subheadline)
                .lineSpacing(4)
                .foregroundStyle(colors.secondaryInk)

            ThemeMiniPreviewGridView(
                activeThemeId: store.activeThemeId,
                dark: colorScheme == .dark,
                onSelectTheme: { chosen in
                    store.selectThemeId(chosen, appendReceipt: false)
                }
            )

            Toggle(
                isOn: Binding(
                    get: { store.horizonRhythm.gentleFriendChimes },
                    set: { enabled in
                        var next = store.horizonRhythm
                        next.gentleFriendChimes = enabled
                        store.updateHorizonRhythm(next)
                    }
                )
            ) {
                Text("Gentle friend chimes")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(colors.ink)
            }
            .tint(colors.accentSwatch)
            .frame(minHeight: 44)
        }
    }
}

/// Subtle single-pill Horizon Place & Rhythm anchor resting gently below the personal space top bar once the
/// wizard has dissolved, allowing 1-tap place or rhythm tweaks anytime.
struct MeHorizonSubtleAnchorChipView: View {
    let store: MeSpaceStore
    let colors: MeThemeResolvedColors
    let onTap: () -> Void

    private var chipText: String {
        if store.horizonRhythm.primaryPlaceId == nil && store.activeDailyOverride == nil {
            return String(localized: "Place your Horizon")
        }
        let comps = Calendar.current.dateComponents([.weekday, .hour, .minute], from: Date())
        let weekday = comps.weekday ?? 4
        let isoDay = weekday == 1 ? 7 : weekday - 1
        let minute = (comps.hour ?? 13) * 60 + (comps.minute ?? 0)
        let placement = MeRoutinePlacementResolver.resolve(
            config: store.horizonRhythm,
            dayOfWeekIso1To7: isoDay,
            localMinuteOfDay: minute,
            activeOverride: store.activeDailyOverride
        )
        let placeName =
            HorizonGeoBiomeAtlas.worldAtlasV1.resolveById(placement.neighborhoodId)?.name
            ?? "Williamsburg"
        let anchorLabel = MeWizardLocalizedLabels.daytimeLabel(store.horizonRhythm.daytimeAnchor)
        return String(format: String(localized: "%1$@ · %2$@"), placeName, anchorLabel)
    }

    var body: some View {
        HStack {
            Button(action: onTap) {
                HStack(spacing: 6) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(colors.accentSwatch)
                    Text(verbatim: chipText)
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(colors.secondaryInk)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .frame(minHeight: 36)
                .background(colors.surface.opacity(0.88), in: Capsule())
                .overlay(Capsule().stroke(colors.separator.opacity(0.8), lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("me-horizon-anchor-chip")
            Spacer()
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 2)
    }
}
