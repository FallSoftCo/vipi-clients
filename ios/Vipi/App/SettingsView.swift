import SwiftUI
import VipiCore

struct SettingsView: View {
    @State private var inviteDraft: InviteDraft?
    @State private var inviteCreation: Task<Void, Never>?
    @State private var inviteFailed = false
    @State private var showingPrivacy = false
    @State private var showingTour = false
    @State private var showingPlaceStudio = false
    @State private var showingSoundPicker = false
    @State private var showingEtiquetteWizard = false
    @State private var editingDisplayName = false
    @State private var editingUsername = false
    @State private var showingGuestClaimSheet = false
    @State private var confirmingGuestSignOut = false
    @State private var sharePracticeLanguage = true
    @State private var shareLocalTime = true
    @State private var installedPackCount = 0
    var chat: ChatSession? = nil
    @Environment(AppState.self) private var state
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    private let bentoColumns = [
        GridItem(.flexible(), spacing: SpatialSettingsStudioMetrics.gridSpacing),
        GridItem(.flexible(), spacing: SpatialSettingsStudioMetrics.gridSpacing)
    ]

    var body: some View {
        @Bindable var state = state
        let rhythm = MeSpaceStore.activeInstanceOrNull()?.horizonRhythm ?? MeHorizonRhythmConfig()
        let activeTheme = MeSpaceStore.activeInstanceOrNull()?.activeTheme ?? .guavaCream
        let themeColors = activeTheme.resolvedForAppearance(
            darkMode: colorScheme == .dark, sanctuaryDesaturated: false
        )
        let schedule = chat?.localRoutineSchedule()
        let wakeMin = schedule?.blocks.first(where: { $0.kind == .downtime })?.endMin ?? rhythm.wakeMinuteOfDay
        let sleepMin = schedule?.blocks.first(where: { $0.kind == .downtime })?.startMin ?? rhythm.sleepStartMinute
        let placeLabel =
            MeSpaceStore.activeInstanceOrNull()?.effectiveHorizonPlaceDisplayName()
            ?? PlaceAndRitualsPolicy.shortBuildingName(for: rhythm)

        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                if let profile = chat?.profile {
                    identityCard(profile: profile)
                }

                SpatialTuneVipiHeroCard(
                    wakeMinute: wakeMin,
                    sleepMinute: sleepMin,
                    placeLabel: placeLabel.isEmpty ? String(localized: "Horizon") : placeLabel
                ) {
                    if chat != nil {
                        showingEtiquetteWizard = true
                    } else if MeSpaceStore.activeInstanceOrNull() != nil {
                        showingPlaceStudio = true
                    }
                }

                bentoStudioGrid(
                    state: state,
                    themeColors: themeColors,
                    placeLabel: placeLabel,
                    wakeMin: wakeMin,
                    sleepMin: sleepMin
                )

                if inviteFailed {
                    Text("Couldn’t create an invitation. Try again.")
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(VipiDesign.destructiveText)
                        .padding(.horizontal, 4)
                }

                NeuralVoiceSettingsRow()

                if let quota = chat?.immersionQuota, !authentication.isGuest, chat?.isGuestAccount != true {
                    SpatialUnlimitedImmersionCard(coordinator: quota)
                }

                appearanceCard(state: state)
                privacyVaultCard(state: state)

                if let chat, !chat.blockedPeers.isEmpty {
                    BlockedPeopleCard(chat: chat)
                }

                tourAndHelpRow
                SpatialAboutVipiCard()

                if let chat, !authentication.isGuest {
                    fullAccountVaultCard(chat: chat)
                }
                if authentication.isGuest {
                    guestAccountVaultCard
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 32)
        }
        .background(VipiDesign.canvas.ignoresSafeArea())
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(VipiDesign.canvas, for: .navigationBar)
        .toolbarBackground(.visible, for: .navigationBar)
        .sheet(isPresented: $showingGuestClaimSheet) {
            OnboardingAccountSheet(claimingGuest: true)
        }
        .fullScreenCover(isPresented: $showingPlaceStudio) {
            if let meStore = MeSpaceStore.activeInstanceOrNull() {
                PlaceAndRitualsStudioSheet(
                    meStore: meStore,
                    mirrorVault: MirrorLocalVault.shared,
                    chat: chat
                )
            }
        }
        .fullScreenCover(isPresented: $showingSoundPicker) {
            if let chat {
                CustomSoundPickerSheet(chat: chat, mode: .ownSlot(.message))
            }
        }
        .fullScreenCover(isPresented: $showingEtiquetteWizard) {
            if let chat {
                NavigationStack {
                    CharacterEtiquetteWizardView(chat: chat, onFinished: { showingEtiquetteWizard = false })
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) {
                                Button("Close") { showingEtiquetteWizard = false }
                            }
                        }
                }
            }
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
        .task(id: "\(chat?.feedbackVault?.account.uuidString ?? "")-\(chat?.revision ?? 0)") {
            sharePracticeLanguage = PeerLearningStore.isGlobalSharingEnabled(in: chat?.feedbackVault)
            shareLocalTime = PeerTimezoneStore.isSharingEnabled(in: chat?.feedbackVault)
            installedPackCount =
                BergamotCatalogParser.supportedPackCodes.filter {
                    BergamotPackStore.shared.isInstalled($0)
                }.count
        }
    }

    private func identityCard(profile: ChatProfile) -> some View {
        SpatialStudioCard {
            HStack(spacing: 12) {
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
            if let chat, !authentication.isGuest {
                Divider().overlay(VipiDesign.separator)
                HStack(spacing: 12) {
                    AvatarEditor(chat: chat, account: profile.id)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(VipiDesign.ink)
                    Spacer(minLength: 8)
                    Button {
                        editingUsername = true
                    } label: {
                        Text(verbatim: "@" + profile.username)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                            .truncationMode(.tail)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(VipiDesign.canvas, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("settings-change-username")
                    .sheet(isPresented: $editingUsername) { ChangeUsernameSheet(chat: chat) }
                }
            }
        }
    }

    private func bentoStudioGrid(
        state: AppState,
        themeColors: MeThemeResolvedColors,
        placeLabel: String,
        wakeMin: Int,
        sleepMin: Int
    ) -> some View {
        LazyVGrid(columns: bentoColumns, spacing: SpatialSettingsStudioMetrics.gridSpacing) {
            // 1. Immersion Lens (1-tap live toggle)
            ImmersionLensBentoTile(mode: state.immersionMode) {
                state.immersionMode = state.immersionMode.next
            }
            .sensoryFeedback(VipiHaptics.selection, trigger: state.immersionMode)

            // 2. Place, Building & Sky
            Button {
                VipiHaptics.selectionChanged()
                if MeSpaceStore.activeInstanceOrNull() != nil {
                    showingPlaceStudio = true
                }
            } label: {
                SpatialBentoTile(
                    title: String(localized: "Place & Sky"),
                    subtitle: placeLabel.isEmpty ? String(localized: "Your Horizon") : placeLabel
                ) {
                    MiniHorizonPlaceSwatch(palette: themeColors.horizonSky)
                }
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("settings-place-studio-tile")

            // 3. Set your routine wizard
            if chat != nil {
                Button {
                    VipiHaptics.selectionChanged()
                    showingEtiquetteWizard = true
                } label: {
                    SpatialBentoTile(
                        title: String(localized: "Set your routine"),
                        subtitle:
                            "\(CharacterEtiquetteWizardPolicy.formatClock(wakeMin))–\(CharacterEtiquetteWizardPolicy.formatClock(sleepMin))"
                    ) {
                        StudioTileIconBadge(systemImage: "moon.stars.fill", tint: .indigo)
                    }
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("settings-etiquette-tile")
            }

            // 4. Soundscapes
            if let chat {
                let soundSummary = CustomSoundLabels.summary(for: chat.ownCustomSound(slot: .message)?.wire)
                Button {
                    VipiHaptics.selectionChanged()
                    showingSoundPicker = true
                } label: {
                    SpatialBentoTile(
                        title: String(localized: "Soundscapes"),
                        subtitle: soundSummary
                    ) {
                        SoundWaveMotifBadge()
                    }
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("settings-soundscapes-tile")
            }

            // 5. Offline Language & Grammar Packs
            NavigationLink {
                LanguageDownloadView()
            } label: {
                SpatialBentoTile(
                    title: String(localized: "Language Packs"),
                    subtitle: String(localized: "Offline translation"),
                    badgeText: installedPackCount > 0 ? "\(installedPackCount)" : nil
                ) {
                    StudioTileIconBadge(systemImage: "character.book.closed.fill", tint: VipiDesign.highlight)
                }
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("language-settings-link")

            // 6. Notifications & Delivery
            if let chat {
                NavigationLink {
                    NotificationSettingsView(chat: chat)
                } label: {
                    SpatialBentoTile(
                        title: String(localized: "Notifications"),
                        subtitle: chat.previewsOutsideApp
                            ? String(localized: "Previews on") : String(localized: "Private banners")
                    ) {
                        StudioTileIconBadge(systemImage: "bell.badge.fill", tint: VipiDesign.highlight)
                    }
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("settings-notifications-tile")
            }

            // 7. Encrypted Backup & Vault
            if let chat {
                NavigationLink {
                    HistoryBackupView(chat: chat)
                } label: {
                    SpatialBentoTile(
                        title: String(localized: "Encrypted Vault"),
                        subtitle: String(localized: "Backup & keys")
                    ) {
                        StudioTileIconBadge(systemImage: "lock.shield.fill", tint: VipiDesign.highlight)
                    }
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("settings-backup-tile")
            }

            // 8. Invite a Friend (with #from=<FirstName>)
            Button(action: triggerInvite) {
                SpatialBentoTile(
                    title: String(localized: "Invite a Friend"),
                    subtitle: inviteCreation != nil
                        ? String(localized: "Creating link…") : String(localized: "Share your link")
                ) {
                    StudioTileIconBadge(systemImage: "square.and.arrow.up.fill", tint: VipiDesign.highlight)
                }
            }
            .buttonStyle(VipiPressStyle())
            .disabled(inviteCreation != nil)
            .accessibilityIdentifier("settings-invite-friend")
            .popover(item: $inviteDraft) {
                SystemInviteComposer(draft: $0).presentationCompactAdaptation(.sheet)
            }
            .onDisappear { inviteCreation?.cancel() }
        }
    }

    private func appearanceCard(state: AppState) -> some View {
        @Bindable var state = state
        return SpatialStudioCard {
            Text("Appearance")
                .font(.caption.weight(.bold))
                .foregroundStyle(VipiDesign.secondary)
            SettingsAppearancePillStrip(appearance: $state.appearance)
                .sensoryFeedback(VipiHaptics.selection, trigger: state.appearance)
            Divider().overlay(VipiDesign.separator)
            Toggle("Animate conversation background", isOn: $state.animateConversationBackground)
                .font(.subheadline.weight(.medium))
                .tint(VipiDesign.highlight)
                .accessibilityIdentifier("settings-conversation-motion")
        }
    }

    private func privacyVaultCard(state: AppState) -> some View {
        @Bindable var state = state
        return SpatialStudioCard {
            Button {
                showingPrivacy = true
            } label: {
                VStack(spacing: 8) {
                    PrivacyPromiseMark(maxWidth: 280).accessibilityHidden(true)
                    HStack(spacing: 6) {
                        Text("FallSoft’s privacy promise")
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(VipiDesign.ink)
                        Image(systemName: "chevron.forward")
                            .font(.caption.bold())
                            .foregroundStyle(VipiDesign.secondary)
                            .accessibilityHidden(true)
                    }
                }
                .padding(.vertical, 6)
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityValue("FallSoft’s privacy mark")
            .accessibilityIdentifier("settings-privacy-promise")

            if let vault = chat?.feedbackVault {
                Divider().overlay(VipiDesign.separator)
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
                Divider().overlay(VipiDesign.separator)
                PaymentProfileSettingsRow(chat: chat)
            }
            if AppState.supportsOfflineVoiceCaptionsOS {
                Divider().overlay(VipiDesign.separator)
                Toggle("On-device voice captions", isOn: $state.voiceNoteCaptionsEnabled)
                    .font(.subheadline.weight(.medium))
                    .tint(VipiDesign.highlight)
                    .accessibilityIdentifier("settings-voice-captions")
                    .sensoryFeedback(VipiHaptics.selection, trigger: state.voiceNoteCaptionsEnabled)
                    .onChange(of: state.voiceNoteCaptionsEnabled) { _, enabled in
                        if !enabled {
                            let vaultRef = chat?.vault
                            Task { await VoiceTranscriptCoordinator.shared.purgeAll(vault: vaultRef) }
                        }
                    }
                Text(
                    "Create optional captions for voice messages strictly on this device. Audio never leaves your phone."
                )
                .font(.caption)
                .foregroundStyle(VipiDesign.secondary)
            }
        }
    }

    private var tourAndHelpRow: some View {
        HStack(spacing: SpatialSettingsStudioMetrics.gridSpacing) {
            Button {
                showingTour = true
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "sparkles")
                        .foregroundStyle(VipiDesign.highlight)
                        .accessibilityHidden(true)
                    Text("Tour Vipi")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                }
                .frame(maxWidth: .infinity, minHeight: 50)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(VipiDesign.separator, lineWidth: 1)
                )
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("settings-tour-vipi")

            NavigationLink {
                NativeHelpView()
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "questionmark.circle")
                        .foregroundStyle(VipiDesign.highlight)
                        .accessibilityHidden(true)
                    Text("help_title", tableName: "NativeHelp")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                }
                .frame(maxWidth: .infinity, minHeight: 50)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(VipiDesign.separator, lineWidth: 1)
                )
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("settings-help")
        }
    }

    private func fullAccountVaultCard(chat: ChatSession) -> some View {
        SpatialStudioCard(strokeColor: VipiDesign.destructiveText.opacity(0.28)) {
            Text("Account Vault")
                .font(.caption.weight(.bold))
                .foregroundStyle(VipiDesign.secondary)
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
                    Text(error).font(.caption).foregroundStyle(VipiDesign.secondary)
                }
                Divider().overlay(VipiDesign.separator)
            }
            NavigationLink {
                DeleteAccountView(chat: chat)
            } label: {
                HStack {
                    Text("Delete Vipi account")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.destructiveText)
                    Spacer()
                    Image(systemName: "chevron.forward")
                        .font(.caption.bold())
                        .foregroundStyle(VipiDesign.destructiveText.opacity(0.75))
                        .accessibilityHidden(true)
                }
                .frame(minHeight: 40)
            }
        }
    }

    private var guestAccountVaultCard: some View {
        let count = chat?.guestOutboundCount ?? authentication.guestSession?.outboundCount ?? 0
        let cap =
            chat?.guestOutboundCap ?? authentication.guestSession?.outboundCap ?? GuestProtocol.outboundMessageCap
        return SpatialStudioCard(strokeColor: VipiDesign.destructiveText.opacity(0.28)) {
            Text("Account Vault")
                .font(.caption.weight(.bold))
                .foregroundStyle(VipiDesign.secondary)
            Text("\(min(max(1, cap), max(0, count))) of \(max(1, cap)) starter messages")
                .font(.caption.monospacedDigit())
                .foregroundStyle(VipiDesign.secondary)
            Button("Create your account") { showingGuestClaimSheet = true }
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
                .accessibilityIdentifier("settings-guest-save-account")
            Divider().overlay(VipiDesign.separator)
            NavigationLink {
                DeleteAccountView(chat: chat)
            } label: {
                Text("Delete Vipi account")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.destructiveText)
                    .frame(maxWidth: .infinity, minHeight: 38, alignment: .leading)
            }
            .accessibilityIdentifier("settings-guest-delete-account")
            Button("Sign out", role: .destructive) { confirmingGuestSignOut = true }
                .font(.subheadline.weight(.semibold))
                .frame(maxWidth: .infinity, minHeight: 38, alignment: .leading)
                .accessibilityIdentifier("settings-guest-sign-out")
        }
    }

    private func identityHeader(profile: ChatProfile, chat: ChatSession?, showEditAffordance: Bool) -> some View {
        HStack(spacing: 12) {
            ContactAvatar(
                peer: profile.id, name: profile.display_name, size: 50,
                jpeg: chat?.cachedAvatar(profile.id)
            )
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(profile.display_name)
                        .font(.headline)
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(1)
                        .minimumScaleFactor(0.82)
                    if showEditAffordance {
                        Image(systemName: "pencil")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(VipiDesign.secondary)
                    }
                }
                Text("@" + profile.username)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
                    .textSelection(.enabled)
            }
            Spacer(minLength: 0)
        }
        .contentShape(Rectangle())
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
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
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
