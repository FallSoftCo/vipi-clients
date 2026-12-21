#if DEBUG
import SwiftUI
import VipiCore

/// Ownership: DebugQualification entry-point dispatcher keeping `VipiApp` free of
/// qualification harnesses, launch flags, and proof overlays.
/// Threading: All bootstrap and SwiftUI view selection run on `@MainActor`.
/// Security: Release builds compile only the `#else` production branch, guaranteeing
/// zero qualification harnesses, launch arguments, or debug overlays reach customers.
@MainActor enum QualificationLaunch {
    struct Bootstrap {
        let state: AppState
        let authentication: AuthenticationManager
        let deletion: AccountDeletion
    }

    static func prepareBootstrap() -> Bootstrap {
        LiveImmersionQualification.installHooks()
        let arguments = ProcessInfo.processInfo.arguments
        precondition(
            !(arguments.contains("-vipi-deletion-root-qa") && arguments.contains("-vipi-first-month-root-qa")),
            "One owned root qualification at a time")
        ConnectedDeletionUIQualification.prepareIfRequested()
        FirstMonthRootQualification.prepareIfRequested()

        let state: AppState
        if arguments.contains("-vipi-timeline-qa"), arguments.contains("-vipi-funding-qa") {
            state = AppState(translationServices: TimelineQualificationView.fundingServices)
        } else if let services = FirstMonthRootQualification.current?.fullTranslationServices {
            state = AppState(translationServices: services)
        } else {
            state = AppState()
        }

        let authentication = AuthenticationManager()
        if ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil,
            !arguments.contains(where: { $0.hasPrefix("-vipi-") })
        {
            ConnectedChatRoot.recoverStaleInstallSessionIfNeeded(authentication: authentication)
        }
        FirstMonthRootQualification.current?.bind(authentication)

        let deletion: AccountDeletion
        if let qualification = ConnectedDeletionUIQualification.current {
            do {
                deletion = try qualification.makeDeletion(authentication)
            } catch {
                preconditionFailure("Preserve unknown QA identity/deletion/audio state before qualification")
            }
        } else {
            deletion = AccountDeletion(authentication: authentication)
        }

        PersistenceProbe.startIfRequested()
        return Bootstrap(state: state, authentication: authentication, deletion: deletion)
    }

    static var shouldIgnoreAuthSessionChange: Bool {
        let arguments = ProcessInfo.processInfo.arguments
        return arguments.contains("-vipi-preview-home") || arguments.contains("-vipi-welcome")
    }

    @ViewBuilder static func rootView(state: AppState) -> some View {
        let arguments = ProcessInfo.processInfo.arguments
        if KeychainStore.isMediaQualification, arguments.contains("-vipi-received-photo-qa") {
            ReceivedPhotoQualification()
        } else if arguments.contains("-vipi-real-visible-read-qa"),
            Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa"
        {
            NativeReadQualificationView()
        } else if arguments.contains("-vipi-reauth-qa") {
            ReauthenticationQualificationView()
        } else if arguments.contains("-vipi-surfaces-qa") {
            SurfacesQualificationView()
        } else if arguments.contains("-vipi-timeline-qa") {
            TimelineQualificationView()
        } else if arguments.contains("-vipi-home-preview-display-qa"),
            Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa"
        {
            HomePreviewDisplayQualificationView()
        } else if arguments.contains("-vipi-reading-status-ui-qa") {
            ReadingStatusUIQualificationView()
        } else if arguments.contains("-vipi-translation-matrix") {
            TranslationQualification()
        } else {
            standardRootView(state: state)
        }
    }

    @ViewBuilder private static func standardRootView(state: AppState) -> some View {
        let rootScreen = NavigationMotionMath.rootScreen(
            deletionActive: false,
            isAuthenticated: state.isAuthenticated,
            guestMode: state.guestMode
        )
        ZStack {
            if state.isAuthenticated {
                if ProcessInfo.processInfo.arguments.contains("-vipi-preview-home") {
                    HomeView()
                        .transition(.opacity)
                } else {
                    ConnectedChatRoot(
                        qualification: ConnectedDeletionUIQualification.current?.connection
                            ?? FirstMonthRootQualification.current?.connection
                    )
                    .transition(.opacity)
                }
            } else if state.guestMode {
                HomeView()
                    .transition(.opacity)
            } else {
                OnboardingView()
                    .transition(.opacity)
            }
        }
        .vipiRootCrossfade(value: rootScreen)
    }
}

extension View {
    func qualificationWindowModifiers() -> some View {
        let arguments = ProcessInfo.processInfo.arguments
        let constrainedWidth: CGFloat? =
            FirstMonthRootQualification.current != nil && arguments.contains("-vipi-compact-header-window-qa")
            ? 375 : (arguments.contains("-vipi-streaks-compact-qa") ? 320 : nil)
        return frame(width: constrainedWidth)
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if let qualification = FirstMonthRootQualification.current {
                    if qualification.pendingPairEnabled {
                        Button {
                            qualification.releasePendingPair()
                        } label: {
                            Text("Release owned old-pair provider results")
                                .foregroundStyle(VipiDesign.highlight).frame(minHeight: 44).contentShape(Rectangle())
                        }
                        .accessibilityIdentifier("pending-pair-release")
                        .disabled(qualification.pendingPairReleased)
                    }
                    TimelineView(.periodic(from: .now, by: 0.5)) { _ in
                        Color.clear.frame(height: 1).accessibilityElement(children: .ignore)
                            .accessibilityLabel("Local journey evidence")
                            .accessibilityIdentifier("first-month-root-qa-proof|" + qualification.proof)
                    }
                } else if FirstMonthRootQualification.cleaned {
                    Text("Owned first-month fixture removed").accessibilityIdentifier("first-month-root-cleaned")
                } else if let qualification = ConnectedDeletionUIQualification.current {
                    TimelineView(.periodic(from: .now, by: 0.5)) { _ in
                        Text(qualification.proof).font(.caption2).lineLimit(1)
                            .accessibilityIdentifier("deletion-root-qa-proof")
                    }
                }
            }
    }
}
#else
import SwiftUI
import VipiCore

@MainActor enum QualificationLaunch {
    struct Bootstrap {
        let state: AppState
        let authentication: AuthenticationManager
        let deletion: AccountDeletion
    }

    static func prepareBootstrap() -> Bootstrap {
        let state = AppState()
        let authentication = AuthenticationManager()
        ConnectedChatRoot.recoverStaleInstallSessionIfNeeded(authentication: authentication)
        let deletion = AccountDeletion(authentication: authentication)
        return Bootstrap(state: state, authentication: authentication, deletion: deletion)
    }

    @inline(__always) static var shouldIgnoreAuthSessionChange: Bool { false }

    @ViewBuilder static func rootView(state: AppState) -> some View {
        let rootScreen = NavigationMotionMath.rootScreen(
            deletionActive: false,
            isAuthenticated: state.isAuthenticated,
            guestMode: state.guestMode
        )
        ZStack {
            if state.isAuthenticated {
                ConnectedChatRoot()
                    .transition(.opacity)
            } else if state.guestMode {
                HomeView()
                    .transition(.opacity)
            } else {
                OnboardingView()
                    .transition(.opacity)
            }
        }
        .vipiRootCrossfade(value: rootScreen)
    }
}

extension View {
    @inline(__always) func qualificationWindowModifiers() -> Self { self }
}
#endif
