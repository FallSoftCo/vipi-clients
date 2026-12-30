import SwiftUI
import VipiCore

/// Floor `-3`: **Privacy & Account** rendered in the same cohesive warm editorial spatial aesthetic.
struct SpatialUndergroundPrivacyFloorView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    @Environment(AppState.self) private var state
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var inviteDraft: InviteDraft?
    @State private var inviteCreation: Task<Void, Never>?
    @State private var inviteFailed = false
    @State private var showingPrivacy = false
    @State private var showingTour = false
    @State private var showingBackup = false
    @State private var showingDeleteAccount = false
    @State private var showingHelp = false
    @State private var showingNotices = false
    @State private var showingPayments = false
    @State private var editingDisplayName = false
    @State private var editingUsername = false
    @State private var showingGuestClaimSheet = false
    @State private var confirmingGuestSignOut = false
    @State private var sharePracticeLanguage = true
    @State private var shareLocalTime = true
    @State private var activeTopOverscrollPt = 0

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
        VStack(spacing: 0) {
            SpatialUndergroundAltitudeRail(
                coordinator: coordinator, userLabel: userLabel, colors: colors
            )

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    SpatialUndergroundEdgeCue(
                        title: String(localized: "Back up to Routine & Sounds"),
                        symbol: "chevron.up",
                        colors: colors,
                        identifier: "underground-minus3-up-cue"
                    ) {
                        coordinator.jumpToRoutineAndSounds()
                    }

                    VStack(alignment: .leading, spacing: 4) {
                        Text("Privacy & Account")
                            .font(.system(size: 32, weight: .bold, design: .serif))
                            .foregroundStyle(colors.ink)
                        Text("Blocked people, encrypted backups, security, and your account.")
                            .font(.subheadline)
                            .foregroundStyle(colors.secondaryInk)
                    }
                    .padding(.horizontal, 2)

                    if let profile = chat?.profile {
                        identityCard(profile: profile)
                    }

                    if let quota = chat?.immersionQuota, !authentication.isGuest, chat?.isGuestAccount != true {
                        SpatialUnlimitedImmersionCard(coordinator: quota)
                    }

                    if let chat {
                        if !chat.blockedPeers.isEmpty {
                            BlockedPeopleCard(chat: chat)
                        } else {
                            SpatialEditorialUndergroundCard(colors: colors) {
                                HStack(spacing: 12) {
                                    StudioTileIconBadge(
                                        systemImage: "hand.raised.slash.fill", tint: colors.accentSwatch
                                    )
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("Blocked people")
                                            .font(.subheadline.weight(.bold))
                                            .foregroundStyle(colors.ink)
                                        Text("No one is blocked right now.")
                                            .font(.caption)
                                            .foregroundStyle(colors.secondaryInk)
                                    }
                                    Spacer()
                                }
                            }
                            .accessibilityIdentifier("underground-blocked-empty")
                        }
                    }

                    if let chat {
                        historyBackupCard(chat: chat)
                    }

                    securityAndPrivacyCard
                    tourHelpAndAboutCard

                    if let chat, !authentication.isGuest {
                        deleteAccountCard(chat: chat)
                    }
                    if authentication.isGuest {
                        guestAccountCard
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
                coordinator.onUndergroundEdgePullChanged(
                    pullDownPt: metrics.topOverscrollPt,
                    pullUpPt: 0,
                    isAtTop: metrics.isAtTop,
                    isAtBottom: metrics.isAtBottom
                )
            }
            .onScrollPhaseChange { oldPhase, newPhase in
                guard oldPhase == .interacting, newPhase != .interacting, activeTopOverscrollPt > 0
                else { return }
                let pull = activeTopOverscrollPt
                activeTopOverscrollPt = 0
                if coordinator.onVerticalPullRelease(
                    pullDistancePt: pull, flingVelocityPtPerSec: pull * 3,
                    gestureStartedAtTop: true, gestureStartedAtBottom: false, reduceMotion: reduceMotion
                ) {
                    VipiHaptics.selectionChanged()
                }
            }
        }
        .offset(y: reduceMotion ? 0 : coordinator.meExitPullFraction * 26)
        .background(colors.canvas.ignoresSafeArea())
        .sheet(isPresented: $showingGuestClaimSheet) {
            OnboardingAccountSheet(claimingGuest: true)
        }
        .fullScreenCover(isPresented: $showingBackup) {
            if let chat {
                NavigationStack {
                    HistoryBackupView(chat: chat)
                        .toolbar {
                            ToolbarItem(placement: .confirmationAction) {
                                Button("Done") { showingBackup = false }
                            }
                        }
                }
            }
        }
        .fullScreenCover(isPresented: $showingPrivacy) {
            NavigationStack {
                PrivacyPromiseView(vault: chat?.feedbackVault) { chat?.revision += 1 }
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Done") { showingPrivacy = false }
                        }
                    }
            }
        }
        .fullScreenCover(isPresented: $showingDeleteAccount) {
            if let chat {
                NavigationStack {
                    DeleteAccountView(chat: chat)
                        .toolbar {
                            ToolbarItem(placement: .confirmationAction) {
                                Button("Done") { showingDeleteAccount = false }
                            }
                        }
                }
            }
        }
        .fullScreenCover(isPresented: $showingHelp) {
            NavigationStack {
                NativeHelpView()
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Done") { showingHelp = false }
                        }
                    }
            }
        }
        .fullScreenCover(isPresented: $showingNotices) {
            NavigationStack {
                NoticesView()
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) {
                            Button("Done") { showingNotices = false }
                        }
                    }
            }
        }
        .fullScreenCover(isPresented: $showingPayments) {
            if let chat {
                NavigationStack {
                    PaymentProfileSettingsView(chat: chat)
                        .toolbar {
                            ToolbarItem(placement: .confirmationAction) {
                                Button("Done") { showingPayments = false }
                            }
                        }
                }
            }
        }
        .fullScreenCover(isPresented: $showingTour) {
            OnboardingView(
                isReplay: true,
                chat: chat,
                onCloseReplay: { showingTour = false },
                onReplayDeveloperChat: {
                    showingTour = false
                    state.pendingDeveloperChat = true
                    coordinator.jumpToChats()
                }
            )
        }
        .popover(item: $inviteDraft) {
            SystemInviteComposer(draft: $0).presentationCompactAdaptation(.sheet)
        }
        .confirmationDialog(
            "Sign out of this starter chat?",
            isPresented: $confirmingGuestSignOut,
            titleVisibility: .visible
        ) {
            Button("Sign out", role: .destructive) { performGuestSignOut() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("This clears your starter chat session on this device.")
        }
        .onDisappear { inviteCreation?.cancel() }
        .task(id: "\(chat?.feedbackVault?.account.uuidString ?? "")-\(chat?.revision ?? 0)") {
            sharePracticeLanguage = PeerLearningStore.isGlobalSharingEnabled(in: chat?.feedbackVault)
            shareLocalTime = PeerTimezoneStore.isSharingEnabled(in: chat?.feedbackVault)
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("spatial-floor-minus3-privacy")
    }

    private func identityCard(profile: ChatProfile) -> some View {
        SpatialEditorialUndergroundCard(colors: colors) {
            HStack(spacing: 12) {
                if let chat, !authentication.isGuest {
                    Button {
                        editingDisplayName = true
                    } label: {
                        HStack(spacing: 12) {
                            ContactAvatar(
                                peer: profile.id, name: profile.display_name, size: 50,
                                jpeg: chat.cachedAvatar(profile.id)
                            )
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: 6) {
                                    Text(profile.display_name)
                                        .font(.headline)
                                        .foregroundStyle(colors.ink)
                                    Image(systemName: "pencil")
                                        .font(.caption)
                                        .foregroundStyle(colors.secondaryInk)
                                }
                                Text(verbatim: "@" + profile.username)
                                    .font(.subheadline)
                                    .foregroundStyle(colors.secondaryInk)
                            }
                            Spacer()
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text("Edit display name"))
                    .accessibilityIdentifier("settings-edit-display-name-header")
                    .sheet(isPresented: $editingDisplayName) { EditDisplayNameSheet(chat: chat) }
                } else {
                    ContactAvatar(
                        peer: profile.id, name: profile.display_name, size: 50,
                        jpeg: chat?.cachedAvatar(profile.id)
                    )
                    VStack(alignment: .leading, spacing: 2) {
                        Text(profile.display_name).font(.headline).foregroundStyle(colors.ink)
                        Text(verbatim: "@" + profile.username)
                            .font(.subheadline).foregroundStyle(colors.secondaryInk)
                    }
                    Spacer()
                }
            }

            if let chat, !authentication.isGuest {
                Divider().overlay(colors.separator)
                HStack(spacing: 10) {
                    AvatarEditor(chat: chat, account: profile.id)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(colors.ink)
                    Spacer()
                    Button {
                        editingUsername = true
                    } label: {
                        Text(verbatim: "@" + profile.username)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(colors.secondaryInk)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(colors.canvas, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("settings-change-username")
                    .sheet(isPresented: $editingUsername) { ChangeUsernameSheet(chat: chat) }
                }
                Divider().overlay(colors.separator)
                Button(action: triggerInvite) {
                    HStack(spacing: 10) {
                        Image(systemName: "square.and.arrow.up")
                            .foregroundStyle(colors.accentSwatch)
                        Text(inviteCreation != nil ? "Creating link…" : "Invite a friend")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(colors.ink)
                        Spacer()
                    }
                    .frame(minHeight: 36)
                }
                .buttonStyle(.plain)
                .disabled(inviteCreation != nil)
                .accessibilityIdentifier("settings-invite-friend")
                if inviteFailed {
                    Text("Couldn’t create an invitation. Try again.")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.destructiveText)
                }
            }
        }
    }

    private func historyBackupCard(chat: ChatSession) -> some View {
        Button {
            VipiHaptics.selectionChanged()
            showingBackup = true
        } label: {
            SpatialEditorialUndergroundCard(colors: colors) {
                HStack(spacing: 12) {
                    StudioTileIconBadge(systemImage: "lock.shield.fill", tint: colors.accentSwatch)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("History Backup")
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(colors.ink)
                        Text("Encrypted backup & restore keys")
                            .font(.caption)
                            .foregroundStyle(colors.secondaryInk)
                    }
                    Spacer()
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(colors.secondaryInk)
                }
            }
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityIdentifier("settings-backup-tile")
    }

    private var securityAndPrivacyCard: some View {
        @Bindable var bindableState = state
        return SpatialEditorialUndergroundCard(colors: colors) {
            Button {
                showingPrivacy = true
            } label: {
                VStack(spacing: 8) {
                    PrivacyPromiseMark(maxWidth: 260).accessibilityHidden(true)
                    HStack(spacing: 6) {
                        Text("FallSoft’s privacy promise")
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(colors.ink)
                        Image(systemName: "chevron.forward")
                            .font(.caption.bold())
                            .foregroundStyle(colors.secondaryInk)
                    }
                }
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("settings-privacy-promise")

            if let vault = chat?.feedbackVault {
                Divider().overlay(colors.separator)
                ShareLearningLanguageToggle(
                    vault: vault,
                    isOn: $sharePracticeLanguage,
                    identifier: "settings-share-learning-language",
                    onChanged: { chat?.revision += 1 }
                )
                ShareLocalTimeToggle(
                    vault: vault,
                    isOn: $shareLocalTime,
                    identifier: "settings-share-local-time",
                    onChanged: { chat?.revision += 1 }
                )
            }
            if let chat {
                let payRecord = chat.ownPaymentProfile()
                Divider().overlay(colors.separator)
                Button {
                    VipiHaptics.selectionChanged()
                    showingPayments = true
                } label: {
                    HStack {
                        Text("Payment handles")
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(colors.ink)
                        Spacer()
                        Text(
                            verbatim: payRecord.rails.isEmpty
                                ? payRecord.scope.localizedTitle
                                : "\(payRecord.scope.localizedTitle) · \(payRecord.rails.count)"
                        )
                        .font(.caption)
                        .foregroundStyle(colors.secondaryInk)
                        Image(systemName: "chevron.right")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(colors.secondaryInk)
                    }
                    .frame(minHeight: 40)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("settings-payment-handles")
            }
            if AppState.supportsOfflineVoiceCaptionsOS {
                Divider().overlay(colors.separator)
                Toggle("On-device voice captions", isOn: $bindableState.voiceNoteCaptionsEnabled)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(colors.ink)
                    .tint(colors.accentSwatch)
                    .accessibilityIdentifier("settings-voice-captions")
                    .sensoryFeedback(VipiHaptics.selection, trigger: bindableState.voiceNoteCaptionsEnabled)
                    .onChange(of: bindableState.voiceNoteCaptionsEnabled) { _, enabled in
                        if !enabled {
                            let vaultRef = chat?.vault
                            Task { await VoiceTranscriptCoordinator.shared.purgeAll(vault: vaultRef) }
                        }
                    }
                Text("Captions run strictly on this device. Audio never leaves your phone.")
                    .font(.caption)
                    .foregroundStyle(colors.secondaryInk)
            }
        }
    }

    private var tourHelpAndAboutCard: some View {
        SpatialEditorialUndergroundCard(colors: colors) {
            HStack(spacing: 10) {
                Button {
                    showingTour = true
                } label: {
                    Label {
                        VipiBrandText(
                            "Tour Vipi",
                            font: .subheadline.weight(.semibold),
                            baseFontSize: 15,
                            foregroundColor: colors.ink
                        )
                    } icon: {
                        Image(systemName: "sparkles").foregroundStyle(colors.ink)
                    }
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(colors.canvas, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("settings-tour-vipi")

                Button {
                    showingHelp = true
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "questionmark.circle")
                        Text("help_title", tableName: "NativeHelp")
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(colors.ink)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(colors.canvas, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("settings-help")
            }

            Divider().overlay(colors.separator)
            HStack(spacing: 10) {
                Link("Privacy Policy", destination: URL(string: "https://mambovipi.app/privacy.html")!)
                    .font(.caption.weight(.semibold))
                Text("·").foregroundStyle(colors.secondaryInk)
                Link("Terms of Service", destination: URL(string: "https://mambovipi.app/terms.html")!)
                    .font(.caption.weight(.semibold))
                Text("·").foregroundStyle(colors.secondaryInk)
                Button("Licenses and notices") { showingNotices = true }
                    .font(.caption.weight(.semibold))
            }
            HStack {
                Text("Made by").font(.caption).foregroundStyle(colors.secondaryInk)
                Spacer()
                Text(verbatim: "FallSoft.Co")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(colors.secondaryInk)
                    .accessibilityIdentifier("settings-maker-value")
            }
        }
    }

    private func deleteAccountCard(chat: ChatSession) -> some View {
        SpatialEditorialUndergroundCard(
            colors: colors,
            strokeColor: VipiDesign.destructiveText.opacity(0.32)
        ) {
            Text("Account Vault")
                .font(.caption.weight(.bold))
                .foregroundStyle(colors.secondaryInk)
            if authentication.canLinkFallsoft {
                Button("Use your Fallsoft login") {
                    do {
                        guard let userID = authentication.session?.userID else {
                            throw AuthenticationManager.SessionFailure.signInRequired
                        }
                        let target = try chat.identityLinkTarget(expectedUser: userID)
                        authentication.beginFallsoftLink(accountID: target.accountID, device: target.device)
                    } catch { authentication.errorMessage = String(localized: "Sign in to reconnect") }
                }
                .font(.subheadline.weight(.semibold))
                .disabled(
                    authentication.busy || !chat.ready || chat.needsReauthentication
                        || chat.userID != authentication.session?.userID
                )
                .accessibilityIdentifier("fallsoft-link-start")
                if let error = authentication.errorMessage {
                    Text(error).font(.caption).foregroundStyle(colors.secondaryInk)
                }
                Divider().overlay(colors.separator)
            }
            Button {
                showingDeleteAccount = true
            } label: {
                HStack {
                    VipiBrandText(
                        "Delete Vipi account",
                        font: .subheadline.weight(.semibold),
                        baseFontSize: 15,
                        foregroundColor: VipiDesign.destructiveText,
                        useBrandTint: false
                    )
                    Spacer()
                    Image(systemName: "chevron.forward")
                        .font(.caption.bold())
                        .foregroundStyle(VipiDesign.destructiveText.opacity(0.75))
                }
                .frame(minHeight: 40)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("settings-delete-account-button")
        }
    }

    private var guestAccountCard: some View {
        let count = chat?.guestOutboundCount ?? authentication.guestSession?.outboundCount ?? 0
        let cap =
            chat?.guestOutboundCap ?? authentication.guestSession?.outboundCap ?? GuestProtocol.outboundMessageCap
        return SpatialEditorialUndergroundCard(
            colors: colors,
            strokeColor: VipiDesign.destructiveText.opacity(0.32)
        ) {
            Text("Account Vault")
                .font(.caption.weight(.bold))
                .foregroundStyle(colors.secondaryInk)
            Text("\(min(max(1, cap), max(0, count))) of \(max(1, cap)) starter messages")
                .font(.caption.monospacedDigit())
                .foregroundStyle(colors.secondaryInk)
            Button("Create your account") { showingGuestClaimSheet = true }
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(colors.accentSwatch)
                .accessibilityIdentifier("settings-guest-save-account")
            Divider().overlay(colors.separator)
            Button {
                showingDeleteAccount = true
            } label: {
                VipiBrandText(
                    "Delete Vipi account",
                    font: .subheadline.weight(.semibold),
                    baseFontSize: 15,
                    foregroundColor: VipiDesign.destructiveText,
                    useBrandTint: false
                )
                .frame(maxWidth: .infinity, minHeight: 38, alignment: .leading)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("settings-guest-delete-account")
            Button("Sign out", role: .destructive) { confirmingGuestSignOut = true }
                .font(.subheadline.weight(.semibold))
                .frame(maxWidth: .infinity, minHeight: 38, alignment: .leading)
                .accessibilityIdentifier("settings-guest-sign-out")
        }
    }

    private func triggerInvite() {
        if authentication.isGuest {
            showingGuestClaimSheet = true
            return
        }
        guard inviteCreation == nil, let chat, let profile = chat.profile else { return }
        inviteFailed = false
        inviteCreation = Task {
            defer { inviteCreation = nil }
            do {
                let url = try await chat.createInvitation()
                guard !Task.isCancelled, chat.userID == authentication.session?.userID else { return }
                let rawDisplay = profile.display_name.trimmingCharacters(in: .whitespacesAndNewlines)
                let firstWord = rawDisplay.split(separator: " ").first.map(String.init) ?? ""
                let inviterLabel = firstWord.isEmpty ? profile.username : firstWord
                let shareURL = InvitationContinuation.appendingInviterFragment(to: url, name: inviterLabel)
                inviteDraft = .make(
                    channel: .share,
                    body: FriendInvitation.message(username: profile.username, url: shareURL)
                )
            } catch {
                if !Task.isCancelled { inviteFailed = true }
            }
        }
    }

    private func performGuestSignOut() {
        Task {
            let guestRecord = authentication.guestSession
            chat?.wipeImmersionQuotaForSignOut()
            if let closeActiveChat = authentication.onCloseActiveChat {
                try? closeActiveChat()
            } else {
                try? chat?.close()
            }
            if let guestRecord {
                await GuestVaultStore.eraseGuestAccountData(
                    account: guestRecord.userID,
                    userID: guestRecord.subject
                )
            }
            authentication.signOutLocally()
            state.resetForFreshStart()
        }
    }
}
