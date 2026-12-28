import Observation
import SwiftUI
import VipiCore

/// Canonical destinations reachable in 1 tap from the `[ ⊞ ]` Live Capability Atlas.
enum HorizonAtlasDestination: String, CaseIterable, Equatable, Identifiable, Sendable {
    case me = "me"
    case mirror = "mirror"
    case aloneTime = "alone_time"
    case broadcasts = "broadcasts"
    case appThemes = "app_themes"
    case grammar = "grammar"
    case customSounds = "custom_sounds"
    case etiquette = "etiquette"
    case shareTarget = "share_target"

    var id: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .me:
            return String(localized: "Me")
        case .mirror:
            return String(localized: "Mirror")
        case .aloneTime:
            return String(localized: "Alone Time")
        case .broadcasts:
            return String(localized: "Broadcasts")
        case .appThemes:
            return String(localized: "App Themes")
        case .grammar:
            return String(localized: "Grammar")
        case .customSounds:
            return String(localized: "Custom Sounds")
        case .etiquette:
            return String(localized: "Etiquette")
        case .shareTarget:
            return String(localized: "Place & Rituals")
        }
    }
}

/// First-Friday monthly feature Parcel archived inside `"Me"` / `[ ⊞ ]` Atlas.
struct ArchivedParcelSummary: Equatable, Hashable, Identifiable, Sendable {
    let parcelId: String
    let title: String
    let monthTag: String

    var id: String { parcelId }
}

/// Host callbacks for the Bottom Universal Omnibar & `[ ⊞ ]` Live Capability Atlas.
struct UniversalOmnibarCallbacks: Sendable {
    var onJumpToMe: @MainActor @Sendable () -> Void = {}
    var onSearchQueryChanged: @MainActor @Sendable (String) -> Void = { _ in }
    var onOpenPeerChat: @MainActor @Sendable (String) -> Void = { _ in }
    var onExecuteInMe: @MainActor @Sendable (String) -> Void = { _ in }
    var onSaveNoteToMe: @MainActor @Sendable (String) -> Void = { _ in }
    var onOpenWayfinder: @MainActor @Sendable (String) -> Void = { _ in }
    var onSelectAtlasDestination: @MainActor @Sendable (HorizonAtlasDestination) -> Void = { _ in }
    var onOpenArchivedParcel: @MainActor @Sendable (ArchivedParcelSummary) -> Void = { _ in }
}

/// Deterministic zero-LLM model backing the Bottom Universal Omnibar (replaces vertical
/// `.searchable` so pull-down belongs exclusively to climbing into the `+0.5` Living Horizon).
@MainActor
@Observable
final class UniversalOmnibarModel {
    private let meEngineProvider: () -> MeBotEngine

    private(set) var query = ""
    private(set) var isAtlasOpen = false
    private(set) var atlasFilterQuery = ""
    private(set) var routeDecision = OmnibarRouteDecision(kind: .searchPeopleAndMessages)

    init(meEngineProvider: @escaping () -> MeBotEngine) {
        self.meEngineProvider = meEngineProvider
    }

    func updateQuery(_ newQuery: String) {
        query = newQuery
        let decision = HorizonOmnibarRouter.route(
            rawInput: newQuery,
            openAtlasTapped: false,
            meEngine: meEngineProvider()
        )
        routeDecision = decision
        if decision.kind == .openCapabilityAtlas {
            isAtlasOpen = true
        }
    }

    func tapOpenAtlas() {
        routeDecision = HorizonOmnibarRouter.route(
            rawInput: query,
            openAtlasTapped: true,
            meEngine: meEngineProvider()
        )
        atlasFilterQuery = ""
        isAtlasOpen = true
    }

    func dismissAtlas() {
        isAtlasOpen = false
        atlasFilterQuery = ""
    }

    func updateAtlasFilter(_ raw: String) {
        atlasFilterQuery = raw
    }

    func clearQuery() {
        query = ""
        routeDecision = OmnibarRouteDecision(kind: .searchPeopleAndMessages)
    }

    func filteredDestinations() -> [HorizonAtlasDestination] {
        let needle = atlasFilterQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !needle.isEmpty else { return HorizonAtlasDestination.allCases }
        return HorizonAtlasDestination.allCases.filter { dest in
            dest.localizedTitle.lowercased().contains(needle)
                || dest.rawValue.replacingOccurrences(of: "_", with: " ").contains(needle)
        }
    }
}

/// Bottom Universal Omnibar (`"Me"` 1-tap anchor + live search/router + `[ ⊞ ]` Live Capability
/// Atlas) with VoiceOver, Dynamic Type `AX3`, and RTL support.
struct UniversalOmnibarAndAtlasView: View {
    let model: UniversalOmnibarModel
    var theme: MeSpaceAppTheme = .guavaCream
    var sanctuaryActive = false
    var archivedParcels: [ArchivedParcelSummary] = []
    var callbacks = UniversalOmnibarCallbacks()

    @Environment(\.colorScheme) private var colorScheme
    @FocusState private var searchFocused: Bool

    private var colors: MeThemeResolvedColors {
        theme.resolvedForAppearance(
            darkMode: colorScheme == .dark,
            sanctuaryDesaturated: sanctuaryActive
        )
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if !model.query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                liveRouteSuggestionButton
            }

            HStack(spacing: 8) {
                Button {
                    VipiHaptics.selectionChanged()
                    callbacks.onJumpToMe()
                } label: {
                    Text("Me")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(colors.ink)
                        .padding(.horizontal, 14)
                        .frame(minWidth: 48, minHeight: 44)
                        .background(colors.botCardFill, in: Capsule())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(Text("Jump to Me space"))

                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(colors.secondaryInk)
                    let searchPlaceholder = String(localized: "Search people, messages, or tell Me…")
                    TextField(
                        searchPlaceholder,
                        text: Binding(
                            get: { model.query },
                            set: { next in
                                model.updateQuery(next)
                                callbacks.onSearchQueryChanged(next)
                            }
                        ),
                        prompt: Text(verbatim: searchPlaceholder).foregroundStyle(colors.secondaryInk)
                    )
                    .focused($searchFocused)
                    .foregroundStyle(colors.ink)
                    .submitLabel(.search)
                    if !model.query.isEmpty {
                        Button {
                            VipiHaptics.selectionChanged()
                            model.clearQuery()
                            callbacks.onSearchQueryChanged("")
                            searchFocused = false
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.body)
                                .foregroundStyle(colors.secondaryInk)
                                .frame(minWidth: 44, minHeight: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Clear search")
                        .accessibilityIdentifier("omnibar-clear-button")
                    }
                }
                .padding(.leading, 12)
                .padding(.trailing, model.query.isEmpty ? 12 : 0)
                .frame(minHeight: 44)

                Button {
                    VipiHaptics.selectionChanged()
                    model.tapOpenAtlas()
                } label: {
                    Image(systemName: "square.grid.2x2")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(colors.accentSwatch)
                        .frame(width: 44, height: 44)
                        .background(colors.botCardFill, in: Circle())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(Text("Open Capability Atlas"))
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 5)
            .background(colors.surface.opacity(0.96), in: Capsule())
            .overlay(Capsule().stroke(colors.separator.opacity(0.75), lineWidth: 1))
            .shadow(color: colors.ink.opacity(0.12), radius: 12, y: 4)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .sheet(
            isPresented: Binding(
                get: { model.isAtlasOpen },
                set: { if !$0 { model.dismissAtlas() } }
            )
        ) {
            LiveCapabilityAtlasSheet(
                model: model,
                colors: colors,
                archivedParcels: archivedParcels,
                onSelectDestination: { destination in
                    VipiHaptics.selectionChanged()
                    model.dismissAtlas()
                    callbacks.onSelectAtlasDestination(destination)
                },
                onSelectParcel: { parcel in
                    VipiHaptics.selectionChanged()
                    model.dismissAtlas()
                    callbacks.onOpenArchivedParcel(parcel)
                }
            )
            .presentationDetents([.medium, .large])
        }
    }

    @ViewBuilder
    private var liveRouteSuggestionButton: some View {
        let decision = model.routeDecision
        let trimmed = model.query.trimmingCharacters(in: .whitespacesAndNewlines)

        switch decision.kind {
        case .filterOrOpenPeer:
            if let peerId = decision.matchedPeerId {
                Button {
                    model.clearQuery()
                    callbacks.onOpenPeerChat(peerId)
                } label: {
                    Text(String(format: String(localized: "Open chat · %1$@"), peerId))
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(colors.ink)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 44)
                        .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 12))
                }
            }
        case .routeMeCommand:
            Button {
                model.clearQuery()
                callbacks.onExecuteInMe(trimmed)
            } label: {
                Text("Run in Me")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(colors.onAction)
                    .padding(.horizontal, 12)
                    .frame(minHeight: 44)
                    .background(colors.actionFill, in: RoundedRectangle(cornerRadius: 12))
            }
        case .routeMeJournal:
            Button {
                model.clearQuery()
                callbacks.onSaveNoteToMe(trimmed)
            } label: {
                Text("Save to Me")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(colors.ink)
                    .padding(.horizontal, 12)
                    .frame(minHeight: 44)
                    .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 12))
            }
        case .routeWayfinder:
            Button {
                model.clearQuery()
                callbacks.onOpenWayfinder(trimmed)
            } label: {
                Text("Wayfinder · Local Service · Not E2EE")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(colors.ink)
                    .padding(.horizontal, 12)
                    .frame(minHeight: 44)
                    .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 10))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10)
                            .stroke(colors.accentSwatch, lineWidth: 1)
                    )
            }
        case .searchPeopleAndMessages:
            if decision.offersSaveToMeChip {
                Button {
                    model.clearQuery()
                    callbacks.onSaveNoteToMe(trimmed)
                } label: {
                    Text("Save to Me")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(colors.ink)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 44)
                        .background(colors.botCardFill, in: RoundedRectangle(cornerRadius: 12))
                }
            }
        case .openCapabilityAtlas:
            EmptyView()
        }
    }
}

private struct LiveCapabilityAtlasSheet: View {
    let model: UniversalOmnibarModel
    let colors: MeThemeResolvedColors
    let archivedParcels: [ArchivedParcelSummary]
    let onSelectDestination: (HorizonAtlasDestination) -> Void
    let onSelectParcel: (ArchivedParcelSummary) -> Void

    private let gridColumns = [
        GridItem(.adaptive(minimum: 148), spacing: 10)
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Capability Atlas")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(colors.ink)
                Text("Jump anywhere in Vipi in one tap—every feature free for everyone.")
                    .font(.subheadline)
                    .foregroundStyle(colors.secondaryInk)

                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(colors.secondaryInk)
                    let filterPlaceholder = String(localized: "Search people, messages, or tell Me…")
                    TextField(
                        filterPlaceholder,
                        text: Binding(
                            get: { model.atlasFilterQuery },
                            set: { model.updateAtlasFilter($0) }
                        ),
                        prompt: Text(verbatim: filterPlaceholder).foregroundStyle(colors.secondaryInk)
                    )
                    .foregroundStyle(colors.ink)
                }
                .padding(.horizontal, 12)
                .frame(minHeight: 44)
                .background(colors.canvas, in: RoundedRectangle(cornerRadius: 14))
                .overlay(
                    RoundedRectangle(cornerRadius: 14)
                        .stroke(colors.separator, lineWidth: 1)
                )

                LazyVGrid(columns: gridColumns, spacing: 10) {
                    ForEach(model.filteredDestinations()) { destination in
                        Button {
                            onSelectDestination(destination)
                        } label: {
                            HStack {
                                Text(verbatim: destination.localizedTitle)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(colors.ink)
                                Spacer()
                                Image(systemName: "arrow.forward")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(colors.accentSwatch)
                            }
                            .padding(.horizontal, 14)
                            .frame(minHeight: 50)
                            .background(colors.botCardFill.opacity(0.72), in: RoundedRectangle(cornerRadius: 18))
                            .shadow(color: colors.ink.opacity(0.05), radius: 3, y: 1)
                        }
                        .buttonStyle(VipiPressStyle())
                    }
                }

                VStack(alignment: .leading, spacing: 6) {
                    Text("Archived Parcels")
                        .font(.headline.weight(.bold))
                        .foregroundStyle(colors.ink)
                    Text("First-Friday monthly feature releases you can revisit anytime.")
                        .font(.footnote)
                        .foregroundStyle(colors.secondaryInk)

                    ForEach(archivedParcels) { parcel in
                        Button {
                            onSelectParcel(parcel)
                        } label: {
                            HStack {
                                Text(verbatim: parcel.title)
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(colors.ink)
                                Spacer()
                                Text(verbatim: parcel.monthTag)
                                    .font(.caption)
                                    .foregroundStyle(colors.secondaryInk)
                            }
                            .padding(.vertical, 12)
                            .frame(minHeight: 46)
                        }
                        .buttonStyle(.plain)
                        Divider().background(colors.separator.opacity(0.45))
                    }
                }
            }
            .padding(18)
        }
        .background(colors.surface.ignoresSafeArea())
    }
}
