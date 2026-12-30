import Observation
import SwiftUI
import VipiCore

/// Canonical internal routes still reachable from `Alone Time` and `Me` directory.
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
            return PersonalFloorLabel.resolve(displayName: nil)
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

/// First-Friday monthly feature Parcel archived inside `"Me"`.
struct ArchivedParcelSummary: Equatable, Hashable, Identifiable, Sendable {
    let parcelId: String
    let title: String
    let monthTag: String

    var id: String { parcelId }
}

/// Host callbacks for the Bottom Universal Omnibar.
struct UniversalOmnibarCallbacks: Sendable {
    var onJumpToMe: @MainActor @Sendable () -> Void = {}
    var onSearchQueryChanged: @MainActor @Sendable (String) -> Void = { _ in }
    var onOpenPeerChat: @MainActor @Sendable (String) -> Void = { _ in }
    var onExecuteInMe: @MainActor @Sendable (String) -> Void = { _ in }
    var onSaveNoteToMe: @MainActor @Sendable (String) -> Void = { _ in }
    var onOpenWayfinder: @MainActor @Sendable (String) -> Void = { _ in }
}

/// Deterministic zero-LLM model backing the Bottom Universal Omnibar (replaces vertical
/// `.searchable` so pull-down belongs exclusively to climbing into the `+0.5` Living Horizon).
@MainActor
@Observable
final class UniversalOmnibarModel {
    private let meEngineProvider: () -> MeBotEngine

    private(set) var query = ""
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
        routeDecision =
            decision.kind == .openCapabilityAtlas
            ? OmnibarRouteDecision(kind: .searchPeopleAndMessages)
            : decision
    }

    func clearQuery() {
        query = ""
        routeDecision = OmnibarRouteDecision(kind: .searchPeopleAndMessages)
    }
}

/// Bottom Universal Omnibar (`"Me"` 1-tap anchor + live search/router) with VoiceOver,
/// Dynamic Type `AX3`, and RTL support.
struct UniversalOmnibarAndAtlasView: View {
    let model: UniversalOmnibarModel
    var theme: MeSpaceAppTheme = .guavaCream
    var sanctuaryActive = false
    var personalDisplayName: String? = nil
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
                    Text(verbatim: PersonalFloorLabel.resolve(displayName: personalDisplayName))
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(colors.ink)
                        .lineLimit(1)
                        .padding(.horizontal, 14)
                        .frame(minWidth: 48, minHeight: 44)
                        .background(colors.botCardFill, in: Capsule())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(
                    Text(verbatim: PersonalFloorLabel.jumpAccessibilityLabel(displayName: personalDisplayName))
                )
                .accessibilityIdentifier("omnibar-personal-jump-pill")

                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(colors.secondaryInk)
                    let searchPlaceholder = PersonalFloorLabel.searchPlaceholder(
                        displayName: personalDisplayName
                    )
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
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 5)
            .background(colors.surface.opacity(0.96), in: Capsule())
            .overlay(Capsule().stroke(colors.separator.opacity(0.75), lineWidth: 1))
            .shadow(color: colors.ink.opacity(0.12), radius: 12, y: 4)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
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
                Text(verbatim: PersonalFloorLabel.runActionTitle(displayName: personalDisplayName))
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
                Text(verbatim: PersonalFloorLabel.saveActionTitle(displayName: personalDisplayName))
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
                    Text(verbatim: PersonalFloorLabel.saveActionTitle(displayName: personalDisplayName))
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
