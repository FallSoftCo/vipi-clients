import SwiftUI
import VipiCore

struct SettingsView: View {
    @State private var inviteDraft: InviteDraft?
    @State private var inviteCreation: Task<Void, Never>?
    @State private var inviteFailed = false
    @State private var showingPrivacy = false
    @State private var showingTour = false
    @State private var editingDisplayName = false
    @State private var editingUsername = false
    @State private var showingGuestClaimSheet = false
    @State private var confirmingGuestSignOut = false
    @State private var sharePracticeLanguage = true
    @State private var shareLocalTime = true
    var chat: ChatSession? = nil
    @Environment(AppState.self) private var state
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        @Bindable var state = state
        Form {
            if let profile = chat?.profile {
                Section {
                    Group {
                        if let chat, !authentication.isGuest {
                            Button {
                                editingDisplayName = true
                            } label: {
                                identityHeader(profile: profile, chat: chat, showEditAffordance: true)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(Text("Edit display name"))
                            .accessibilityIdentifier("settings-edit-display-name-header")
                            .sheet(isPresented: $editingDisplayName) { EditDisplayNameSheet(chat: chat) }
                        } else {
                            identityHeader(profile: profile, chat: chat, showEditAffordance: false)
                        }
                    }
                    .padding(.vertical, 5)
                    .modifier(ScreenSpot(asset: "SpotSettings", maxWidth: 64, maxHeight: 39))
                    if let chat, !authentication.isGuest {
                        AvatarEditor(chat: chat, account: profile.id)
                        Button {
                            editingUsername = true
                        } label: {
                            LabeledContent("Change username") {
                                Text("@" + profile.username).foregroundStyle(VipiDesign.secondary)
                            }
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("settings-change-username")
                        .sheet(isPresented: $editingUsername) { ChangeUsernameSheet(chat: chat) }
                    }
                    Button {
                        if authentication.isGuest {
                            showingGuestClaimSheet = true
                            return
                        }
                        guard inviteCreation == nil, let chat else { return }
                        inviteFailed = false
                        inviteCreation = Task {
                            defer { inviteCreation = nil }
                            do {
                                let url = try await chat.createInvitation()
                                guard !Task.isCancelled, chat.userID == authentication.session?.userID else { return }
                                inviteDraft = .make(
                                    channel: .share,
                                    body: FriendInvitation.message(username: profile.username, url: url))
                            } catch {
                                if !Task.isCancelled { inviteFailed = true }
                            }
                        }
                    } label: {
                        HStack(alignment: .firstTextBaseline, spacing: 12) {
                            Image(systemName: "square.and.arrow.up").accessibilityHidden(true)
                            Text("Invite a friend").fixedSize(horizontal: false, vertical: true)
                        }
                        .font(.body).multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                    }.accessibilityIdentifier("settings-invite-friend")
                        .disabled(inviteCreation != nil)
                        .popover(item: $inviteDraft) {
                            SystemInviteComposer(draft: $0).presentationCompactAdaptation(.sheet)
                        }
                        .onDisappear { inviteCreation?.cancel() }
                    if inviteCreation != nil { ProgressView("Creating invitation") }
                    if inviteFailed { Text("Couldn’t create an invitation. Try again.") }
                }
            }
            Section {
                NavigationLink {
                    LanguageDownloadView()
                } label: {
                    LabeledContent("Languages") {
                        Text(VipiLanguage.named(state.targetLanguage).localizedName).foregroundStyle(
                            VipiDesign.secondary)
                    }
                }.accessibilityIdentifier("language-settings-link")
                NeuralVoiceSettingsRow(target: state.targetLanguage)
                NavigationLink {
                    NativeHelpView()
                } label: {
                    Text("help_title", tableName: "NativeHelp")
                }.accessibilityIdentifier("settings-help")
                Button {
                    showingTour = true
                } label: {
                    LabeledContent {
                        Text("Replay tour").foregroundStyle(VipiDesign.secondary)
                    } label: {
                        Text("Tour Vipi").foregroundStyle(VipiDesign.ink)
                    }
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("settings-tour-vipi")
                Picker("Immersion", selection: $state.immersionMode) {
                    ForEach(ImmersionMode.allCases) { Text($0.title).tag($0) }
                }.accessibilityIdentifier("settings-immersion-picker")
                    .sensoryFeedback(VipiHaptics.selection, trigger: state.immersionMode)
                if let chat { NavigationLink("Chat backup") { HistoryBackupView(chat: chat) } }
            } header: {
                if chat?.profile == nil {
                    Text("Your chats").modifier(ScreenSpot(asset: "SpotSettings"))
                } else {
                    Text("Your chats")
                }
            }
            if let quota = chat?.immersionQuota, !authentication.isGuest, chat?.isGuestAccount != true {
                ImmersionSubscriptionSettingsSection(coordinator: quota)
            }
            Section {
                Picker("Theme", selection: $state.appearance) {
                    ForEach(AppAppearance.allCases) { Text(LocalizedStringKey($0.title)).tag($0) }
                }
                .sensoryFeedback(VipiHaptics.selection, trigger: state.appearance)
                Toggle("Animate conversation background", isOn: $state.animateConversationBackground)
                    .accessibilityIdentifier("settings-conversation-motion")
            } header: {
                Text("Appearance")
            }
            if let chat {
                Section {
                    NavigationLink("Notifications") { NotificationSettingsView(chat: chat) }
                }
                if !chat.blockedPeers.isEmpty {
                    BlockedPeopleSection(chat: chat)
                }
            }
            privacySection(state: state)
            aboutSection
            if let chat, !authentication.isGuest {
                fullAccountSection(chat: chat)
            }
            if authentication.isGuest {
                guestAccountSection
            }
        }.scrollContentBackground(.hidden).background(VipiDesign.canvas).navigationTitle("Settings")
            .sheet(isPresented: $showingGuestClaimSheet) {
                OnboardingAccountSheet(claimingGuest: true)
            }
            .confirmationDialog(
                "Sign out of this starter chat?",
                isPresented: $confirmingGuestSignOut,
                titleVisibility: .visible
            ) {
                Button("Sign out", role: .destructive) {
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
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("This clears your starter chat session on this device.")
            }
            .navigationDestination(isPresented: $showingPrivacy) {
                PrivacyPromiseView(vault: chat?.feedbackVault) { chat?.revision += 1 }
            }
            .fullScreenCover(isPresented: $showingTour) {
                OnboardingView(
                    isReplay: true,
                    chat: chat,
                    onCloseReplay: { showingTour = false },
                    onReplayDeveloperChat: {
                        showingTour = false
                        state.pendingDeveloperChat = true
                        dismiss()
                    }
                )
            }
            .task(id: "\(chat?.feedbackVault?.account.uuidString ?? "")-\(chat?.revision ?? 0)") {
                sharePracticeLanguage = PeerLearningStore.isGlobalSharingEnabled(in: chat?.feedbackVault)
                shareLocalTime = PeerTimezoneStore.isSharingEnabled(in: chat?.feedbackVault)
            }
            .toolbarBackground(VipiDesign.canvas, for: .navigationBar).toolbarBackground(.visible, for: .navigationBar)
            .navigationBarTitleDisplayMode(.inline)
    }

    private func identityHeader(profile: ChatProfile, chat: ChatSession?, showEditAffordance: Bool) -> some View {
        HStack(spacing: 12) {
            ContactAvatar(
                peer: profile.id, name: profile.display_name, size: 50,
                jpeg: chat?.cachedAvatar(profile.id))
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(profile.display_name)
                        .font(.headline)
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(1)
                        .minimumScaleFactor(0.82)
                        .truncationMode(.tail)
                    if showEditAffordance {
                        Image(systemName: "pencil")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(VipiDesign.secondary)
                            .layoutPriority(1)
                    }
                }
                Text("@" + profile.username)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.76)
                    .truncationMode(.tail)
                    .textSelection(.enabled)
            }
            .layoutPriority(1)
            Spacer(minLength: 0)
        }
        .contentShape(Rectangle())
    }

    private func fullAccountSection(chat: ChatSession) -> some View {
        Section {
            if authentication.canLinkFallsoft {
                VStack(alignment: .leading, spacing: 8) {
                    Button("Use your Fallsoft login") {
                        do {
                            guard let userID = authentication.session?.userID else {
                                throw AuthenticationManager.SessionFailure.signInRequired
                            }
                            let target = try chat.identityLinkTarget(expectedUser: userID)
                            authentication.beginFallsoftLink(accountID: target.accountID, device: target.device)
                        } catch { authentication.errorMessage = String(localized: "Sign in to reconnect") }
                    }.disabled(
                        authentication.busy || !chat.ready || chat.needsReauthentication
                            || chat.userID != authentication.session?.userID
                    )
                    .buttonStyle(.borderless)
                    .accessibilityIdentifier("fallsoft-link-start")
                    Text(
                        "Sign in to Vipi again, then connect your Fallsoft login. Your chats and profile stay with you."
                    )
                    .font(.footnote).foregroundStyle(VipiDesign.secondary)
                    if let error = authentication.errorMessage {
                        Text(error).font(.body).foregroundStyle(VipiDesign.secondary)
                    }
                }
            }
            NavigationLink("Delete Vipi account") { DeleteAccountView(chat: chat) }
                .foregroundStyle(VipiDesign.destructiveText)
        } header: {
            Text("Account").foregroundStyle(VipiDesign.secondary)
        }
    }

    private var guestAccountSection: some View {
        Section {
            let count = chat?.guestOutboundCount ?? authentication.guestSession?.outboundCount ?? 0
            let cap =
                chat?.guestOutboundCap ?? authentication.guestSession?.outboundCap ?? GuestProtocol.outboundMessageCap
            Text("\(min(max(1, cap), max(0, count))) of \(max(1, cap)) starter messages")
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .monospacedDigit()
            Button("Save your account") {
                showingGuestClaimSheet = true
            }
            .foregroundStyle(VipiDesign.highlight)
            .accessibilityIdentifier("settings-guest-save-account")
            NavigationLink("Delete Vipi account") { DeleteAccountView(chat: chat) }
                .foregroundStyle(VipiDesign.destructiveText)
                .accessibilityIdentifier("settings-guest-delete-account")
            Button("Sign out", role: .destructive) {
                confirmingGuestSignOut = true
            }
            .accessibilityIdentifier("settings-guest-sign-out")
        } header: {
            Text("Account").foregroundStyle(VipiDesign.secondary)
        }
    }

    private func privacySection(state: AppState) -> some View {
        @Bindable var state = state
        return Section("Privacy") {
            Button {
                showingPrivacy = true
            } label: {
                VStack(spacing: 8) {
                    PrivacyPromiseMark(maxWidth: 304).accessibilityHidden(true)
                    HStack(spacing: 6) {
                        Text("FallSoft’s privacy promise").font(.headline)
                            .multilineTextAlignment(.center)
                        Image(systemName: "chevron.forward").font(.caption.bold())
                            .dynamicTypeSize(...DynamicTypeSize.xxxLarge).accessibilityHidden(true)
                    }
                }
                .padding(.vertical, 10).frame(maxWidth: .infinity)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityValue("FallSoft’s privacy mark")
            .accessibilityIdentifier("settings-privacy-promise")
            if let vault = chat?.feedbackVault {
                ShareLearningLanguageToggle(
                    vault: vault,
                    isOn: $sharePracticeLanguage,
                    identifier: "settings-share-learning-language",
                    onChanged: { chat?.revision += 1 })
                ShareLocalTimeToggle(
                    vault: vault,
                    isOn: $shareLocalTime,
                    identifier: "settings-share-local-time",
                    onChanged: { chat?.revision += 1 })
            }
            if let chat {
                PaymentProfileSettingsRow(chat: chat)
            }
            if AppState.supportsOfflineVoiceCaptionsOS {
                Toggle("On-device voice captions", isOn: $state.voiceNoteCaptionsEnabled)
                    .accessibilityIdentifier("settings-voice-captions")
                    .sensoryFeedback(VipiHaptics.selection, trigger: state.voiceNoteCaptionsEnabled)
                    .onChange(of: state.voiceNoteCaptionsEnabled) { _, enabled in
                        if !enabled {
                            let vaultRef = chat?.vault
                            Task {
                                await VoiceTranscriptCoordinator.shared.purgeAll(vault: vaultRef)
                            }
                        }
                    }
                Text(
                    "Create optional captions for voice messages strictly on this device. Audio never leaves your phone."
                )
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
            }
        }
    }

    private var aboutSection: some View {
        Section {
            Link("Privacy Policy", destination: URL(string: "https://mambovipi.app/privacy.html")!)
            Link("Terms of Service", destination: URL(string: "https://mambovipi.app/terms.html")!)
            NavigationLink("Licenses and notices") { NoticesView() }
            LabeledContent("Made by") {
                Text(verbatim: "FallSoft.Co").foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("settings-maker-value")
            }
        } header: {
            Text("About Vipi").foregroundStyle(VipiDesign.secondary)
        }
    }
}

enum BlockedPeopleCopy {
    static func realDisplayName(contactName: String?, importedName: String?) -> String? {
        let generic = String(localized: "Blocked person")
        for candidate in [contactName, importedName] {
            guard let trimmed = candidate?.trimmingCharacters(in: .whitespacesAndNewlines),
                !trimmed.isEmpty,
                trimmed != "Blocked person",
                trimmed != generic
            else { continue }
            return trimmed
        }
        return nil
    }

    static func rowTitle(contactName: String?, importedName: String?) -> String {
        realDisplayName(contactName: contactName, importedName: importedName)
            ?? String(localized: "Blocked person")
    }

    static func unblockConfirmationTitle(contactName: String?, importedName: String?) -> String {
        if let name = realDisplayName(contactName: contactName, importedName: importedName) {
            return String(localized: "Unblock \(name)?")
        }
        return String(localized: "Unblock this person?")
    }
}

private struct BlockedPeopleSection: View {
    let chat: ChatSession
    @State private var confirmUnblock: UUID?
    @State private var busyPeer: UUID?
    @State private var notice: String?

    private var sortedPeers: [UUID] {
        chat.blockedPeers.sorted { lhs, rhs in
            let left = displayName(for: lhs)
            let right = displayName(for: rhs)
            let order = left.localizedStandardCompare(right)
            return order == .orderedSame ? lhs.uuidString < rhs.uuidString : order == .orderedAscending
        }
    }

    var body: some View {
        Section("Blocked people") {
            ForEach(sortedPeers, id: \.self) { peer in
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(displayName(for: peer)).font(.body)
                        if let username = chat.contacts[peer]?.username {
                            Text(verbatim: "@" + username)
                                .font(.footnote)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                    }
                    Spacer(minLength: 8)
                    if busyPeer == peer {
                        ProgressView()
                    } else {
                        Button("Unblock") {
                            notice = nil
                            confirmUnblock = peer
                        }
                        .buttonStyle(.borderless)
                        .disabled(busyPeer != nil || !chat.ready)
                        .accessibilityIdentifier("settings-unblock-" + peer.uuidString.lowercased())
                    }
                }
                .frame(minHeight: 44)
            }
            if let notice {
                Text(notice)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.destructiveText)
            }
        }
        .alert(
            confirmUnblock.map { peer in
                BlockedPeopleCopy.unblockConfirmationTitle(
                    contactName: chat.contacts[peer]?.display_name,
                    importedName: chat.importedPeers[peer]?.displayName
                )
            } ?? "",
            isPresented: Binding(get: { confirmUnblock != nil }, set: { if !$0 { confirmUnblock = nil } }),
            presenting: confirmUnblock
        ) { peer in
            Button("Cancel", role: .cancel) { confirmUnblock = nil }
            Button("Unblock") { unblock(peer) }
        } message: { _ in
            Text("You can exchange new messages again. Stopped messages won’t be resent.")
        }
    }

    private func displayName(for peer: UUID) -> String {
        BlockedPeopleCopy.rowTitle(
            contactName: chat.contacts[peer]?.display_name,
            importedName: chat.importedPeers[peer]?.displayName
        )
    }

    private func unblock(_ peer: UUID) {
        guard busyPeer == nil else { return }
        confirmUnblock = nil
        busyPeer = peer
        notice = nil
        Task {
            defer { busyPeer = nil }
            do {
                try await chat.setBlocked(false, peer: peer)
            } catch is CancellationError {} catch {
                notice = String(localized: "Couldn’t confirm the change. Check your connection and try again.")
            }
        }
    }
}

struct ReauthenticationNotice: View {
    let busy: Bool
    let error: String?
    let signIn: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Sign in to reconnect").font(.headline)
            Text("Your saved conversations are still on this device.").font(.body)
            if let error { Text(error).font(.body) }
            Button("Sign in again", action: signIn)
                .buttonStyle(VipiProminentButtonStyle(cornerRadius: 12, verticalPadding: 10))
                .disabled(busy).accessibilityIdentifier("chat-reauthenticate")
        }.padding(16).frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
    }
}

enum FriendInvitation {
    static func message(username: String, url: URL) -> String {
        if let legacy = FriendInvitationLink.username(in: url) {
            return String(
                localized:
                    "Chat with me on Vipi and learn words as we talk. My username is @\(legacy). After signing in, choose New chat and find my username.\n\(url.absoluteString)"
            )
        }
        return String(
            localized:
                "Chat with me on Vipi—just text in your own language. I’m @\(username).\n\(url.absoluteString)"
        )
    }
}
