import SwiftUI
import VipiCore

/// Ownership: Application entry point owning root `AppState`, authentication,
/// deletion progress gating, and deep-link/invitation recovery.
/// Threading: `@MainActor` SwiftUI `App` lifecycle; authentication callbacks
/// run asynchronously on `AuthenticationManager`.
/// Security: Never logs credentials; cancels pending invitations when the signed-in
/// owner changes or account deletion becomes active.
@main struct VipiApp: App {
    @UIApplicationDelegateAdaptor(VipiAppDelegate.self) private var appDelegate
    @State private var state: AppState
    @State private var authentication: AuthenticationManager
    @State private var deletion: AccountDeletion

    init() {
        let bootstrap = QualificationLaunch.prepareBootstrap()
        _state = State(initialValue: bootstrap.state)
        _authentication = State(initialValue: bootstrap.authentication)
        _deletion = State(initialValue: bootstrap.deletion)
    }

    private func recoverInvitation() {
        guard !deletion.active else { return }
        do {
            try state.invitations.restore()
            try state.invitations.importClip(owner: authentication.session?.userID)
            if let user = authentication.session?.userID { _ = try state.invitations.bind(to: user) }
        } catch {
            state.invitations.notice = String(localized: "Reopen your original invitation link to continue.")
        }
    }

    var body: some Scene {
        WindowGroup {
            let rootScreen = NavigationMotionMath.rootScreen(
                deletionActive: deletion.active,
                isAuthenticated: state.isAuthenticated,
                guestMode: state.guestMode
            )
            ZStack {
                if deletion.active {
                    AccountDeletionProgressView()
                        .transition(.opacity)
                } else {
                    QualificationLaunch.rootView(state: state)
                        .transition(.opacity)
                }
            }
            .background(VipiDesign.canvas.ignoresSafeArea())
            .vipiRootCrossfade(value: rootScreen)
            .modifier(ConversationStreakClock())
            .task(id: state.onboardingDownloadPair) {
                if let pair = state.onboardingDownloadPair {
                    await state.onboardingLanguagePreparation.downloadSelectedPair(pair)
                }
            }
            .background {
                let preparation = state.onboardingLanguagePreparation
                if let request = preparation.request {
                    LanguagePreparationTask(request: request, preparation: preparation).id(request.id)
                }
            }
            .environment(state)
            .environment(authentication)
            .environment(deletion)
            .tint(VipiDesign.highlight)
            .preferredColorScheme(state.appearance.scheme)
            .onChange(of: authentication.session?.userID, initial: true) { previous, value in
                guard !QualificationLaunch.shouldIgnoreAuthSessionChange else { return }
                if let current = state.invitations.pending, let owner = current.owner, owner != value,
                    previous != nil || value != nil
                {
                    state.invitations.cancel()
                }
                if let value { _ = try? state.invitations.bind(to: value) }
                state.isAuthenticated = value != nil
            }
            .task { recoverInvitation() }
            .onReceive(
                NotificationCenter.default.publisher(for: UIApplication.protectedDataDidBecomeAvailableNotification)
            ) { _ in
                recoverInvitation()
            }
            .onReceive(
                NotificationCenter.default.publisher(for: UIApplication.didReceiveMemoryWarningNotification)
            ) { _ in
                NeuralSpeech.shared.clear()
                Task { await LocalPhotoVision.shared.handleMemoryWarning() }
            }
            .onOpenURL { url in
                if deletion.active || !state.acceptInvitation(url, owner: authentication.session?.userID) {
                    Task { await authentication.complete(url) }
                } else {
                    PushNotifications.shared.clearInboxPresentation()
                }
            }
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                if let url = activity.webpageURL, !deletion.active,
                    state.acceptInvitation(url, owner: authentication.session?.userID)
                {
                    PushNotifications.shared.clearInboxPresentation()
                }
            }
            .onChange(of: deletion.active, initial: true) { _, active in
                if active {
                    state.invitations.cancel()
                    state.invitationUsername = nil
                    PushNotifications.shared.clearInboxPresentation()
                }
            }
            .qualificationWindowModifiers()
        }
    }
}
