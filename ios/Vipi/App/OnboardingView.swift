import SwiftUI
import UIKit
import VipiCore

enum MamboOnboardingCopy {
    static let homeURL = "https://mambovipi.app"
    static var shareMessage: String {
        String(localized: "Try Vipi—learn a language in the chats you already have.") + "\n" + homeURL
    }
}

private enum MamboPage: Int, CaseIterable {
    case greeting, demo, notifications
}

/// Ephemeral copy of preferences used while replaying the 3-screen onboarding tour from Settings
/// so replay never mutates auth, onboarding progress, languages, downloads, or notification settings.
struct TourVipiReplayState: Equatable {
    var knownLanguage: String
    var targetLanguage: String
    var allowCellularDownloads: Bool
    var notificationPreviews: Bool

    mutating func selectKnownLanguage(_ value: String) {
        guard VipiLanguage.initial.contains(where: { $0.id == value }) else { return }
        if value == targetLanguage { targetLanguage = value == "es" ? "en" : "es" }
        knownLanguage = value
    }
}

/// Focused 3-page onboarding: dedicated "Mambo Vipi" greeting, consolidated interactive
/// chat demo with language pair selection, and notifications-only opt-in.
struct OnboardingView: View {
    static var pageCount: Int { MamboPage.allCases.count }

    var isReplay = false
    var chat: ChatSession? = nil
    var onCloseReplay: (() -> Void)? = nil
    var onReplayDeveloperChat: (() -> Void)? = nil
    var initialPageIndex: Int = 0

    @Environment(AppState.self) private var state
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL
    @State private var page = MamboPage.greeting.rawValue
    @State private var previewMode: ImmersionMode = .fullMessages
    @State private var accountSheet = false
    @State private var slideDirection: StepSlideDirection = .forward
    @State private var replayState: TourVipiReplayState?
    @State private var previewReading = ChatReadingState()

    init(
        isReplay: Bool = false,
        chat: ChatSession? = nil,
        onCloseReplay: (() -> Void)? = nil,
        onReplayDeveloperChat: (() -> Void)? = nil,
        initialPageIndex: Int = 0
    ) {
        self.isReplay = isReplay
        self.chat = chat
        self.onCloseReplay = onCloseReplay
        self.onReplayDeveloperChat = onReplayDeveloperChat
        self.initialPageIndex = initialPageIndex
        let clamped = min(max(0, initialPageIndex), MamboPage.allCases.count - 1)
        _page = State(initialValue: clamped)
    }

    private var activeKnownLanguage: String {
        isReplay ? (replayState?.knownLanguage ?? state.knownLanguage) : state.knownLanguage
    }
    private var activeTargetLanguage: String {
        isReplay ? (replayState?.targetLanguage ?? state.targetLanguage) : state.targetLanguage
    }
    private var pair: TranslationPair { .init(source: activeKnownLanguage, target: activeTargetLanguage) }
    private var current: MamboPage { MamboPage(rawValue: page) ?? .greeting }
    private var sceneMode: ImmersionMode {
        current == .demo && previewMode == .fullMessages ? .fullMessages : .incremental
    }
    private var hasPendingInvitation: Bool {
        !isReplay && (state.invitationUsername != nil || state.invitations.pending != nil)
    }
    private var resolvedInviterName: String? {
        InvitationContinuation.sanitizeInviterName(state.invitations.pending?.inviterName)
            ?? InvitationContinuation.sanitizeInviterName(state.invitationUsername)
    }

    static let defaultTagline = "Fluency with friends."

    static func invitePrimaryButtonTitle(inviterName: String?) -> String {
        if let name = InvitationContinuation.sanitizeInviterName(inviterName) {
            return String(localized: "Join to chat with \(name)")
        }
        return String(localized: "Join to chat")
    }

    static func inviteGreetingMessage(
        pending: InvitationContinuation?,
        username: String?,
        inviterName: String?
    ) -> String {
        let cleanName = InvitationContinuation.sanitizeInviterName(inviterName)
        let cleanHandle = username?.trimmingCharacters(in: .whitespacesAndNewlines)
        if pending?.kind == .group {
            if let cleanName {
                return String(localized: "\(cleanName) invited you to a group. Sign in to review it before joining.")
            }
            return String(localized: "Your group invite is ready. Sign in to review it before joining.")
        }
        if let cleanName {
            return String(localized: "\(cleanName) invited you to chat privately on Vipi.")
        }
        if let cleanHandle, !cleanHandle.isEmpty {
            return String(localized: "@\(cleanHandle) invited you to chat privately on Vipi.")
        }
        return String(localized: "Your invite is ready. Start chatting privately with end-to-end encryption.")
    }

    static func shouldAdvanceOnAccountSheetSkip(pageRawValue: Int) -> Bool {
        MamboPage(rawValue: pageRawValue) == .greeting
    }

    static func shouldClearPendingDeveloperChatOnAccountSheetDismiss(signedInUserID: String?) -> Bool {
        signedInUserID == nil
    }

    static func pendingInvitationCopy(for pending: InvitationContinuation?) -> String {
        if pending?.kind == .group {
            return String(
                localized:
                    "Your group invitation is ready. Sign in to review the group before joining; an admin may need to approve your request."
            )
        }
        return String(localized: "Your invitation is ready. Start chatting privately with end-to-end encryption.")
    }

    static func isCompactHeight(_ containerHeight: CGFloat) -> Bool {
        containerHeight > 0 && containerHeight < 640
    }

    var body: some View {
        let suppressFishCanvas = !isReplay || current == .greeting || current == .demo
        ZStack {
            ConversationWallpaperBackdropView(
                mode: sceneMode,
                motionEnabled: state.animateConversationBackground,
                calmWatermark: true,
                plainBackground: suppressFishCanvas
            )
            .ignoresSafeArea()
            .accessibilityIdentifier("mambo-background")
            VStack(spacing: 0) {
                header
                ZStack {
                    Group {
                        switch current {
                        case .greeting: greetingPage
                        case .demo: demoPage
                        case .notifications: notificationsPage
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .id(current)
                    .vipiStepSlideTransition(direction: slideDirection)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .clipped()
            }
        }
        .onAppear {
            if isReplay {
                if replayState == nil {
                    replayState = TourVipiReplayState(
                        knownLanguage: state.knownLanguage,
                        targetLanguage: state.targetLanguage,
                        allowCellularDownloads: state.allowCellularDownloads,
                        notificationPreviews: state.pendingNotificationPreviews ?? true
                    )
                }
            } else {
                state.markFreshOnboardingVisited()
            }
        }
        .onChange(of: page) { _, _ in previewReading.cancelInteractions() }
        .onChange(of: previewMode) { _, _ in previewReading.cancelInteractions() }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active { previewReading.cancelInteractions() }
        }
        .onDisappear { previewReading.cancelInteractions() }
        .onChange(of: state.invitations.pending?.id, initial: true) { _, invite in
            if !isReplay && invite != nil {
                let target = MamboPage.greeting.rawValue
                slideDirection = NavigationMotionMath.stepDirection(from: page, to: target)
                withVipiAnimation(VipiMotion.gentle, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    page = target
                }
            }
        }
        .sheet(
            isPresented: $accountSheet,
            onDismiss: {
                if Self.shouldClearPendingDeveloperChatOnAccountSheetDismiss(
                    signedInUserID: authentication.session?.userID)
                {
                    state.pendingDeveloperChat = false
                }
            }
        ) {
            OnboardingAccountSheet(continueWithoutAccount: {
                state.pendingDeveloperChat = false
                if Self.shouldAdvanceOnAccountSheetSkip(pageRawValue: page) {
                    accountSheet = false
                    advance()
                } else {
                    state.continueWithoutAccount()
                }
            })
        }
    }

    private var header: some View {
        HStack(spacing: 10) {
            if current != .greeting {
                Button {
                    goBack()
                } label: {
                    Image(systemName: "chevron.backward").font(.body.weight(.semibold))
                        .frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Back")
                .accessibilityIdentifier("mambo-back")
                .transition(.opacity)
                VipiMark(size: 40, accessibleName: "Vipi")
                    .transition(.opacity)
            }
            Spacer(minLength: 8)
            Text("\(page + 1) of \(MamboPage.allCases.count)")
                .font(.footnote.weight(.medium)).foregroundStyle(VipiDesign.secondary)
                .monospacedDigit()
                .contentTransition(.numericText(value: Double(page + 1)))
                .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: page)
                .accessibilityLabel("Step \(page + 1) of \(MamboPage.allCases.count)")
                .accessibilityIdentifier("mambo-step")
            if isReplay {
                Button {
                    onCloseReplay?()
                } label: {
                    Image(systemName: "xmark")
                        .font(.body.weight(.semibold))
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Close")
                .accessibilityIdentifier("mambo-tour-close")
            }
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: current != .greeting)
        .padding(.horizontal, 20).padding(.top, 8).frame(minHeight: 52)
    }

    private var showsGuestFailureError: Bool {
        guard !isReplay, authentication.errorMessage != nil else { return false }
        if case .failed = authentication.guestFlowState { return true }
        return false
    }

    private var greetingPage: some View {
        GeometryReader { proxy in
            let compact = Self.isCompactHeight(proxy.size.height)
            ScrollView {
                VStack(spacing: compact ? 16 : 24) {
                    Spacer(minLength: compact ? 4 : 20)

                    MamboGreetingIllustration(compact: compact, reduceMotion: reduceMotion)

                    VStack(spacing: compact ? 8 : 12) {
                        VipiWordmarkGreeting(
                            text: "Mambo Vipi",
                            fontSize: (compact && !typeSize.isAccessibilitySize) ? 34 : 42,
                            showFlourish: true
                        )
                        .accessibilityAddTraits(.isHeader)
                        .accessibilityIdentifier("mambo-name-title")

                        Text("Swahili for “What’s up?”")
                            .font(compact ? .subheadline.weight(.semibold) : .title3.weight(.semibold))
                            .foregroundStyle(VipiDesign.highlight)
                            .multilineTextAlignment(.center)
                            .accessibilityIdentifier("mambo-eyebrow")

                        VipiBrandText(
                            verbatim: greetingSubtitle,
                            font: compact ? .subheadline : .body,
                            baseFontSize: compact ? 15 : 17,
                            foregroundColor: VipiDesign.secondary,
                            lineSpacing: compact ? 2 : 4,
                            alignment: .center
                        )
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: 420)
                    }

                    if !isReplay, let notice = state.invitations.notice {
                        Text(notice)
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.secondary)
                            .multilineTextAlignment(.center)
                            .vipiValidationErrorTransition()
                    }

                    if !isReplay, case .awaitingInviter = authentication.guestFlowState {
                        GuestAwaitingInviterCard(
                            busy: authentication.busy,
                            onCheckAgain: {
                                Task {
                                    _ = await authentication.startGuestSession(
                                        pendingInvitation: state.invitations.pending,
                                        invitationUsername: state.invitationUsername
                                    )
                                }
                            },
                            onSignIn: { openAccountSheet() },
                            onDismiss: { authentication.clearGuestFlowState() }
                        )
                    } else if !isReplay, case .inviteUnavailable = authentication.guestFlowState {
                        GuestInviteUnavailableCard(
                            busy: authentication.busy,
                            onTryDeveloper: {
                                Task {
                                    state.invitations.cancel()
                                    state.invitationUsername = nil
                                    _ = await authentication.startGuestSession(
                                        pendingInvitation: nil,
                                        invitationUsername: nil,
                                        forceOrganic: true
                                    )
                                }
                            },
                            onSignIn: { openAccountSheet() },
                            onDismiss: { authentication.clearGuestFlowState() }
                        )
                    }

                    Spacer(minLength: compact ? 8 : 28)

                    greetingActions
                }
                .padding(.horizontal, 24)
                .padding(.top, compact ? 4 : 12)
                .padding(.bottom, compact ? 16 : 24)
                .frame(minHeight: proxy.size.height)
                .frame(maxWidth: 520)
                .frame(maxWidth: .infinity)
            }
            .scrollBounceBehavior(.basedOnSize)
        }
    }

    private var greetingSubtitle: String {
        if hasPendingInvitation {
            return Self.inviteGreetingMessage(
                pending: state.invitations.pending,
                username: state.invitationUsername,
                inviterName: state.invitations.pending?.inviterName
            )
        }
        return String(localized: "Fluency with friends.")
    }

    @ViewBuilder private var greetingActions: some View {
        if !isReplay, case .awaitingInviter = authentication.guestFlowState {
            EmptyView()
        } else if !isReplay, case .inviteUnavailable = authentication.guestFlowState {
            EmptyView()
        } else {
            VStack(spacing: 8) {
                if showsGuestFailureError, let guestError = authentication.errorMessage {
                    Text(guestError)
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.destructiveText)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("mambo-guest-error")
                }

                if hasPendingInvitation {
                    if state.invitations.pending?.kind == .group {
                        PrimaryButton(title: "Sign in") { openAccountSheet() }
                            .accessibilityIdentifier("mambo-invitation-sign-in")
                    } else {
                        PrimaryButton(
                            verbatimTitle: Self.invitePrimaryButtonTitle(inviterName: resolvedInviterName),
                            busy: authentication.busy
                        ) {
                            state.markFreshOnboardingVisited()
                            Task {
                                _ = await authentication.startGuestSession(
                                    pendingInvitation: state.invitations.pending,
                                    invitationUsername: state.invitationUsername
                                )
                            }
                        }
                        .accessibilityIdentifier("mambo-invitation-try-now")
                        quietSignInButton(identifier: "mambo-invitation-sign-in")
                    }
                } else {
                    PrimaryButton(title: "Continue") { advance() }
                        .accessibilityIdentifier("mambo-continue")
                    if !isReplay && authentication.session?.userID == nil {
                        quietSignInButton(identifier: "mambo-sign-in")
                    }
                }
            }
        }
    }

    private func quietSignInButton(identifier: String) -> some View {
        Button {
            openAccountSheet()
        } label: {
            Text("Sign in")
                .font(.subheadline.weight(.medium))
                .foregroundStyle(VipiDesign.secondary)
                .frame(maxWidth: .infinity, minHeight: 44)
                .contentShape(Rectangle())
        }
        .accessibilityIdentifier(identifier)
    }

    private func openAccountSheet() {
        if !isReplay {
            state.markFreshOnboardingVisited()
        }
        accountSheet = true
    }

    private var demoPage: some View {
        chatPage {
            onboardingCopy(
                "Chat in any language",
                nil,
                titleIdentifier: "mambo-preview-title"
            )
            BundledImmersionPreview(
                pair: pair,
                mode: previewMode,
                reading: previewReading,
                minimalOnboarding: true
            )
            .id(previewMode)
            Text("Hold anywhere to peek · Tap to hear")
                .font(.subheadline.weight(.medium))
                .foregroundStyle(VipiDesign.secondary)
                .frame(maxWidth: .infinity, alignment: .center)
                .padding(.top, 4)
                .accessibilityIdentifier("mambo-minimal-gesture-cue")
        } footer: {
            PrimaryButton(title: "Continue") {
                beginLanguageDownload()
                advance()
            }
            .accessibilityIdentifier("mambo-continue")
        }
        .background { ChatReadingGestureSurface(reading: previewReading) }
    }

    private func ensureReplayState() {
        if replayState == nil {
            replayState = TourVipiReplayState(
                knownLanguage: state.knownLanguage,
                targetLanguage: state.targetLanguage,
                allowCellularDownloads: state.allowCellularDownloads,
                notificationPreviews: state.pendingNotificationPreviews ?? true
            )
        }
    }

    private func beginLanguageDownload() {
        guard !isReplay else { return }
        if state.onboardingDownloadPair != pair { state.onboardingDownloadPair = pair }
        _ = NativePronunciationStore.shared.startCorePackDownload(
            for: pair.target, allowCellular: state.allowCellularDownloads)
    }

    private var showNotificationPreviews: Bool {
        if isReplay {
            return replayState?.notificationPreviews ?? (state.pendingNotificationPreviews ?? true)
        }
        return state.pendingNotificationPreviews ?? true
    }

    private func finishNotifications(skipped: Bool = false) {
        if isReplay {
            onCloseReplay?()
            return
        }
        PushNotifications.shared.notice = nil
        if skipped {
            NotificationPromptCoordinator.shared.dismiss(.emptyInbox)
        }
        state.pendingNotificationPreviews = showNotificationPreviews
        start()
    }

    private var notificationPreviewToggle: some View {
        let previewsEnabled = showNotificationPreviews
        return Toggle(
            isOn: Binding(
                get: { showNotificationPreviews },
                set: { value in
                    withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.2)) {
                        if isReplay {
                            ensureReplayState()
                            replayState?.notificationPreviews = value
                        } else {
                            state.pendingNotificationPreviews = value
                        }
                    }
                })
        ) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Show sender and message")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(VipiDesign.ink)
                Text(
                    previewsEnabled
                        ? String(localized: "Shows who wrote and a message preview on alerts.")
                        : String(localized: "Hides sender and message text for private alerts.")
                )
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            }
        }
        .tint(VipiDesign.highlight)
        .padding(16)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
        .overlay {
            RoundedRectangle(cornerRadius: 16)
                .strokeBorder(VipiDesign.secondary.opacity(0.16), lineWidth: 1)
        }
        .accessibilityIdentifier("mambo-notification-previews")
    }

    @ViewBuilder private var notificationsActionFooter: some View {
        let notifications = PushNotifications.shared
        if isReplay {
            PrimaryButton(title: "Done") { onCloseReplay?() }
                .accessibilityIdentifier("mambo-tour-done")
        } else if notifications.canShowAlerts {
            PrimaryButton(title: "Start using Vipi") { finishNotifications() }
                .accessibilityIdentifier("mambo-start")
        } else if notifications.authorization == .denied {
            PrimaryButton(title: "Notification settings") {
                state.pendingNotificationPreviews = showNotificationPreviews
                openNotificationSettings(using: openURL)
            }
            .accessibilityIdentifier("mambo-notification-settings")
            Button {
                finishNotifications(skipped: true)
            } label: {
                Text("Not now")
                    .font(.body.weight(.medium)).foregroundStyle(VipiDesign.secondary)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .contentShape(Rectangle())
            }
            .accessibilityIdentifier("mambo-start")
        } else {
            Button {
                state.pendingNotificationPreviews = showNotificationPreviews
                Task {
                    await notifications.enable()
                    if notifications.canShowAlerts { finishNotifications() }
                }
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: "bell.badge").font(.body.weight(.semibold))
                    Text("Turn on notifications").font(.body.weight(.semibold))
                }
                .foregroundStyle(VipiDesign.onHighlight)
                .frame(maxWidth: .infinity, minHeight: 54).contentShape(Rectangle())
                .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 16))
            }
            .buttonStyle(VipiPressStyle(scale: NavigationMotionMath.primaryPressScale))
            .disabled(notifications.busy)
            .accessibilityIdentifier("mambo-enable-notifications")
            Button {
                finishNotifications(skipped: true)
            } label: {
                Text("Not now")
                    .font(.body.weight(.medium)).foregroundStyle(VipiDesign.secondary)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .contentShape(Rectangle())
            }
            .accessibilityIdentifier("mambo-start")
        }
    }

    private var notificationsPage: some View {
        let notifications = PushNotifications.shared
        let previewsEnabled = showNotificationPreviews
        return pinnedFullPage {
            onboardingCopy(
                "Know when friends reply",
                "Alerts arrive even when Vipi is closed.",
                titleIdentifier: "mambo-notifications-title")
            VStack(alignment: .leading, spacing: 8) {
                Text("Example notification")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                HStack(spacing: 14) {
                    VipiMark(size: 40, accessibleName: "Vipi")
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(alignment: .firstTextBaseline) {
                            if previewsEnabled {
                                Text(verbatim: "Maya")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(VipiDesign.ink)
                            } else {
                                VipiBrandText(
                                    verbatim: "Vipi",
                                    font: .subheadline.weight(.semibold),
                                    baseFontSize: 15,
                                    foregroundColor: VipiDesign.ink
                                )
                            }
                            Spacer(minLength: 8)
                            Text("now")
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                        Text(
                            previewsEnabled
                                ? String(localized: "Coffee at six?")
                                : String(localized: "You have a new message.")
                        )
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                    }
                }
                .padding(16)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18))
                .overlay {
                    RoundedRectangle(cornerRadius: 18)
                        .strokeBorder(VipiDesign.secondary.opacity(0.18), lineWidth: 1)
                }
                .animation(reduceMotion ? nil : .easeInOut(duration: 0.2), value: previewsEnabled)
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier("mambo-notification-preview")
            }
            notificationPreviewToggle
            if !isReplay {
                if notifications.canShowAlerts {
                    Label("Notifications are on", systemImage: "checkmark.circle")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(VipiDesign.highlight)
                        .accessibilityIdentifier("mambo-notifications-enabled")
                } else if let notice = notifications.notice {
                    Text(notice)
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .vipiValidationErrorTransition()
                }
            }
            Text("Change anytime in Settings · End-to-end encrypted.")
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
        } footer: {
            VStack(spacing: 8) {
                notificationsActionFooter
            }
        }
        .task { if !isReplay { await notifications.refresh() } }
        .onChange(of: scenePhase) { _, phase in
            if !isReplay && phase == .active { Task { await notifications.refresh() } }
        }
        .onDisappear { if !isReplay { notifications.notice = nil } }
        .vipiValidationErrorAnimation(
            hasError: !isReplay && notifications.notice != nil,
            value: isReplay ? nil : notifications.notice
        )
        .vipiValidationErrorFeedback(trigger: isReplay ? nil : notifications.notice) { $0 != nil }
    }

    private func start() {
        if isReplay {
            onCloseReplay?()
            return
        }
        state.markFreshOnboardingVisited()
        if authentication.session?.userID != nil { state.onboarding = .account } else { accountSheet = true }
    }

    private func advance() {
        guard page + 1 < MamboPage.allCases.count else {
            start()
            return
        }
        let nextPage = page + 1
        slideDirection = NavigationMotionMath.stepDirection(from: page, to: nextPage)
        withVipiAnimation(VipiMotion.gentle, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
            page = nextPage
        }
    }

    private func goBack() {
        guard page > 0 else { return }
        let previousPage = page - 1
        slideDirection = NavigationMotionMath.stepDirection(from: page, to: previousPage)
        withVipiAnimation(VipiMotion.gentle, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
            page = previousPage
        }
    }

    private func pinnedFullPage<Content: View, Footer: View>(
        @ViewBuilder content: @escaping () -> Content,
        @ViewBuilder footer: @escaping () -> Footer
    ) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) { content() }
                .padding(.horizontal, 24).padding(.top, 12).padding(.bottom, 20)
                .frame(maxWidth: 560).frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .scrollDismissesKeyboard(.interactively)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            pinnedFooter(maxWidth: 560, horizontalPadding: 24, content: footer)
        }
    }

    /// Chat examples share the production timeline's 18pt gutters and 644pt
    /// reading width so their bubbles align with real conversations.
    private func chatPage<Content: View, Footer: View>(
        @ViewBuilder content: @escaping () -> Content,
        @ViewBuilder footer: @escaping () -> Footer
    ) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) { content() }
                .padding(.horizontal, 18).padding(.top, 8).padding(.bottom, 20)
                .frame(maxWidth: 644).frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .scrollDismissesKeyboard(.interactively)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            pinnedFooter(maxWidth: 644, horizontalPadding: 18, content: footer)
        }
    }

    private func pinnedFooter<Footer: View>(
        maxWidth: CGFloat,
        horizontalPadding: CGFloat,
        @ViewBuilder content: () -> Footer
    ) -> some View {
        content()
            .padding(.horizontal, horizontalPadding)
            .padding(.top, 14)
            .padding(.bottom, 16)
            .frame(maxWidth: maxWidth)
            .frame(maxWidth: .infinity)
            .background {
                VipiDesign.canvas
                    .ignoresSafeArea(edges: .bottom)
                    .overlay(alignment: .top) {
                        LinearGradient(
                            colors: [VipiDesign.canvas.opacity(0), VipiDesign.canvas],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .frame(height: 24)
                        .offset(y: -24)
                    }
                    .allowsHitTesting(false)
            }
    }

    private func onboardingCopy(
        _ title: LocalizedStringKey,
        _ detail: LocalizedStringKey?,
        titleIdentifier: String
    ) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title)
                .font(.largeTitle.weight(.bold))
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader)
                .accessibilityIdentifier(titleIdentifier)
            if let detail {
                VipiBrandText(
                    detail,
                    font: .body,
                    baseFontSize: 17,
                    foregroundColor: VipiDesign.secondary,
                    lineSpacing: 3
                )
                .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

/// Warm sunlit watercolor medallion anchoring the dedicated "Mambo Vipi" greeting page.
private struct MamboGreetingIllustration: View {
    let compact: Bool
    let reduceMotion: Bool
    @State private var gentleFloat = false

    var body: some View {
        let outerSize: CGFloat = compact ? 168 : 228
        let middleSize: CGFloat = compact ? 126 : 168
        let markSize: CGFloat = compact ? 84 : 112

        ZStack {
            Circle()
                .fill(
                    RadialGradient(
                        colors: [
                            VipiDesign.highlight.opacity(0.22),
                            VipiDesign.outgoingBubble.opacity(0.36),
                            VipiDesign.canvas.opacity(0)
                        ],
                        center: .center,
                        startRadius: 16,
                        endRadius: outerSize * 0.52
                    )
                )
                .frame(width: outerSize, height: outerSize)

            Circle()
                .strokeBorder(VipiDesign.highlight.opacity(0.20), lineWidth: 1.5)
                .frame(width: middleSize, height: middleSize)

            Image(systemName: "bubble.left.fill")
                .font(.system(size: compact ? 22 : 28))
                .foregroundStyle(VipiDesign.highlight.opacity(0.28))
                .offset(x: compact ? -56 : -76, y: (compact ? -30 : -44) + (gentleFloat ? -4 : 2))

            Image(systemName: "bubble.right.fill")
                .font(.system(size: compact ? 18 : 24))
                .foregroundStyle(VipiDesign.accent.opacity(0.30))
                .offset(x: compact ? 58 : 78, y: (compact ? 26 : 38) + (gentleFloat ? 4 : -2))

            Circle()
                .fill(VipiDesign.surface.opacity(0.92))
                .frame(width: markSize + 24, height: markSize + 24)
                .shadow(color: VipiDesign.highlight.opacity(0.14), radius: 18, y: 8)

            VipiMark(size: markSize, accessibleName: "Vipi")
        }
        .frame(height: outerSize)
        .accessibilityHidden(true)
        .onAppear {
            guard !reduceMotion else { return }
            withAnimation(.easeInOut(duration: 3.4).repeatForever(autoreverses: true)) {
                gentleFloat = true
            }
        }
    }
}
