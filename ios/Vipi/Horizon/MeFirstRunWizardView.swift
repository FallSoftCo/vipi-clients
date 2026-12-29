import SwiftUI
import VipiCore

/// Interactive 5-beat First-Run Setup Wizard on Floor `-1` `"Me"` (1:1 iOS parity with Android):
/// 1. `Just yours` (Private offline clarity — never a public profile or feed)
/// 2. `Your look on friends’ Horizons` (Live interactive Mirror stage + quick look spin)
/// 3. `Place your Horizon` (Zero-GPS offline visual neighborhood picker + live `v6.2` streetscape)
/// 4. `Your Rhythm` (Live `08:00 -> 23:00` day-scrub Horizon + `54+` building-backed routine)
/// 5. `Your Feel` (Live 4-theme paper/sky swatches + gentle sound & immersion comfort -> `Open Me`)
struct MeFirstRunWizardView: View {
    let store: MeSpaceStore
    let colors: MeThemeResolvedColors
    var mirrorVault: MirrorLocalVault?
    var onOpenYourLook: () -> Void = {}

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
                        step5YourFeel
                    }
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 8)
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
            Text(store.wizardStep == .yourFeel ? "Open Me" : "Continue")
                .font(.body.weight(.semibold))
                .foregroundStyle(colors.onAction)
                .frame(maxWidth: .infinity, minHeight: 52)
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
                Circle()
                    .fill(colors.noteBubbleFill.opacity(0.65))
                    .frame(width: 64, height: 64)
                Image(systemName: "lock")
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(colors.accentSwatch)
            }

            Text("Just yours")
                .font(.system(size: 32, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            Text(
                "Me is your private offline notebook and quiet control room. Never a public profile, never a feed, never seen by anyone."
            )
            .font(.system(size: 17, design: .serif))
            .lineSpacing(5)
            .foregroundStyle(colors.secondaryInk)

            VStack(alignment: .leading, spacing: 8) {
                promisePill(String(localized: "Stays on this device"))
                promisePill(String(localized: "Never a public profile"))
                promisePill(String(localized: "No followers or feed"))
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
            Text("Your look on friends’ Horizons")
                .font(.system(size: 28, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            Text(
                "Only close friends you accept see you strolling along the Horizon. Spin a quick look or open the full wardrobe."
            )
            .font(.subheadline)
            .lineSpacing(4)
            .foregroundStyle(colors.secondaryInk)

            ZStack {
                RoundedRectangle(cornerRadius: 26)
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
                .frame(width: 188, height: 188)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 228)
            .overlay(RoundedRectangle(cornerRadius: 26).stroke(colors.separator, lineWidth: 1))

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

    private var step5YourFeel: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Your Feel")
                .font(.system(size: 28, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)

            Text(
                "Choose a paper palette paired with your Horizon sky, and set gentle sound defaults."
            )
            .font(.subheadline)
            .lineSpacing(4)
            .foregroundStyle(colors.secondaryInk)

            ForEach(MeSpaceAppTheme.allCases) { theme in
                let preview = theme.resolveColors(sanctuaryDesaturated: false)
                let isSelected = theme == store.activeTheme
                Button {
                    VipiHaptics.selectionChanged()
                    store.selectTheme(theme, appendReceipt: false)
                } label: {
                    HStack {
                        Text(verbatim: theme.localizedTitle)
                            .font(.body.weight(.semibold))
                            .foregroundStyle(preview.ink)
                        Spacer()
                        RoundedRectangle(cornerRadius: 12)
                            .fill(
                                LinearGradient(
                                    colors: [
                                        preview.horizonSky.skyTop,
                                        preview.horizonSky.skyMid,
                                        preview.horizonSky.skyHorizon
                                    ],
                                    startPoint: .leading,
                                    endPoint: .trailing
                                )
                            )
                            .frame(width: 68, height: 24)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(preview.separator, lineWidth: 1)
                            )
                        Circle()
                            .fill(preview.accentSwatch)
                            .frame(width: 20, height: 20)
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 14)
                    .frame(minHeight: 60)
                    .background(preview.canvas, in: RoundedRectangle(cornerRadius: 18))
                    .overlay(
                        RoundedRectangle(cornerRadius: 18)
                            .stroke(
                                isSelected ? preview.accentSwatch : preview.separator,
                                lineWidth: isSelected ? 2 : 1
                            )
                    )
                }
                .buttonStyle(VipiPressStyle())
            }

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

            Text("Hold anywhere in Me to reveal your home language")
                .font(.footnote)
                .foregroundStyle(colors.secondaryInk)
        }
    }
}

/// Subtle single-pill Horizon Place & Rhythm anchor resting gently below the `Me` top bar once the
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
