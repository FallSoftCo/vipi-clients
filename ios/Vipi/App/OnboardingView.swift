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
    case name, languages, preview, notifications
}

private enum MamboLanguagePicker: String, Identifiable {
    case known, target
    var id: String { rawValue }
}

/// Ephemeral copy of preferences used while replaying the 4-screen onboarding tour from Settings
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

/// The example follows the selected pair while its translation models download.
struct OnboardingView: View {
    var isReplay = false
    var chat: ChatSession? = nil
    var onCloseReplay: (() -> Void)? = nil
    var onReplayDeveloperChat: (() -> Void)? = nil

    @Environment(AppState.self) private var state
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL
    @State private var page = MamboPage.name.rawValue
    @State private var previewMode: ImmersionMode = .fullMessages
    @State private var picker: MamboLanguagePicker?
    @State private var pendingLanguageSelection = false
    @State private var accountSheet = false
    @State private var slideDirection: StepSlideDirection = .forward
    @State private var replayState: TourVipiReplayState?

    private var activeKnownLanguage: String {
        isReplay ? (replayState?.knownLanguage ?? state.knownLanguage) : state.knownLanguage
    }
    private var activeTargetLanguage: String {
        isReplay ? (replayState?.targetLanguage ?? state.targetLanguage) : state.targetLanguage
    }
    private var activeAllowCellular: Bool {
        isReplay ? (replayState?.allowCellularDownloads ?? state.allowCellularDownloads) : state.allowCellularDownloads
    }
    private var pair: TranslationPair { .init(source: activeKnownLanguage, target: activeTargetLanguage) }
    private var current: MamboPage { MamboPage(rawValue: page) ?? .name }
    private var sceneMode: ImmersionMode {
        current == .preview && previewMode == .fullMessages ? .fullMessages : .incremental
    }
    private var hasPendingInvitation: Bool {
        !isReplay && (state.invitationUsername != nil || state.invitations.pending != nil)
    }
    private var resolvedInviterName: String? {
        InvitationContinuation.sanitizeInviterName(state.invitations.pending?.inviterName)
            ?? InvitationContinuation.sanitizeInviterName(state.invitationUsername)
    }

    static func invitePrimaryButtonTitle(inviterName: String?) -> String {
        if let name = InvitationContinuation.sanitizeInviterName(inviterName) {
            return String(localized: "Join to chat with \(name)")
        }
        return String(localized: "Join to chat")
    }

    static func shouldAdvanceOnAccountSheetSkip(pageRawValue: Int) -> Bool {
        (MamboPage(rawValue: pageRawValue) ?? .name) == .name
    }

    static func shouldClearPendingDeveloperChatOnAccountSheetDismiss(signedInUserID: String?) -> Bool {
        signedInUserID == nil
    }

    @MainActor static func canShowDeveloperContact(hasPendingInvitation: Bool, chat: ChatSession?) -> Bool {
        guard !hasPendingInvitation else { return false }
        return DeveloperContactPolicy.shouldShow(for: chat)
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

    var body: some View {
        ZStack {
            ConversationWaterScene(
                mode: sceneMode,
                motionEnabled: state.animateConversationBackground,
                calmWatermark: true
            )
            .ignoresSafeArea()
            .accessibilityIdentifier("mambo-background")
            VStack(spacing: 0) {
                header
                ZStack {
                    Group {
                        switch current {
                        case .name: namePage
                        case .languages: languagesPage
                        case .preview: previewPage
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
            if isReplay && replayState == nil {
                replayState = TourVipiReplayState(
                    knownLanguage: state.knownLanguage,
                    targetLanguage: state.targetLanguage,
                    allowCellularDownloads: state.allowCellularDownloads,
                    notificationPreviews: state.pendingNotificationPreviews ?? true
                )
            }
        }
        .onChange(of: state.invitations.pending?.id, initial: true) { _, invite in
            if !isReplay && invite != nil {
                picker = nil
                let target = MamboPage.name.rawValue
                slideDirection = NavigationMotionMath.stepDirection(from: page, to: target)
                withVipiAnimation(VipiMotion.gentle, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    page = target
                }
            }
        }
        .sheet(item: $picker, onDismiss: applyLanguageSelection) { kind in languageSheet(kind) }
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
            if current != .name {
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
            }
            VipiMark(size: 46, accessibleName: "Vipi")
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
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: current != .name)
        .padding(.horizontal, 20).padding(.top, 8).frame(minHeight: 52)
    }

    static func isCompactHeight(_ containerHeight: CGFloat) -> Bool {
        containerHeight > 0 && containerHeight < 640
    }

    private var showsGuestFailureError: Bool {
        guard !isReplay, authentication.errorMessage != nil else { return false }
        if case .failed = authentication.guestFlowState { return true }
        return false
    }

    private var namePage: some View {
        fullPageWithMetrics(tight: showsGuestFailureError) { compact in
            let ultraCompact = compact && showsGuestFailureError
            Spacer(minLength: ultraCompact ? 0 : (compact ? 0 : (typeSize.isAccessibilitySize ? 6 : 12)))
            VStack(alignment: .leading, spacing: ultraCompact ? 4 : (compact ? 6 : 10)) {
                Text("Mambo Vipi")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .accessibilityIdentifier("mambo-eyebrow")
                onboardingCopy(
                    "Chat with friends. Pick up a language.",
                    "Private, end-to-end encrypted messaging and calls—your everyday chats double as language immersion right on your device.",
                    titleIdentifier: "mambo-name-title",
                    compact: compact,
                    ultraCompact: ultraCompact)
            }
            OnboardingHeroChatCard(compact: compact)
            Text("A Swahili greeting meaning “What’s up?” It’s where our name comes from.")
                .font(ultraCompact ? .caption : .footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            if !isReplay, let notice = state.invitations.notice {
                Text(notice)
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
                    onSignIn: { accountSheet = true },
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
                    onSignIn: { accountSheet = true },
                    onDismiss: { authentication.clearGuestFlowState() }
                )
            } else if hasPendingInvitation {
                if let username = state.invitationUsername {
                    PendingFriendInvitation(username: username)
                } else {
                    Text(verbatim: Self.pendingInvitationCopy(for: state.invitations.pending))
                    Button("Dismiss invitation") { state.invitations.cancel() }
                }
                Spacer(minLength: 10)
                if state.invitations.pending?.kind == .group {
                    PrimaryButton(title: "Sign in") { accountSheet = true }
                        .accessibilityIdentifier("mambo-invitation-sign-in")
                } else {
                    PrimaryButton(
                        verbatimTitle: Self.invitePrimaryButtonTitle(inviterName: resolvedInviterName),
                        busy: authentication.busy
                    ) {
                        Task {
                            _ = await authentication.startGuestSession(
                                pendingInvitation: state.invitations.pending,
                                invitationUsername: state.invitationUsername
                            )
                        }
                    }
                    .accessibilityIdentifier("mambo-invitation-try-now")
                    Button {
                        accountSheet = true
                    } label: {
                        Text("Sign in")
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("mambo-invitation-sign-in")
                }
                Button {
                    advance()
                } label: {
                    Text("See how Vipi works")
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .accessibilityIdentifier("mambo-continue")
            } else {
                Spacer(minLength: compact ? (showsGuestFailureError ? 0 : 2) : (typeSize.isAccessibilitySize ? 8 : 14))
                if !isReplay, let guestError = authentication.errorMessage,
                    case .failed = authentication.guestFlowState
                {
                    Text(guestError)
                        .font(compact ? .caption : .footnote)
                        .foregroundStyle(VipiDesign.destructiveText)
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .accessibilityIdentifier("mambo-guest-error")
                }
                if !isReplay && authentication.session?.userID == nil {
                    PrimaryButton(title: "Start chatting", busy: authentication.busy) {
                        Task {
                            _ = await authentication.startGuestSession(
                                pendingInvitation: nil,
                                invitationUsername: nil
                            )
                        }
                    }
                    .accessibilityIdentifier("mambo-try-now")
                    Button {
                        advance()
                    } label: {
                        Text("See how Vipi works")
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("mambo-continue")
                    Button {
                        accountSheet = true
                    } label: {
                        Text("Sign in")
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("mambo-sign-in")
                } else {
                    PrimaryButton(title: "Continue") { advance() }
                        .accessibilityIdentifier("mambo-continue")
                }
            }
        }
    }

    private var languagesPage: some View {
        pinnedFullPage {
            onboardingCopy(
                "Your languages",
                "Choose what you speak and what you want to learn. Your friends don’t need to change how they text—Vipi translates your chats privately on your device.",
                titleIdentifier: "mambo-languages-title")
            VStack(alignment: .leading, spacing: 18) {
                languageField("I speak", code: activeKnownLanguage, identifier: "mambo-known-language") {
                    picker = .known
                }
                languageField("I’m learning", code: activeTargetLanguage, identifier: "mambo-target-language") {
                    picker = .target
                }
            }
            allowCellularToggle
            if !isReplay { downloadStatus }
        } footer: {
            PrimaryButton(title: "Continue") {
                beginLanguageDownload()
                advance()
            }
            .accessibilityIdentifier("mambo-continue")
        }
    }

    private var allowCellularToggle: some View {
        let cellularEnabled = activeAllowCellular
        return Toggle(
            isOn: Binding(
                get: { activeAllowCellular },
                set: { value in
                    if isReplay {
                        ensureReplayState()
                        replayState?.allowCellularDownloads = value
                    } else {
                        state.allowCellularDownloads = value
                    }
                })
        ) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Download over cellular data")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(VipiDesign.ink)
                Text(
                    cellularEnabled
                        ? String(localized: "Language packs can also download over mobile data.")
                        : String(localized: "Uses Wi-Fi only so language packs don’t use mobile data.")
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
        .accessibilityIdentifier("mambo-allow-cellular")
    }

    private var previewPage: some View {
        chatPage {
            onboardingCopy(
                "See it in a real chat",
                "Switch between one new word and full messages in \(VipiLanguage.named(pair.target).localizedName). Tap any message to hear it.",
                titleIdentifier: "mambo-preview-title")
            ImmersionModeChoices(mode: previewMode) { previewMode = $0 }
            Text(
                previewMode == .incremental
                    ? "Shows one new word per message."
                    : "Shows the full message in \(VipiLanguage.named(pair.target).localizedName)."
            )
            .font(.subheadline)
            .foregroundStyle(VipiDesign.secondary)
            .fixedSize(horizontal: false, vertical: true)
            BundledImmersionPreview(pair: pair, mode: previewMode)
                .id(previewMode)
            if !isReplay { downloadStatus }
        } footer: {
            PrimaryButton(title: "Continue") { advance() }
                .accessibilityIdentifier("mambo-continue")
        }
    }

    @ViewBuilder private var downloadStatus: some View {
        if state.onboardingDownloadPair == pair {
            let preparation = state.onboardingLanguagePreparation
            let checking = preparation.pair != pair || preparation.availability == .checking
            VStack(alignment: .leading, spacing: 8) {
                Label {
                    Text(checking ? String(localized: "Checking this device…") : preparation.statusText)
                        .fixedSize(horizontal: false, vertical: true)
                } icon: {
                    if checking || preparation.busy {
                        ProgressView().controlSize(.small)
                    } else {
                        Image(
                            systemName: preparation.availability == .installed
                                ? "checkmark.circle" : "arrow.down.circle")
                    }
                }
                .font(.callout)
                .foregroundStyle(VipiDesign.secondary)
                .accessibilityIdentifier("mambo-language-download-status")

                if !checking, let message = preparation.message {
                    Text(message).font(.callout).foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    if preparation.availability == .downloadable {
                        Button {
                            preparation.prepare()
                        } label: {
                            Text("Try again")
                                .frame(minHeight: 44, alignment: .leading)
                                .contentShape(Rectangle())
                        }
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14))
        }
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

    private func applyLanguageSelection() {
        guard pendingLanguageSelection else { return }
        pendingLanguageSelection = false
        beginLanguageDownload()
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

    private func handleDeveloperChatTap() {
        if isReplay {
            if let onReplayDeveloperChat {
                onReplayDeveloperChat()
            } else {
                onCloseReplay?()
            }
            return
        }
        state.pendingDeveloperChat = true
        state.pendingNotificationPreviews = showNotificationPreviews
        if authentication.session?.userID != nil {
            finishNotifications()
        } else {
            accountSheet = true
        }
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
        return fullPage {
            onboardingCopy(
                "Know when friends reply",
                "Turn on notifications so new messages reach you even when Vipi is closed.",
                titleIdentifier: "mambo-notifications-title")
            VStack(alignment: .leading, spacing: 8) {
                Text("Example notification")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                HStack(spacing: 14) {
                    VipiMark(size: 40, accessibleName: "Vipi")
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(alignment: .firstTextBaseline) {
                            Text(verbatim: previewsEnabled ? "Maya" : "Vipi")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(VipiDesign.ink)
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
            if Self.canShowDeveloperContact(hasPendingInvitation: hasPendingInvitation, chat: chat) {
                DeveloperContactCard(action: handleDeveloperChatTap)
                    .frame(maxWidth: .infinity, alignment: .center)
            }
            Text(
                "Change this anytime in Settings. Every chat—friend or group—is end-to-end encrypted with Signal Protocol."
            )
            .font(.footnote)
            .foregroundStyle(VipiDesign.secondary)
            .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 16)
            notificationsActionFooter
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

    private func fullPage<Content: View>(@ViewBuilder content: @escaping () -> Content) -> some View {
        fullPageWithMetrics { _ in content() }
    }

    private func fullPageWithMetrics<Content: View>(
        tight: Bool = false,
        @ViewBuilder content: @escaping (Bool) -> Content
    ) -> some View {
        GeometryReader { proxy in
            let compact = Self.isCompactHeight(proxy.size.height)
            let verticalSpacing: CGFloat = compact ? (tight ? 6 : 10) : 18
            ScrollView {
                VStack(alignment: .leading, spacing: verticalSpacing) { content(compact) }
                    .padding(.horizontal, 24)
                    .padding(.top, compact ? (tight ? 2 : 4) : 10)
                    .padding(.bottom, compact ? (tight ? 8 : 12) : 16)
                    .frame(minHeight: proxy.size.height, alignment: .top)
                    .frame(maxWidth: 560).frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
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
            VStack(alignment: .leading, spacing: 20) { content() }
                .padding(.horizontal, 18).padding(.top, 10).padding(.bottom, 20)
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
            .padding(.top, 10)
            .padding(.bottom, 16)
            .frame(maxWidth: maxWidth)
            .frame(maxWidth: .infinity)
            .background(
                LinearGradient(
                    colors: [VipiDesign.canvas.opacity(0), VipiDesign.canvas.opacity(0.92), VipiDesign.canvas],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .ignoresSafeArea(edges: .bottom)
            )
    }

    private func onboardingCopy(
        _ title: LocalizedStringKey, _ detail: LocalizedStringKey?,
        titleIdentifier: String,
        compact: Bool = false,
        ultraCompact: Bool = false
    ) -> some View {
        let titleFont: Font =
            (compact && !typeSize.isAccessibilitySize)
            ? (ultraCompact ? .title2.weight(.bold) : .title.weight(.bold))
            : .largeTitle.weight(.bold)
        let detailFont: Font = ultraCompact ? .subheadline : .body
        return VStack(alignment: .leading, spacing: ultraCompact ? 4 : (compact ? 8 : 14)) {
            Text(title).font(titleFont).fixedSize(horizontal: false, vertical: true)
                .accessibilityAddTraits(.isHeader).accessibilityIdentifier(titleIdentifier)
            if let detail {
                Text(detail).font(detailFont).foregroundStyle(VipiDesign.secondary)
                    .lineSpacing(ultraCompact ? 1 : (compact ? 2 : 4))
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func languageField(
        _ label: LocalizedStringKey, code: String, identifier: String,
        choose: @escaping () -> Void
    ) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).font(.subheadline.weight(.medium)).foregroundStyle(VipiDesign.secondary)
            Button(action: choose) {
                let language = VipiLanguage.named(code)
                HStack(spacing: 12) {
                    Text(language.localizedName).foregroundStyle(VipiDesign.ink)
                    if language.localName.caseInsensitiveCompare(language.localizedName) != .orderedSame {
                        Text(verbatim: language.localName).foregroundStyle(VipiDesign.secondary)
                    }
                    Spacer(minLength: 8)
                    Image(systemName: "chevron.down").font(.body.weight(.semibold)).foregroundStyle(
                        VipiDesign.secondary)
                }
                .font(.body).padding(.horizontal, 16).padding(.vertical, 14)
                .frame(maxWidth: .infinity, minHeight: 52, alignment: .leading)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle(scale: 0.98)).accessibilityLabel(label)
            .accessibilityValue(VipiLanguage.named(code).localizedName)
            .accessibilityIdentifier(identifier)
        }
    }

    private func languageSheet(_ kind: MamboLanguagePicker) -> some View {
        let choices =
            kind == .known ? VipiLanguage.initial : VipiLanguage.initial.filter { $0.id != activeKnownLanguage }
        let selection =
            kind == .known
            ? Binding(
                get: { activeKnownLanguage },
                set: {
                    if isReplay {
                        ensureReplayState()
                        replayState?.selectKnownLanguage($0)
                    } else {
                        state.selectKnownLanguage($0)
                        pendingLanguageSelection = state.onboardingDownloadPair != nil
                    }
                })
            : Binding(
                get: { activeTargetLanguage },
                set: {
                    if isReplay {
                        ensureReplayState()
                        replayState?.targetLanguage = $0
                    } else {
                        state.targetLanguage = $0
                        pendingLanguageSelection = true
                    }
                })
        return NavigationStack {
            LanguageSelectionView(
                title: kind == .known ? "I speak" : "I’m learning", selection: selection,
                choices: choices, localName: kind == .target,
                practiceSource: kind == .target ? activeKnownLanguage : nil
            )
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { picker = nil } } }
        }
    }
}

struct OnboardingHeroChatCard: View {
    var compact = false
    @State private var peekOriginal = false

    private var mayaMessage: String {
        if peekOriginal {
            return String(
                localized:
                    "Wait — did you actually make it onto the last train? I saved you some warm dinner."
            )
        }
        return String(
            localized:
                "Espera, ¿de verdad alcanzaste el último tren? Te guardé cena caliente."
        )
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(verbatim: "Maya")
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(VipiDesign.secondary)
                    Text(peekOriginal ? "Original" : "Deep · Spanish")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                }
                .padding(.leading, 4)
                Text(mayaMessage)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(VipiDesign.incomingBubble, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            .onTapGesture { peekOriginal.toggle() }

            Text("Barely made it! Still catching my breath — see you in ten minutes.")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.messageInk(true))
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(VipiDesign.outgoingBubble, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .frame(maxWidth: .infinity, alignment: .trailing)

            Label {
                Text("Tap Maya’s message to peek · End-to-end encrypted")
                    .fixedSize(horizontal: false, vertical: true)
            } icon: {
                Image(systemName: "lock.fill")
                    .font(.caption2)
                    .accessibilityHidden(true)
            }
            .font(.caption)
            .foregroundStyle(VipiDesign.secondary)
            .padding(.top, 2)
        }
        .padding(compact ? 10 : 14)
        .background(VipiDesign.surface.opacity(0.92), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(VipiDesign.outline.opacity(0.28), lineWidth: 1)
        )
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction(named: peekOriginal ? "Show target language" : "Peek original") {
            peekOriginal.toggle()
        }
        .accessibilityIdentifier("mambo-hero-chat")
    }
}

/// The link carries an unverified username. The signed-in picker still looks
/// up the friend, and opening or dismissing the link never sends a message.
struct PendingFriendInvitation: View {
    let username: String
    @Environment(AppState.self) private var state
    var body: some View {
        HStack {
            Text("Your invitation from @\(username) is ready. Start chatting privately with end-to-end encryption.")
                .accessibilityIdentifier("pending-friend-invitation")
            Button {
                if state.invitationUsername == username { state.invitationUsername = nil }
            } label: {
                Image(systemName: "xmark.circle")
                    .font(.body).frame(minWidth: 44, minHeight: 44)
            }
            .accessibilityLabel("Dismiss invitation")
            .accessibilityIdentifier("dismiss-friend-invitation")
        }
    }
}
