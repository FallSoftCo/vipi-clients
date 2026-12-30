import SwiftUI
import VipiCore

/// App-layer host injecting the user's real `MirrorAvatarCanvas` in calm `"stargaze"` pose into
/// `AloneTimeSanctuaryView` while preserving the acyclic folder DAG (`AloneTime` has zero `Mirror` edge).
struct AloneTimeSanctuaryHostView: View {
    let store: AloneTimeLocalStore
    var theme: MeSpaceAppTheme = .guavaCream
    var mirrorVault: MirrorLocalVault = .shared
    var onBackToMe: @MainActor @Sendable () -> Void = {}
    var onForwardUnwindNoteToMe: @MainActor @Sendable (String) -> Void = { _ in }

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let identity = mirrorVault.currentOrRandomIdentity()
        let catalog = mirrorVault.currentCatalog()
        AloneTimeSanctuaryView(
            store: store,
            theme: theme,
            onBackToMe: onBackToMe,
            onForwardUnwindNoteToMe: onForwardUnwindNoteToMe,
            restingCharacterView: AnyView(
                MirrorAvatarCanvas(
                    identity: identity,
                    catalog: catalog,
                    surface: .mirrorStudio,
                    activeClips: [MirrorActiveClipInstance(clipId: "stargaze")],
                    explicitReduceMotion: reduceMotion,
                    showHybridCornerBadge: false,
                    borderless: true,
                    framing: .portrait,
                    accessibilityLabelText: String(localized: "Resting character")
                )
            )
        )
    }
}
