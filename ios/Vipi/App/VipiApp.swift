import SwiftUI
import UIKit
import VipiCore

/// Ownership: Application entry point owning root `AppState`, authentication,
/// deletion progress gating, and deep-link/invitation recovery.
/// Threading: `@MainActor` SwiftUI `App` lifecycle; authentication callbacks
/// run asynchronously on `AuthenticationManager`.
/// Security: Never logs credentials; cancels pending invitations when the signed-in
/// owner changes or account deletion becomes active.
@main struct VipiApp: App {
    @UIApplicationDelegateAdaptor(VipiAppDelegate.self) private var appDelegate
    @Environment(\.scenePhase) private var scenePhase
    @State private var state: AppState
    @State private var authentication: AuthenticationManager
    @State private var deletion: AccountDeletion

    private static var isRunningXCTest: Bool {
        #if DEBUG
        ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil
        #else
        false
        #endif
    }

    private static var hasDebugLaunchArg: Bool {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains(where: { $0.hasPrefix("-vipi-") })
        #else
        false
        #endif
    }

    init() {
        AudioBridgeBootstrap.installIfNeeded()
        let bootstrap = QualificationLaunch.prepareBootstrap()
        _state = State(initialValue: bootstrap.state)
        _authentication = State(initialValue: bootstrap.authentication)
        _deletion = State(initialValue: bootstrap.deletion)
        SessionKeepAlive.shared.bind(authentication: bootstrap.authentication)
        PushNotifications.shared.bind(authentication: bootstrap.authentication)
        if !Self.isRunningXCTest {
            HistoryBackupStore.sweepStagedBackupsOnLaunch()
            LegacyUpgradeCleanup.scheduleLaunchCleanup()
            ShareInboxStore.sweepExpiredShares()
            ShareInboxStore.sweepDocumentsInbox()
        }
        #if DEBUG
        if MainThreadHangWatchdog.shouldAutoStart {
            MainThreadHangWatchdog.shared.start()
        }
        #endif
    }

    private func recoverInvitation() {
        guard !deletion.active else { return }
        do {
            try state.invitations.restore()
            try state.invitations.importClip(owner: authentication.session?.userID)
            if let user = authentication.session?.userID { _ = try state.invitations.bind(to: user) }
        } catch ClipInvitationHandoff.ReadError.locked {
            if state.invitations.pending == nil {
                state.invitations.notice = String(localized: "Unlock your device and reopen the invitation.")
            }
        } catch {
            state.invitations.notice = String(localized: "Reopen your original invitation link to continue.")
        }
    }

    var body: some Scene {
        WindowGroup {
            let activeThemeId = state.spatialShell.meStore.activeThemeId
            let activeWallpaper = state.spatialShell.meStore.activeWallpaper
            let forcesDarkStatusBar = state.spatialShell.forcesDarkStatusBar
            let rootColorScheme: ColorScheme? = forcesDarkStatusBar ? .dark : state.appearance.scheme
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
                    VipiRootMirrorStage(state: state)
                        .transition(.opacity)
                }
            }
            .background(VipiPalette.color(.canvas, theme: activeThemeId).ignoresSafeArea())
            .background(
                RootWindowStatusBarStyleBridge(
                    targetStyle: forcesDarkStatusBar ? .dark : .unspecified
                )
            )
            .vipiRootCrossfade(value: rootScreen)
            .modifier(ConversationStreakClock())
            .task(id: state.onboardingDownloadPair) {
                if let pair = state.onboardingDownloadPair {
                    _ = NativePronunciationStore.shared.startCorePackDownload(
                        for: pair.target, allowCellular: state.allowCellularDownloads)
                    PronunciationPackStore.shared.prefetchBestEffort(
                        allowCellular: state.allowCellularDownloads)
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
            .environment(\.vipiThemeId, activeThemeId)
            .environment(\.vipiConversationWallpaper, activeWallpaper)
            .tint(VipiPalette.color(.action, theme: activeThemeId))
            .preferredColorScheme(rootColorScheme)
            .onChange(of: authentication.session?.userID, initial: true) { previous, value in
                SessionKeepAlive.shared.bind(authentication: authentication)
                PushNotifications.shared.bind(authentication: authentication)
                guard !QualificationLaunch.shouldIgnoreAuthSessionChange else { return }
                let accountSignedOut = previous != nil && value == nil && !authentication.pendingProtectedDataReload
                let accountSwitched = previous != nil && value != nil && previous != value
                state.handleAuthSessionTransition(
                    previous: previous, value: value,
                    pendingProtectedDataReload: authentication.pendingProtectedDataReload,
                    isInPlaceGuestClaim: authentication.consumeInPlaceGuestClaimFlag())
                if accountSignedOut || accountSwitched {
                    DecodedImageCache.shared.handleMemoryWarning()
                    HorizonRenderCache.shared.clearAllForAccountErasure()
                    if accountSignedOut {
                        SessionKeepAlive.shared.cancel()
                    }
                    state.pendingShare = nil
                    state.shareCoordinator.reset()
                    ShareRosterExporter.resetSyncCache()
                    ShareInboxStore.wipeAll()
                    ShareInboxStore.sweepDocumentsInbox()
                    ShareDirectDonations.deleteAllDonations()
                    StudioPhrasesStore.shared.clearForAccountSwitch()
                    state.spatialShell.resetForSignOutOrErasure()
                    ImmersionQuotaCoordinator.wipeAllActiveForErasure(trigger: .signOut)
                    Task { await GrammarEngine.shared.closeAll() }
                }
            }
            .onChange(of: scenePhase) { _, phase in
                if phase == .background {
                    #if DEBUG
                    MainThreadHangWatchdog.shared.stop()
                    #endif
                    SessionKeepAlive.shared.scheduleIfAuthenticated(authentication: authentication)
                } else if phase == .active {
                    #if DEBUG
                    if MainThreadHangWatchdog.shouldAutoStart {
                        MainThreadHangWatchdog.shared.start()
                    }
                    #endif
                    recoverInvitation()
                    let isSignedIn = state.isAuthenticated || state.guestMode
                    let isGuest = (state.guestMode && !state.isAuthenticated) || authentication.isGuest
                    state.drainNextPendingShare(
                        deletionActive: deletion.active,
                        isSignedIn: isSignedIn,
                        isGuest: isGuest
                    )
                    if !QualificationLaunch.shouldIgnoreAuthSessionChange,
                        !Self.hasDebugLaunchArg,
                        !Self.isRunningXCTest
                    {
                        Task { await authentication.refreshSessionIfNeeded() }
                    }
                }
            }
            .task { recoverInvitation() }
            .onReceive(
                NotificationCenter.default.publisher(for: UIApplication.protectedDataDidBecomeAvailableNotification)
            ) { _ in
                _ = deletion.reloadIfNeeded()
                if authentication.reloadSessionIfNeeded(),
                    !QualificationLaunch.shouldIgnoreAuthSessionChange,
                    !Self.hasDebugLaunchArg
                {
                    ConnectedChatRoot.recoverStaleInstallSessionIfNeeded(authentication: authentication)
                    deletion.reconcileStoreAfterInstallRecovery()
                }
                recoverInvitation()
            }
            .onReceive(
                NotificationCenter.default.publisher(for: UIApplication.didReceiveMemoryWarningNotification)
            ) { _ in
                NeuralSpeech.shared.clear()
                PronunciationDualHeadOnnx.shared.clear()
                PronunciationHeadCOnnx.shared.clear()
                NeuralVoiceStore.shared.handleMemoryWarning()
                NativePronunciationStore.shared.evictInMemoryBucketReaders()
                ConversationImmersion.evictActiveMemoryCaches()
                GroupsSession.evictActiveMemoryCaches()
                LocalSpeechPair.evictActiveMemoryCaches()
                TimelineDayDivider.handleMemoryWarning()
                IndicXlitNormalizer.evictActiveMemoryCaches()
                DecodedImageCache.shared.handleMemoryWarning()
                HorizonRenderCache.shared.handleMemoryWarning()
                Task {
                    await BergamotTranslationEngine.shared.evictAll()
                    await LocalPhotoVision.shared.handleMemoryWarning()
                    await ChatMediaDrawerThumbnailCache.shared.reset()
                    await GrammarEngine.shared.closeAll()
                }
            }
            .onOpenURL { url in
                let isSignedIn = state.isAuthenticated || state.guestMode
                let isGuest = (state.guestMode && !state.isAuthenticated) || authentication.isGuest
                if url.isFileURL {
                    Task {
                        _ = await state.handleIncomingFileURL(
                            url,
                            deletionActive: deletion.active,
                            isSignedIn: isSignedIn,
                            isGuest: isGuest
                        )
                    }
                    return
                }
                if state.acceptIncomingShareURL(
                    url,
                    deletionActive: deletion.active,
                    isSignedIn: isSignedIn,
                    isGuest: isGuest
                ) {
                    return
                }
                if deletion.active || !state.acceptInvitation(url, owner: authentication.session?.userID) {
                    Task { await authentication.complete(url) }
                } else {
                    PushNotifications.shared.clearInboxPresentation(clearDeliveredAndBadge: false)
                }
            }
            .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                if let url = activity.webpageURL, !deletion.active,
                    state.acceptInvitation(url, owner: authentication.session?.userID)
                {
                    PushNotifications.shared.clearInboxPresentation(clearDeliveredAndBadge: false)
                }
            }
            .onChange(of: deletion.active, initial: true) { previous, active in
                if active {
                    state.invitations.cancel()
                    state.invitationUsername = nil
                    state.pendingShare = nil
                    state.shareCoordinator.reset()
                    ShareRosterExporter.resetSyncCache()
                    ShareInboxStore.wipeAll()
                    ShareInboxStore.sweepDocumentsInbox()
                    ShareDirectDonations.deleteAllDonations()
                    state.spatialShell.resetForSignOutOrErasure(isAccountDeletion: true)
                    PushNotifications.shared.clearInboxPresentation()
                    Task { await GrammarEngine.shared.closeAll() }
                } else if previous {
                    state.resetForFreshStart()
                }
            }
            .onChange(of: state.guestMode) { _, isGuest in
                guard !state.isAuthenticated else { return }
                ShareRosterExporter.syncFromSession(
                    chat: nil,
                    groups: nil,
                    isAuthenticated: false,
                    isGuest: isGuest
                )
            }
            .modifier(ShareHostOverlayModifier(state: state, authentication: authentication))
            .qualificationWindowModifiers()
        }
    }
}

/// Coordinates the smooth `~0.25s` easeOut dissolve between the active chat tree and the
/// full-bleed Living Background Voice Mirror layer while isolating hit-testing and VoiceOver.
private struct VipiRootMirrorStage: View {
    let state: AppState
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let mirrorExpanded = ViewportVoiceMirrorController.shared.expandedMirrorHighlight != nil
        ZStack {
            QualificationLaunch.rootView(state: state)
                .allowsHitTesting(!mirrorExpanded)
                .accessibilityHidden(mirrorExpanded)
            ViewportVoiceMirrorHost()
        }
        .animation(
            reduceMotion ? VipiMotion.reducedFade : .easeOut(duration: 0.25),
            value: mirrorExpanded
        )
    }
}

/// Applies UIKit window interface style at the root `WindowGroup` while a full-screen
/// dark sanctuary or dusk/night sky is active, ensuring physical iPhones switch the
/// system status bar text to `.lightContent` even when the app uses Light / System-Light.
struct RootWindowStatusBarStyleBridge: UIViewRepresentable {
    let targetStyle: UIUserInterfaceStyle

    func makeUIView(context: Context) -> BridgeView {
        let view = BridgeView()
        view.isUserInteractionEnabled = false
        view.backgroundColor = .clear
        view.targetStyle = targetStyle
        return view
    }

    func updateUIView(_ uiView: BridgeView, context: Context) {
        uiView.targetStyle = targetStyle
        uiView.applyIfNeeded()
    }

    final class BridgeView: UIView {
        var targetStyle: UIUserInterfaceStyle = .unspecified

        override func didMoveToWindow() {
            super.didMoveToWindow()
            applyIfNeeded()
        }

        func applyIfNeeded() {
            guard let window else { return }
            if window.overrideUserInterfaceStyle != targetStyle {
                window.overrideUserInterfaceStyle = targetStyle
                window.rootViewController?.setNeedsStatusBarAppearanceUpdate()
            }
        }
    }
}
