import SwiftUI
import VipiCore

/// Shared altitude rail & warm editorial chrome used on Underground Floors `-2` and `-3`.
struct SpatialUndergroundAltitudeRail: View {
    let coordinator: SpatialShellCoordinator
    let userLabel: String
    let colors: MeThemeResolvedColors

    var body: some View {
        HStack(spacing: 6) {
            Button {
                VipiHaptics.selectionChanged()
                coordinator.jumpToChats()
            } label: {
                Image(systemName: "chevron.up")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(colors.ink)
                    .frame(width: 34, height: 34)
                    .background(colors.surface.opacity(0.9), in: Circle())
                    .overlay(Circle().strokeBorder(colors.separator, lineWidth: 0.75))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Return to Chats"))
            .accessibilityIdentifier("underground-return-to-chats")

            Spacer(minLength: 4)

            HStack(spacing: 4) {
                railPill(title: userLabel, floor: .minus1Me, id: "underground-rail-minus1") {
                    coordinator.jumpToMe(sideRoom: .centerMe)
                }
                railPill(
                    title: String(localized: "Routine"),
                    floor: .minus2RoutineSounds,
                    id: "underground-rail-minus2"
                ) {
                    coordinator.jumpToRoutineAndSounds()
                }
                railPill(
                    title: String(localized: "Privacy"),
                    floor: .minus3PrivacyAccount,
                    id: "underground-rail-minus3"
                ) {
                    coordinator.jumpToPrivacyAndAccount()
                }
            }
            .padding(4)
            .background(colors.surface.opacity(0.9), in: Capsule())
            .overlay(Capsule().strokeBorder(colors.separator, lineWidth: 0.75))

            Spacer(minLength: 4)
        }
        .padding(.horizontal, 16)
        .padding(.top, 10)
        .padding(.bottom, 6)
    }

    private func railPill(
        title: String,
        floor: SpatialFloor,
        id: String,
        action: @escaping () -> Void
    ) -> some View {
        let active = coordinator.currentFloor == floor
        return Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            Text(verbatim: title)
                .font(.caption.weight(active ? .bold : .medium))
                .foregroundStyle(active ? colors.onAction : colors.secondaryInk)
                .lineLimit(1)
                .padding(.horizontal, 11)
                .frame(minHeight: 30)
                .background(active ? colors.actionFill : .clear, in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(active ? .isSelected : [])
        .accessibilityIdentifier(id)
    }
}

/// Editorial card container styled with the warm `-1` paper palette (zero generic iOS List/Form).
struct SpatialEditorialUndergroundCard<Content: View>: View {
    let colors: MeThemeResolvedColors
    var strokeColor: Color? = nil
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            content()
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            colors.surface,
            in: RoundedRectangle(cornerRadius: 22, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .strokeBorder(strokeColor ?? colors.separator.opacity(0.75), lineWidth: 1)
        )
    }
}

struct SpatialUndergroundScrollEdgeMetrics: Equatable {
    let topOverscrollPt: Int
    let bottomOverscrollPt: Int
    let isAtTop: Bool
    let isAtBottom: Bool
}

/// Subtle edge transition button / hint anchoring bidirectional floor navigation (`-1 ↔ -2 ↔ -3`).
struct SpatialUndergroundEdgeCue: View {
    let title: String
    let symbol: String
    let colors: MeThemeResolvedColors
    let identifier: String
    let action: () -> Void

    var body: some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            HStack(spacing: 6) {
                Image(systemName: symbol)
                    .font(.caption2.weight(.bold))
                Text(verbatim: title)
                    .font(.caption.weight(.semibold))
            }
            .foregroundStyle(colors.secondaryInk)
            .padding(.horizontal, 14)
            .frame(minHeight: 38)
            .background(colors.surface.opacity(0.72), in: Capsule())
            .overlay(Capsule().strokeBorder(colors.separator.opacity(0.7), lineWidth: 0.75))
        }
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity)
        .accessibilityIdentifier(identifier)
    }
}

/// Floor `-2`: **Routine & Sounds** rendered strictly in the warm `-1` editorial aesthetic.
struct SpatialUndergroundRoutineFloorView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    @Environment(AppState.self) private var state
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var showRoutineWizard = false
    @State private var showCustomSounds = false
    @State private var showPlaceStudio = false
    @State private var showNotifications = false
    @State private var showLanguages = false
    @State private var showThemeStudio = false
    @State private var installedPackCount = 0
    @State private var activeTopOverscrollPt = 0
    @State private var activeBottomOverscrollPt = 0

    private var userLabel: String {
        PersonalFloorLabel.resolve(displayName: chat?.profile?.display_name)
    }

    private var colors: MeThemeResolvedColors {
        coordinator.meStore.activeTheme.resolvedForAppearance(
            darkMode: colorScheme == .dark,
            sanctuaryDesaturated: coordinator.aloneTimeStore.sessionState.phase.isSanctuaryActive
        )
    }

    var body: some View {
        let rhythm = coordinator.meStore.horizonRhythm
        let schedule = chat?.localRoutineSchedule()
        let wakeMin = schedule?.blocks.first(where: { $0.kind == .downtime })?.endMin ?? rhythm.wakeMinuteOfDay
        let sleepMin = schedule?.blocks.first(where: { $0.kind == .downtime })?.startMin ?? rhythm.sleepStartMinute
        let placeName = coordinator.meStore.effectiveHorizonPlaceDisplayName()
        let placeId = coordinator.meStore.effectiveHorizonPlaceId()

        VStack(spacing: 0) {
            SpatialUndergroundAltitudeRail(
                coordinator: coordinator, userLabel: userLabel, colors: colors
            )

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    SpatialUndergroundEdgeCue(
                        title: String(format: String(localized: "Back up to %1$@"), userLabel),
                        symbol: "chevron.up",
                        colors: colors,
                        identifier: "underground-minus2-up-cue"
                    ) {
                        coordinator.jumpToMe(sideRoom: .centerMe)
                    }

                    VStack(alignment: .leading, spacing: 4) {
                        Text("Routine & Sounds")
                            .font(.system(size: 32, weight: .bold, design: .serif))
                            .foregroundStyle(colors.ink)
                        Text("Set your daily rhythm, chimes, sky, and languages.")
                            .font(.subheadline)
                            .foregroundStyle(colors.secondaryInk)
                    }
                    .padding(.horizontal, 2)

                    SpatialSetYourRoutineHeroCard(
                        wakeMinute: wakeMin,
                        sleepMinute: sleepMin,
                        placeLabel: placeName
                    ) {
                        if chat != nil {
                            showRoutineWizard = true
                        } else {
                            showPlaceStudio = true
                        }
                    }

                    QuietTimeExceptionsCardView(
                        store: coordinator.aloneTimeStore,
                        trustedContacts: SpatialShellProjection.buildTrustedContacts(chat: chat),
                        colors: colors
                    )

                    customSoundsCard
                    visualHorizonCard(placeId: placeId, placeName: placeName)

                    HStack(spacing: 12) {
                        ImmersionLensBentoTile(mode: state.immersionMode) {
                            state.immersionMode = state.immersionMode.next
                        }
                        .sensoryFeedback(VipiHaptics.selection, trigger: state.immersionMode)

                        notificationsCard
                    }

                    languagesCard
                    yourThemeCard

                    SpatialUndergroundEdgeCue(
                        title: String(localized: "Down to Privacy & Account"),
                        symbol: "chevron.down",
                        colors: colors,
                        identifier: "underground-minus2-down-cue"
                    ) {
                        coordinator.jumpToPrivacyAndAccount()
                    }
                }
                .padding(.horizontal, 18)
                .padding(.top, 6)
                .padding(.bottom, 36)
            }
            .scrollBounceBehavior(.always, axes: .vertical)
            .onScrollGeometryChange(for: SpatialUndergroundScrollEdgeMetrics.self) { geo in
                let offset = geo.contentOffset.y + geo.contentInsets.top
                let maxOffset = max(0, geo.contentSize.height - geo.containerSize.height)
                return SpatialUndergroundScrollEdgeMetrics(
                    topOverscrollPt: Int(max(0, -offset)),
                    bottomOverscrollPt: offset > maxOffset ? Int(offset - maxOffset) : 0,
                    isAtTop: offset <= CGFloat(SpatialFloorTransitionEngine.meTopScrollTolerancePt),
                    isAtBottom: offset >= maxOffset - CGFloat(SpatialFloorTransitionEngine.meTopScrollTolerancePt)
                )
            } action: { _, metrics in
                activeTopOverscrollPt = metrics.topOverscrollPt
                activeBottomOverscrollPt = metrics.bottomOverscrollPt
                coordinator.onUndergroundEdgePullChanged(
                    pullDownPt: metrics.topOverscrollPt,
                    pullUpPt: metrics.bottomOverscrollPt,
                    isAtTop: metrics.isAtTop,
                    isAtBottom: metrics.isAtBottom
                )
            }
            .onScrollPhaseChange { oldPhase, newPhase in
                guard oldPhase == .interacting, newPhase != .interacting else { return }
                handleScrollRelease()
            }
        }
        .offset(
            y: reduceMotion
                ? 0
                : (coordinator.meExitPullFraction * 26 - coordinator.undergroundBottomPullFraction * 26)
        )
        .background(colors.canvas.ignoresSafeArea())
        .fullScreenCover(isPresented: $showRoutineWizard) {
            if let chat {
                NavigationStack {
                    CharacterEtiquetteWizardView(chat: chat, onFinished: { showRoutineWizard = false })
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) {
                                Button("Close") { showRoutineWizard = false }
                            }
                        }
                }
            }
        }
        .fullScreenCover(isPresented: $showCustomSounds) {
            if let chat {
                CustomSoundPickerSheet(chat: chat, mode: .ownSlot(.message))
            }
        }
        .fullScreenCover(isPresented: $showPlaceStudio) {
            PlaceAndRitualsStudioSheet(
                meStore: coordinator.meStore,
                mirrorVault: coordinator.mirrorVault,
                chat: chat,
                broadcastsStore: coordinator.broadcastsStore
            )
        }
        .fullScreenCover(isPresented: $showNotifications) {
            NavigationStack {
                NotificationSettingsView(chat: chat)
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Done") { showNotifications = false }
                        }
                    }
            }
        }
        .fullScreenCover(isPresented: $showLanguages) {
            NavigationStack {
                LanguageDownloadView()
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Done") { showLanguages = false }
                        }
                    }
            }
        }
        .fullScreenCover(isPresented: $showThemeStudio) {
            @Bindable var bindableState = state
            let appearanceIndex: Int =
                switch bindableState.appearance {
                case .system: 0
                case .light: 1
                case .dark: 2
                }
            ThemeAndWallpaperFullScreenView(
                activeThemeId: coordinator.meStore.activeThemeId,
                activeWallpaper: coordinator.meStore.activeWallpaper,
                appearanceSelection: appearanceIndex,
                onSelectAppearance: { idx in
                    switch idx {
                    case 1: bindableState.appearance = .light
                    case 2: bindableState.appearance = .dark
                    default: bindableState.appearance = .system
                    }
                },
                onSelectTheme: { chosen in
                    coordinator.meStore.selectThemeId(chosen, appendReceipt: false)
                },
                onSelectWallpaper: { wallpaper in
                    coordinator.meStore.selectWallpaper(wallpaper)
                },
                onBack: { showThemeStudio = false }
            )
        }
        .task {
            installedPackCount =
                BergamotCatalogParser.supportedPackCodes.filter {
                    BergamotPackStore.shared.isInstalled($0)
                }.count
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("spatial-floor-minus2-routine")
    }

    private var customSoundsCard: some View {
        let soundSummary =
            chat.map {
                CustomSoundLabels.summary(for: $0.ownCustomSound(slot: .message)?.wire)
            } ?? String(localized: "Default")
        let identity = coordinator.mirrorVault.currentOrRandomIdentity()
        return Button {
            VipiHaptics.selectionChanged()
            if chat != nil { showCustomSounds = true }
        } label: {
            SpatialEditorialUndergroundCard(colors: colors) {
                HStack(spacing: 14) {
                    CustomSoundCharacterVignetteView(
                        identity: identity,
                        catalog: coordinator.mirrorVault.currentCatalog(),
                        pulseState: CustomSoundPulseState.resolve(
                            phase: .idle,
                            isPlayingPreview: false,
                            selectedPreset: nil
                        ),
                        pulseToken: 0,
                        colors: colors,
                        compact: true
                    )
                    .frame(width: 108, height: 108)

                    VStack(alignment: .leading, spacing: 6) {
                        Text("Custom Sounds")
                            .font(.system(size: 20, weight: .bold, design: .serif))
                            .foregroundStyle(colors.ink)
                            .lineLimit(1)
                            .minimumScaleFactor(0.9)
                        Text(verbatim: soundSummary)
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(colors.accentSwatch)
                            .lineLimit(1)
                        Text("Pick a chime or record your own.")
                            .font(.caption)
                            .foregroundStyle(colors.secondaryInk)
                            .lineLimit(2)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    Spacer(minLength: 0)
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(colors.secondaryInk)
                }
            }
        }
        .buttonStyle(VipiPressStyle())
        .disabled(chat == nil)
        .accessibilityIdentifier("settings-soundscapes-tile")
    }

    private func visualHorizonCard(placeId: String, placeName: String) -> some View {
        let resolvedPlace = HorizonGeoBiomeAtlas.worldAtlasV1.resolveById(
            HorizonFlattenedWorldPainter.normalizePlaceId(placeId)
        )
        return VStack(alignment: .leading, spacing: 8) {
            Text("Visual Horizon & Place")
                .font(.caption.weight(.bold))
                .foregroundStyle(colors.secondaryInk)
                .padding(.horizontal, 4)

            if let resolvedPlace {
                HorizonPlaceArtworkTileView(
                    place: resolvedPlace,
                    selected: true,
                    height: 138,
                    colors: colors
                ) {
                    showPlaceStudio = true
                }
                .accessibilityIdentifier("settings-place-studio-tile")
            } else {
                Button {
                    VipiHaptics.selectionChanged()
                    showPlaceStudio = true
                } label: {
                    SpatialEditorialUndergroundCard(colors: colors) {
                        HStack {
                            Text(verbatim: placeName)
                                .font(.headline)
                                .foregroundStyle(colors.ink)
                            Spacer()
                            Image(systemName: "chevron.right").foregroundStyle(colors.secondaryInk)
                        }
                    }
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("settings-place-studio-tile")
            }
        }
    }

    private var notificationsCard: some View {
        Button {
            VipiHaptics.selectionChanged()
            showNotifications = true
        } label: {
            SpatialBentoTile(
                title: String(localized: "Notifications"),
                subtitle: chat?.previewsOutsideApp == true
                    ? String(localized: "Previews on") : String(localized: "Private banners")
            ) {
                StudioTileIconBadge(systemImage: "bell.badge.fill", tint: colors.accentSwatch)
            }
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityIdentifier("settings-notifications-tile")
    }

    private var languagesCard: some View {
        SpatialEditorialUndergroundCard(colors: colors) {
            Button {
                VipiHaptics.selectionChanged()
                showLanguages = true
            } label: {
                HStack(spacing: 12) {
                    StudioTileIconBadge(
                        systemImage: "character.book.closed.fill", tint: colors.accentSwatch
                    )
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Languages & Voices")
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(colors.ink)
                        Text("Offline translation packs and natural speech")
                            .font(.caption)
                            .foregroundStyle(colors.secondaryInk)
                    }
                    Spacer()
                    if installedPackCount > 0 {
                        Text(verbatim: "\(installedPackCount)")
                            .font(.caption2.monospacedDigit().weight(.bold))
                            .foregroundStyle(colors.accentSwatch)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(colors.accentSwatch.opacity(0.14), in: Capsule())
                    }
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(colors.secondaryInk)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("language-settings-link")

            NeuralVoiceSettingsRow()
        }
    }

    private var yourThemeCard: some View {
        @Bindable var bindableState = state
        return SpatialEditorialUndergroundCard(colors: colors) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Your theme")
                    .font(.system(size: 20, weight: .bold, design: .serif))
                    .foregroundStyle(colors.ink)
                Text("Chat colors and wallpaper update together")
                    .font(.caption)
                    .foregroundStyle(colors.secondaryInk)
            }

            ThemeMiniPreviewGridView(
                activeThemeId: coordinator.meStore.activeThemeId,
                dark: colorScheme == .dark,
                onSelectTheme: { chosen in
                    coordinator.meStore.selectThemeId(chosen, appendReceipt: false)
                }
            )

            Button {
                VipiHaptics.selectionChanged()
                showThemeStudio = true
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: "photo.on.rectangle.angled")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(colors.accentSwatch)
                    Text("Customize wallpaper")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(colors.ink)
                    Spacer()
                    Text(verbatim: coordinator.meStore.activeWallpaper.localizedTitle)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(colors.secondaryInk)
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(colors.secondaryInk)
                }
                .padding(.vertical, 6)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("underground-customize-wallpaper")

            Divider().overlay(colors.separator)
            SettingsAppearancePillStrip(appearance: $bindableState.appearance)
                .sensoryFeedback(VipiHaptics.selection, trigger: bindableState.appearance)
            Divider().overlay(colors.separator)
            Toggle("Animate conversation background", isOn: $bindableState.animateConversationBackground)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(colors.ink)
                .tint(colors.accentSwatch)
                .accessibilityIdentifier("settings-conversation-motion")
        }
    }

    private func handleScrollRelease() {
        if activeTopOverscrollPt > 0 {
            let pull = activeTopOverscrollPt
            activeTopOverscrollPt = 0
            if coordinator.onVerticalPullRelease(
                pullDistancePt: pull, flingVelocityPtPerSec: pull * 3,
                gestureStartedAtTop: true, gestureStartedAtBottom: false, reduceMotion: reduceMotion
            ) {
                VipiHaptics.selectionChanged()
            }
        } else if activeBottomOverscrollPt > 0 {
            let pullUp = activeBottomOverscrollPt
            activeBottomOverscrollPt = 0
            if coordinator.onBottomPullReleaseFromUnderground(
                pullUpPt: pullUp, flingVelocityPtPerSec: -pullUp * 3,
                isAtBottom: true, reduceMotion: reduceMotion
            ) {
                VipiHaptics.selectionChanged()
            }
        }
    }
}
