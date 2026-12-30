import SwiftUI
import VipiCore

/// Lightweight one-time introduction for existing users upgrading from pre-`1.1.3`
/// who already have a signed-in account and haven't seen their newly randomized
/// character or the `Me` space yet.
struct UpgradeCharacterIntroModifier: ViewModifier {
    let state: AppState
    let chat: ChatSession
    @State private var showingIntro = false
    @State private var introIdentity: MirrorIdentityDescriptor?

    private var triggerKey: String {
        let ready = chat.profile != nil && !chat.needsIdentitySetup
        return "\(state.isAuthenticated)|\(chat.isGuestAccount)|\(ready)|\(state.hasSeenUpgradeCharacterIntro)"
    }

    func body(content: Content) -> some View {
        content
            .task(id: triggerKey) {
                guard
                    AppState.shouldPresentUpgradeCharacterIntro(
                        isAuthenticated: state.isAuthenticated,
                        isGuest: chat.isGuestAccount,
                        profileReady: chat.profile != nil && !chat.needsIdentitySetup,
                        hasSeenIntro: state.hasSeenUpgradeCharacterIntro,
                        didRunFreshOnboarding: state.didRunFreshOnboarding
                    )
                else { return }
                let vault = state.spatialShell.mirrorVault
                introIdentity = vault.ensureActiveIdentity()
                showingIntro = true
            }
            .fullScreenCover(isPresented: $showingIntro, onDismiss: markSeen) {
                if let identity = introIdentity {
                    UpgradeCharacterIntroSheet(
                        identity: identity,
                        catalog: state.spatialShell.mirrorVault.currentCatalog(),
                        userDisplayName: chat.profile?.display_name,
                        onLooksGood: {
                            markSeen()
                            showingIntro = false
                        },
                        onCustomizeInMe: {
                            markSeen()
                            showingIntro = false
                            state.spatialShell.openMinus1SideRoom(.leadingMirror)
                        }
                    )
                }
            }
    }

    private func markSeen() {
        state.markUpgradeCharacterIntroSeen()
    }
}

struct UpgradeCharacterIntroSheet: View {
    let identity: MirrorIdentityDescriptor
    let catalog: MirrorCatalog
    var userDisplayName: String? = nil
    let onLooksGood: () -> Void
    let onCustomizeInMe: () -> Void
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var speciesName: String {
        MirrorStudioCatalog.localizedSpeciesName(identity.speciesId, catalog: catalog)
    }

    private var isFullBody: Bool {
        catalog.species[identity.speciesId]?.fullBody == true
    }

    var body: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 24)

            VStack(spacing: 18) {
                ZStack {
                    Circle()
                        .fill(
                            RadialGradient(
                                colors: [
                                    VipiDesign.highlight.opacity(0.22),
                                    VipiDesign.outgoingBubble.opacity(0.32),
                                    VipiDesign.canvas.opacity(0.0)
                                ],
                                center: .center,
                                startRadius: 16,
                                endRadius: 128
                            )
                        )
                        .frame(width: 256, height: 256)
                        .accessibilityHidden(true)

                    MirrorAvatarCanvas(
                        identity: identity,
                        catalog: catalog,
                        surface: .mirrorStudio,
                        activeClips: MirrorVectorGraphics.defaultIdleClips,
                        explicitReduceMotion: reduceMotion,
                        showHybridCornerBadge: false,
                        borderless: isFullBody,
                        framing: isFullBody ? .fullBody : .portrait,
                        accessibilityLabelText: speciesName
                    )
                    .frame(width: 224, height: 240)
                    .accessibilityIdentifier("upgrade-character-intro-avatar")
                }

                VStack(spacing: 10) {
                    Text(speciesName)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(VipiDesign.secondary)

                    Text(verbatim: PersonalFloorLabel.meetCharacterHeadline(displayName: userDisplayName))
                        .font(.largeTitle.bold())
                        .foregroundStyle(VipiDesign.ink)
                        .multilineTextAlignment(.center)
                        .accessibilityAddTraits(.isHeader)
                        .accessibilityIdentifier("upgrade-character-intro-title")

                    Text(
                        verbatim: PersonalFloorLabel.meetCharacterBody(
                            displayName: userDisplayName, speciesName: speciesName
                        )
                    )
                    .font(.body)
                    .foregroundStyle(VipiDesign.secondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("upgrade-character-intro-body")
                }
                .padding(.horizontal, 24)
            }
            .frame(maxWidth: 460)
            .frame(maxWidth: .infinity)

            Spacer(minLength: 24)

            VStack(spacing: 8) {
                PrimaryButton(
                    verbatimTitle: PersonalFloorLabel.customizeActionTitle(displayName: userDisplayName),
                    action: onCustomizeInMe
                )
                .accessibilityIdentifier("upgrade-character-customize")

                Button(action: onLooksGood) {
                    Text("Looks good")
                        .font(.body.weight(.medium))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .contentShape(Rectangle())
                }
                .accessibilityIdentifier("upgrade-character-looks-good")
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 24)
            .frame(maxWidth: 460)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(VipiDesign.canvas.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("upgrade-character-intro-sheet")
    }
}
