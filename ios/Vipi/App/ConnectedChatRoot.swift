import SwiftUI
import VipiCore

struct ConnectedChatRoot: View {
    #if DEBUG
    @MainActor struct Qualification {
        let makeChat: (AuthenticationManager, String) throws -> ChatSession
    }
    private let qualification: Qualification?
    init(qualification: Qualification? = nil) {
        if qualification != nil {
            precondition(
                Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa"
                    && (ProcessInfo.processInfo.arguments.contains("-vipi-deletion-root-qa")
                        || ProcessInfo.processInfo.arguments.contains("-vipi-first-month-root-qa")),
                "Owned root qualification only")
        }
        self.qualification = qualification
    }
    #endif
    @Environment(AppState.self) private var state
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.scenePhase) private var scenePhase
    @State private var chat: ChatSession?
    @State private var error: String?
    @State private var replacement: OwnDeviceReplacement?
    @State private var openAttempt = 0
    @State private var confirmingSignOut = false
    @State private var showingGuestClaimSheet = false
    @State private var showingGuestDeleteSheet = false
    @State private var guestClaimClearLoginHint = false

    static func readCachedAccountID(
        for userID: String,
        readKeychain: (String) throws -> Data? = KeychainStore.read(account:)
    ) throws -> UUID? {
        guard let data = try readKeychain("profile-" + userID),
            let cached = try? JSONDecoder().decode(ChatProfile.self, from: data)
        else { return nil }
        return cached.id
    }

    static func cachedAccountID(for userID: String) -> UUID? {
        (try? readCachedAccountID(for: userID)) ?? nil
    }

    static func hasSavedMessageDatabase(
        for account: UUID, shared: URL? = NotificationAccess.root, legacy: URL = NotificationAccess.legacyRoot
    ) -> Bool {
        let accountKey = account.uuidString.lowercased()
        return [shared, legacy].compactMap(\.self).contains { root in
            FileManager.default.fileExists(
                atPath: root.appendingPathComponent(accountKey, isDirectory: true)
                    .appendingPathComponent("messages.sqlite").path)
        }
    }

    static func hasSavedMessageDatabase(
        forUser userID: String?, shared: URL? = NotificationAccess.root,
        legacy: URL = NotificationAccess.legacyRoot
    ) -> Bool {
        guard let userID, let account = cachedAccountID(for: userID) else { return false }
        return hasSavedMessageDatabase(for: account, shared: shared, legacy: legacy)
    }

    private static let installMarkerKey = "vipi-local-install-initialized"

    /// Clears orphaned Keychain credentials (including incomplete-onboarding `"session"` and
    /// stale `"account-deletion"` receipts) after an app delete/reinstall when no local database exists.
    @MainActor static func recoverStaleInstallSessionIfNeeded(
        authentication: AuthenticationManager,
        defaults: UserDefaults = .standard,
        shared: URL? = NotificationAccess.root,
        legacy: URL = NotificationAccess.legacyRoot,
        readKeychain: (String) throws -> Data? = KeychainStore.read(account:)
    ) {
        guard !authentication.pendingProtectedDataReload else { return }
        guard !defaults.bool(forKey: installMarkerKey), shared != nil else {
            defaults.set(true, forKey: installMarkerKey)
            return
        }
        do {
            let deletionData = try readKeychain("account-deletion")
            let userID = authentication.session?.userID
            let profileData: Data? = try userID.flatMap { try readKeychain("profile-" + $0) }
            defaults.set(true, forKey: installMarkerKey)

            if let deletionData {
                let record = try? JSONDecoder().decode(DeletionRecord.self, from: deletionData)
                let hasDeletionDB =
                    record.map {
                        hasSavedMessageDatabase(for: $0.account, shared: shared, legacy: legacy)
                    } ?? false
                if !hasDeletionDB {
                    KeychainStore.delete(account: "account-deletion")
                }
            }

            guard userID != nil else { return }
            if let profileData,
                let cached = try? JSONDecoder().decode(ChatProfile.self, from: profileData),
                hasSavedMessageDatabase(for: cached.id, shared: shared, legacy: legacy)
            {
                return
            }
            recoverOpenFailureSignOut(
                authentication: authentication, shared: shared, legacy: legacy, readKeychain: readKeychain)
        } catch {
            // Keychain read failed (e.g. errSecInteractionNotAllowed before first unlock);
            // preserve the stored session and re-check once Keychain is readable.
        }
    }

    @MainActor static func recoverOpenFailureSignOut(
        authentication: AuthenticationManager, shared: URL? = NotificationAccess.root,
        legacy: URL = NotificationAccess.legacyRoot,
        readKeychain: (String) throws -> Data? = KeychainStore.read(account:)
    ) {
        if let userID = authentication.session?.userID {
            let profileKey = "profile-" + userID
            let data: Data?
            do {
                data = try readKeychain(profileKey)
            } catch {
                // Never wipe session or keys when Keychain is locked or unreadable.
                return
            }
            if let data {
                if let cached = try? JSONDecoder().decode(ChatProfile.self, from: data) {
                    if !hasSavedMessageDatabase(for: cached.id, shared: shared, legacy: legacy) {
                        let accountKey = cached.id.uuidString.lowercased()
                        KeychainStore.delete(account: "messages-" + accountKey)
                        KeychainStore.delete(account: "messages-initializing-" + accountKey)
                        KeychainStore.delete(account: "notification-store-location-" + accountKey)
                        KeychainStore.delete(account: profileKey)
                        if let grant = try? NotificationAccess.grant(), grant.account == cached.id {
                            try? NotificationAccess.revoke()
                        }
                    }
                } else {
                    KeychainStore.delete(account: profileKey)
                }
            }
        }
        authentication.signOutLocally()
    }

    private struct OpenTrigger: Equatable {
        var userID: String?
        var attempt: Int
    }

    private enum RootPhase: Equatable {
        case loading, openFailure, home(ObjectIdentifier), profileSetup(ObjectIdentifier), reconnect(ObjectIdentifier)
    }

    private var rootPhase: RootPhase {
        guard let chat else { return error != nil ? .openFailure : .loading }
        let id = ObjectIdentifier(chat)
        if chat.profile != nil && !chat.needsIdentitySetup { return .home(id) }
        return (chat.needsProfile || chat.needsIdentitySetup) ? .profileSetup(id) : .reconnect(id)
    }

    @ViewBuilder private func openFailureView(message: String) -> some View {
        let hasDatabase = Self.hasSavedMessageDatabase(forUser: authentication.session?.userID)
        ContentUnavailableView {
            Label(
                hasDatabase ? "Your conversations couldn’t be opened" : "Sign in to continue",
                systemImage: "lock.shield")
        } description: {
            Text(message)
        } actions: {
            if authentication.isGuest {
                Button("Save your account") {
                    guestClaimClearLoginHint = false
                    showingGuestClaimSheet = true
                }
                .buttonStyle(.borderedProminent)
                .foregroundStyle(VipiDesign.onHighlight)
                Button("Delete Vipi account", role: .destructive) {
                    showingGuestDeleteSheet = true
                }
                .buttonStyle(.bordered)
                Button("Sign out", role: .destructive) {
                    confirmingSignOut = true
                }
                .buttonStyle(.borderless)
            } else if hasDatabase {
                Button("Try again") {
                    self.error = nil
                    openAttempt += 1
                }
                .buttonStyle(.borderedProminent)
                .foregroundStyle(VipiDesign.onHighlight)
                Button("Sign out", role: .destructive) {
                    confirmingSignOut = true
                }
                .buttonStyle(.bordered)
            } else {
                Button("Sign in again") {
                    self.error = nil
                    Self.recoverOpenFailureSignOut(authentication: authentication)
                }
                .buttonStyle(.borderedProminent)
                .foregroundStyle(VipiDesign.onHighlight)
            }
        }
        .confirmationDialog(
            "Sign out of Vipi?",
            isPresented: $confirmingSignOut, titleVisibility: .visible
        ) {
            Button("Sign out", role: .destructive) {
                self.error = nil
                Self.recoverOpenFailureSignOut(authentication: authentication)
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Your saved conversation file on this device won’t be erased. Signing out lets you sign in again.")
        }
    }

    @ViewBuilder private func pausedBanner(chat: ChatSession) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Chatting is paused").font(.headline)
            Text(
                chat.notice
                    ?? String(
                        localized:
                            "Your saved conversations are available while this device reconnects."
                    )
            )
            .font(.footnote)
            .fixedSize(horizontal: false, vertical: true)
            if let error = authentication.errorMessage {
                Text(error)
                    .font(.footnote)
                    .fixedSize(horizontal: false, vertical: true)
            }
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 16) { pausedBannerActions(chat: chat) }
                VStack(alignment: .leading, spacing: 8) { pausedBannerActions(chat: chat) }
            }
            .disabled(chat.busy || authentication.busy)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.surface)
        .overlay(alignment: .bottom) { Divider().overlay(VipiDesign.separator) }
        .vipiBannerTransition()
    }

    @ViewBuilder private func pausedBannerActions(chat: ChatSession) -> some View {
        if chat.needsDeviceReplacement {
            Button("Review this device") {
                do {
                    replacement = try chat.deviceReplacementCandidate()
                } catch { chat.notice = ChatSession.explanation(error) }
            }.accessibilityIdentifier("device-replacement-review")
        } else {
            Button("Try again") { Task { await chat.start() } }
        }
        Button("Sign in again") { authentication.signIn(expectedUser: chat.userID) }
    }

    @ViewBuilder private var guestRecoveryView: some View {
        GuestExpiredRecoveryCard(
            accountDeleted: authentication.guestFlowState == .accountDeleted,
            onSaveAccount: authentication.guestFlowState == .expired
                ? {
                    guestClaimClearLoginHint = false
                    showingGuestClaimSheet = true
                } : nil,
            onStartFresh: {
                Task {
                    let guestRecord = authentication.guestSession
                    try? closeActiveChatForAccountSwitch()
                    if let guestRecord {
                        await GuestVaultStore.eraseGuestAccountData(
                            account: guestRecord.userID,
                            userID: guestRecord.subject
                        )
                    }
                    authentication.signOutLocally()
                    state.resetForFreshStart()
                }
            },
            onDeleteAccount: authentication.guestFlowState == .expired
                ? { showingGuestDeleteSheet = true } : nil
        )
    }

    private func closeActiveChatForAccountSwitch() throws {
        let active = chat
        chat = nil
        PushNotifications.shared.detach()
        active?.wipeImmersionQuotaForSignOut()
        try active?.close()
    }

    private var collisionSheetItem: Binding<GuestClaimCollision?> {
        Binding(
            get: {
                (showingGuestClaimSheet || authentication.isGuestClaimSheetPresented)
                    ? nil : authentication.pendingGuestClaimCollision
            },
            set: { if $0 == nil { authentication.setPendingGuestClaimCollision(nil) } }
        )
    }

    private func isGuestTerminalState(chat: ChatSession? = nil) -> Bool {
        chat?.guestExpired == true
            || (authentication.isGuest
                && (authentication.guestFlowState == .expired || authentication.guestFlowState == .accountDeleted))
    }

    private func wireGuestSession(_ value: ChatSession, userID: String) {
        value.onGuestMeUpdated = { [weak authentication] profile in
            guard let authentication, authentication.isGuest, authentication.session?.userID == userID else { return }
            authentication.applyGuestMeUpdate(profile)
        }
        value.onGuestCapReached = { [weak authentication] count in
            guard let authentication, authentication.isGuest, authentication.session?.userID == userID else { return }
            authentication.markGuestCapReached(count: count)
        }
        value.onGuestExpired = { [weak authentication] in
            guard let authentication, authentication.isGuest, authentication.session?.userID == userID else { return }
            authentication.markGuestExpired(expectedUserID: userID)
        }
        value.onGuestAccountDeleted = { [weak authentication] in
            guard let authentication, authentication.isGuest, authentication.session?.userID == userID else { return }
            authentication.markGuestAccountDeleted(expectedUserID: userID)
        }
        if authentication.isGuest, let guestRecord = authentication.guestSession,
            guestRecord.subject == userID
        {
            value.configureGuestSession(guestRecord)
        }
    }

    var body: some View {
        ZStack {
            if authentication.isGuest
                && (authentication.guestFlowState == .expired || authentication.guestFlowState == .accountDeleted)
            {
                guestRecoveryView.transition(.opacity)
            } else if let chat {
                activeChatContent(chat)
            } else if let error {
                openFailureView(message: error).transition(.opacity)
            } else {
                ProgressView("Connecting to your chats").transition(.opacity)
            }
        }
        .vipiRootCrossfade(value: rootPhase)
        .modifier(VoiceCallOverlayHostModifier(chat: chat))
        .modifier(
            ImmersionQuotaSheetModifier(
                coordinator: chat?.immersionQuota,
                hostTarget: .root,
                visiblePausedItemIds: { chat?.visiblePausedImmersionIDs() ?? [] }
            )
        )
        .background(VipiDesign.canvas)
        .background { if let owner = chat?.translationOwner { ConversationTranslationTask(immersion: owner) } }
        .task(
            id: "\(state.knownLanguage)-\(state.targetLanguage)-\(state.immersionMode.rawValue)-\(chat?.userID ?? "")"
        ) {
            if let chat {
                await chat.configureTranslation(
                    pair: .init(source: state.knownLanguage, target: state.targetLanguage), mode: state.immersionMode,
                    services: state.translationServices)
            }
        }
        .sheet(item: $replacement) { candidate in
            if let chat { OwnDeviceReplacementView(chat: chat, candidate: candidate) }
        }
        .sheet(isPresented: $showingGuestClaimSheet) {
            OnboardingAccountSheet(claimingGuest: true, clearLoginHint: guestClaimClearLoginHint)
        }
        .sheet(isPresented: $showingGuestDeleteSheet) {
            NavigationStack {
                DeleteAccountView(chat: chat)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("Back") { showingGuestDeleteSheet = false }
                        }
                    }
            }
        }
        .sheet(item: collisionSheetItem) { collision in
            GuestClaimCollisionSheet(
                busy: authentication.busy,
                onSignInExisting: {
                    let captured = collision
                    Task {
                        _ = await authentication.resolveCollisionSignInToExisting(collision: captured)
                    }
                },
                onUseAnotherEmail: {
                    authentication.resolveCollisionUseAnotherEmail(provider: .email, launchBrowser: false)
                    guestClaimClearLoginHint = true
                    showingGuestClaimSheet = true
                }
            )
        }
        .onChange(of: authentication.session?.accessToken) { _, _ in
            if let chat, !isGuestTerminalState(chat: chat), !chat.ready || chat.needsReauthentication {
                Task { await chat.start() }
            }
        }
        .task(id: OpenTrigger(userID: authentication.session?.userID, attempt: openAttempt)) {
            self.error = nil
            PushNotifications.shared.detach()
            try? chat?.close()
            chat = nil
            guard let userID = authentication.session?.userID else { return }
            await NotificationQuickReply.awaitTransientFinish()
            guard !Task.isCancelled else { return }
            do {
                #if DEBUG
                let value =
                    try qualification?.makeChat(authentication, userID)
                    ?? ChatSession(authentication: authentication, userID: userID)
                #else
                let value = try ChatSession(authentication: authentication, userID: userID)
                #endif
                wireGuestSession(value, userID: userID)
                authentication.onCloseActiveChat = {
                    try closeActiveChatForAccountSwitch()
                }
                await value.configureTranslation(
                    pair: .init(source: state.knownLanguage, target: state.targetLanguage), mode: state.immersionMode,
                    services: state.translationServices)
                chat = value
                if !isGuestTerminalState() { await value.start() }
            } catch {
                let hasDatabase = Self.hasSavedMessageDatabase(forUser: userID)
                self.error =
                    hasDatabase
                    ? String(localized: "Your saved data is still here. Please close and reopen Vipi to try again.")
                    : String(
                        localized:
                            "Your previous conversations aren’t on this device anymore. Sign in again to continue."
                    )
            }
        }
        .onDisappear {
            authentication.onCloseActiveChat = nil
            PushNotifications.shared.detach()
            try? chat?.close()
        }
        .onReceive(
            NotificationCenter.default.publisher(for: UIApplication.didReceiveMemoryWarningNotification)
        ) { _ in
            chat?.clearAvatarCache()
            if let chat {
                let activeGroupID: UUID? =
                    if case .group(let gid) = chat.activeConversation { gid } else { nil }
                chat.groups?.handleMemoryWarning(activeGroupID: activeGroupID)
            }
        }
        .task(id: "\(chat?.ready == true && chat?.needsReauthentication == false)-\(chat?.isGuestAccount == true)") {
            chat?.setForeground(scenePhase == .active)
            if let chat, chat.ready && !chat.needsReauthentication {
                if !chat.isGuestAccount {
                    let _ = authentication.consumePostClaimPushRegistrationPending()
                    await PushNotifications.shared.attach(chat)
                }
                if let pending = state.pendingNotificationPreviews,
                    (try? chat.setOutsidePreviews(pending)) != nil,
                    (try? chat.setPreviewsWhileOpen(pending)) != nil
                {
                    state.pendingNotificationPreviews = nil
                }
            }
        }
        .onChange(of: scenePhase) { _, phase in
            handleScenePhaseChange(phase)
        }
    }

    @ViewBuilder
    private func activeChatContent(_ chat: ChatSession) -> some View {
        if chat.profile != nil && !chat.needsIdentitySetup {
            let paused = !chat.ready && !chat.needsReauthentication
            VStack(spacing: 0) {
                VStack(spacing: 0) {
                    if paused { pausedBanner(chat: chat) }
                }
                .frame(maxWidth: .infinity)
                .clipped()
                .background(paused ? VipiDesign.surface : Color.clear, ignoresSafeAreaEdges: .top)
                .vipiBannerAnimation(isPresented: paused, value: paused)

                HomeView(
                    chat: chat,
                    reauthenticate: { authentication.signIn(expectedUser: chat.userID) },
                    authenticationBusy: authentication.busy,
                    authenticationError: authentication.errorMessage,
                    showsPausedBannerInRoot: paused
                )
            }
            .transition(.opacity)
        } else if chat.needsProfile || chat.needsIdentitySetup {
            ProfileSetupView(chat: chat).transition(.opacity)
        } else {
            ContentUnavailableView {
                Label(
                    LocalizedStringKey(chat.busy ? "Connecting to your chats" : "Reconnect to your chats"),
                    systemImage: "bubble.left.and.bubble.right")
            } description: {
                Text(chat.notice ?? "Your conversations stay on your device.")
            } actions: {
                if chat.busy {
                    ProgressView()
                } else {
                    Button("Try again") { Task { await chat.start() } }.buttonStyle(.borderedProminent)
                        .foregroundStyle(VipiDesign.onHighlight)
                    Button("Sign in again") { authentication.signIn(expectedUser: chat.userID) }
                }
            }
            .transition(.opacity)
        }
    }

    private func handleScenePhaseChange(_ phase: ScenePhase) {
        chat?.setForeground(phase == .active)
        if phase == .background {
            chat?.prepareForBackgroundSuspension()
        } else if phase == .active {
            chat?.cancelPendingBackgroundSuspension()
            Task {
                var ranStart = false
                if let chat, !chat.closed {
                    let needsDeviceRecovery = chat.needsDeviceReplacement || chat.hasPendingDeviceReplacement
                    if !chat.ready, !chat.needsProfile, !chat.needsIdentitySetup, !needsDeviceRecovery,
                        !chat.needsReauthentication,
                        !chat.guestExpired, authentication.guestFlowState != .expired,
                        authentication.guestFlowState != .accountDeleted
                    {
                        ranStart = true
                        await chat.start()
                    } else if !chat.guestExpired, authentication.guestFlowState != .expired,
                        authentication.guestFlowState != .accountDeleted
                    {
                        await chat.synchronize()
                    }
                }
                if let chat, !chat.isGuestAccount {
                    await PushNotifications.shared.refresh()
                    if !ranStart, !chat.closed {
                        await chat.verifyServerPushRegistration()
                    }
                }
            }
        }
    }
}

struct ProfileSetupView: View {
    private enum Field: Hashable { case name, username }
    private struct UsernameFeedback {
        var message: String?
        var isError = false
        var isValid = false
        var isServerError = false
    }

    private static let maximumNameLength = SignInProfilePolicy.maximumDisplayNameScalars
    private static let minimumUsernameLength = 3
    private static let maximumUsernameLength = 24
    private static let usernamePattern = "^[a-zA-Z][a-zA-Z0-9_]{2,23}$"
    private static let usernameServerCodes: Set<String> = [
        "username_unavailable", "username_taken", "invalid_username"
    ]
    private static let nameServerCodes: Set<String> = ["invalid_display_name", "display_name_too_long"]

    let chat: ChatSession
    @Environment(AppState.self) private var state
    @Environment(AuthenticationManager.self) private var authentication
    @State private var name: String
    @State private var username: String
    @State private var availability: UsernameAvailabilityResult?
    @State private var nameBlurred = false
    @State private var usernameBlurred = false
    @State private var submittedUsername: String?
    @State private var showDelete = false
    @FocusState private var focusedField: Field?

    init(chat: ChatSession) {
        self.chat = chat
        let initialHandle = HandleGenerator.generate()
        _username = State(initialValue: initialHandle)
        _name = State(
            initialValue: IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
                providerSuggestedName: chat.suggestedDisplayName,
                suggestedHandle: initialHandle
            )
        )
    }

    private var nameScalarCount: Int { name.unicodeScalars.count }
    private var nameValid: Bool {
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && nameScalarCount <= Self.maximumNameLength
    }
    private var usernameValid: Bool {
        username.range(of: Self.usernamePattern, options: .regularExpression) != nil
    }
    private var valid: Bool {
        nameValid && usernameValid && availability?.available != false
    }

    private var nameError: String? {
        if nameScalarCount > Self.maximumNameLength {
            return String(
                localized: "Name is too long (\(nameScalarCount)/\(Self.maximumNameLength) characters max).")
        }
        if nameBlurred && name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return String(localized: "Enter your name.")
        }
        if let code = chat.lastProfileErrorCode, Self.nameServerCodes.contains(code), let notice = chat.notice {
            return notice
        }
        return nil
    }

    private var usernameFeedback: UsernameFeedback {
        let serverApplies =
            submittedUsername == nil
            || username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == submittedUsername
        let serverNotice = serverApplies ? chat.notice : nil
        let serverCode = serverApplies ? chat.lastProfileErrorCode : nil

        if username.hasPrefix("@") {
            return .init(message: String(localized: "Enter your username without @."), isError: true)
        }
        if username.contains(where: { $0.isWhitespace || $0.isNewline }) {
            return .init(message: String(localized: "Usernames can’t contain spaces."), isError: true)
        }
        if username.unicodeScalars.contains(where: { !Self.isAllowedUsernameScalar($0) }) {
            return .init(
                message: String(localized: "Use only English letters (A–Z), numbers, and underscores (_)."),
                isError: true)
        }
        if let first = username.unicodeScalars.first, !Self.isAsciiLetter(first) {
            return .init(message: String(localized: "Start with an English letter (A–Z)."), isError: true)
        }
        if username.count > Self.maximumUsernameLength {
            return .init(
                message: String(
                    localized: "Username is too long (\(username.count)/\(Self.maximumUsernameLength) characters max)."
                ),
                isError: true)
        }
        if let code = serverCode, Self.usernameServerCodes.contains(code), let notice = serverNotice {
            return .init(message: notice, isError: true, isServerError: true)
        }
        if usernameBlurred && username.isEmpty {
            return .init(message: String(localized: "Enter a username (3–24 characters)."), isError: true)
        }
        if username.count >= 1 && username.count < Self.minimumUsernameLength {
            if usernameBlurred {
                return .init(
                    message: String(
                        localized:
                            "Username is too short — use at least \(Self.minimumUsernameLength) characters (\(username.count)/\(Self.maximumUsernameLength))."
                    ),
                    isError: true)
            }
            return .init(
                message: String(
                    localized:
                        "Keep typing — at least \(Self.minimumUsernameLength) characters (\(username.count)/\(Self.maximumUsernameLength))"
                ))
        }
        if usernameValid, let availability, !availability.available {
            let message: String
            switch availability.reason {
            case .taken:
                message = String(localized: "Already taken")
            case .reserved:
                message = String(localized: "That username is reserved. Try another.")
            case .invalid, .ok:
                message = String(localized: "Use only English letters (A–Z), numbers, and underscores (_).")
            }
            return .init(message: message, isError: true, isServerError: true)
        }
        if usernameValid {
            if availability?.available == true {
                return .init(message: String(localized: "Available"), isValid: true)
            }
            return .init(isValid: true)
        }
        return .init()
    }

    private var serverErrorBanner: String? {
        guard let notice = chat.notice else { return nil }
        let serverAppliesToCurrentUsername =
            submittedUsername == nil
            || username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == submittedUsername
        if let code = chat.lastProfileErrorCode, Self.usernameServerCodes.contains(code),
            !serverAppliesToCurrentUsername
        {
            return nil
        }
        return notice
    }

    private static func isAsciiLetter(_ scalar: UnicodeScalar) -> Bool {
        ("a"..."z").contains(scalar) || ("A"..."Z").contains(scalar)
    }

    private static func isAllowedUsernameScalar(_ scalar: UnicodeScalar) -> Bool {
        isAsciiLetter(scalar) || ("0"..."9").contains(scalar) || scalar == "_"
    }

    private func fieldBorderColor(isError: Bool, isFocused: Bool) -> Color {
        if isError { return VipiDesign.destructive }
        if isFocused { return VipiDesign.focus }
        return VipiDesign.outline
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                VipiMark(size: 50)
                IntroHeading(
                    title: "Set up your profile",
                    detail: "Choose your display name and username.")
                VStack(alignment: .leading, spacing: 14) {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            TextField(
                                "Display name", text: $name,
                                prompt: Text("Display name").foregroundStyle(VipiDesign.secondary)
                            )
                            .textContentType(.name).focused($focusedField, equals: .name)
                            .accessibilityIdentifier("profile-name")
                            if !name.isEmpty || nameError != nil {
                                Text("\(nameScalarCount)/\(Self.maximumNameLength)")
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(
                                        nameScalarCount > Self.maximumNameLength
                                            ? VipiDesign.destructive : VipiDesign.secondary)
                            }
                        }
                        .padding(16)
                        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16).strokeBorder(
                                fieldBorderColor(isError: nameError != nil, isFocused: focusedField == .name),
                                lineWidth: nameError != nil || focusedField == .name ? 1.5 : 1)
                        )
                        if let nameError {
                            Label(nameError, systemImage: "exclamationmark.circle.fill")
                                .font(.footnote).foregroundStyle(VipiDesign.destructive)
                                .fixedSize(horizontal: false, vertical: true)
                                .accessibilityIdentifier("profile-name-error")
                                .vipiValidationErrorTransition()
                        }
                    }
                    .vipiValidationErrorAnimation(hasError: nameError != nil, value: nameError)
                    .vipiValidationErrorFeedback(trigger: nameError) { $0 != nil }

                    VStack(alignment: .leading, spacing: 6) {
                        HStack(spacing: 6) {
                            Text("@").foregroundStyle(VipiDesign.secondary)
                            TextField(
                                "Username", text: $username,
                                prompt: Text("Username").foregroundStyle(VipiDesign.secondary)
                            )
                            .textInputAutocapitalization(.never).autocorrectionDisabled().textContentType(.username)
                            .focused($focusedField, equals: .username)
                            .accessibilityIdentifier("profile-username")
                            Group {
                                if usernameFeedback.isValid {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundStyle(VipiDesign.highlight)
                                        .accessibilityHidden(true)
                                } else if usernameFeedback.isError {
                                    Image(systemName: "exclamationmark.circle.fill")
                                        .foregroundStyle(VipiDesign.destructive)
                                        .accessibilityHidden(true)
                                }
                            }
                            .contentTransition(.symbolEffect(.replace))
                            .vipiAnimation(
                                VipiMotion.bouncyMicro, reduced: VipiMotion.reducedFade,
                                value: "\(usernameFeedback.isValid)-\(usernameFeedback.isError)"
                            )
                            Text("\(username.count)/\(Self.maximumUsernameLength)")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(
                                    username.count > Self.maximumUsernameLength
                                        ? VipiDesign.destructive : VipiDesign.secondary)
                            Button {
                                username = HandleGenerator.generate(excluding: username)
                                usernameBlurred = false
                                if let code = chat.lastProfileErrorCode, Self.usernameServerCodes.contains(code) {
                                    chat.clearProfileNotice()
                                }
                            } label: {
                                Image(systemName: "shuffle")
                                    .font(.body.weight(.medium))
                                    .foregroundStyle(VipiDesign.accent)
                                    .frame(minWidth: 36, minHeight: 36)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Shuffle username")
                            .accessibilityIdentifier("profile-username-shuffle")
                        }
                        .padding(16)
                        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16).strokeBorder(
                                fieldBorderColor(
                                    isError: usernameFeedback.isError, isFocused: focusedField == .username),
                                lineWidth: usernameFeedback.isError || focusedField == .username ? 1.5 : 1)
                        )
                        if let message = usernameFeedback.message {
                            Text(message)
                                .font(.footnote)
                                .foregroundStyle(
                                    usernameFeedback.isError
                                        ? VipiDesign.destructive
                                        : (usernameFeedback.isValid ? VipiDesign.highlight : VipiDesign.secondary)
                                )
                                .fixedSize(horizontal: false, vertical: true)
                                .accessibilityIdentifier("profile-username-error")
                                .vipiValidationErrorTransition()
                        }
                    }
                    .vipiValidationErrorAnimation(
                        hasError: usernameFeedback.isError, value: usernameFeedback.message
                    )
                    .vipiValidationErrorFeedback(
                        trigger: usernameFeedback.isError ? usernameFeedback.message : nil
                    ) { $0 != nil }
                }
                .onChange(of: focusedField) { previous, current in
                    if previous == .name && current != .name { nameBlurred = true }
                    if previous == .username && current != .username { usernameBlurred = true }
                }
                .onChange(of: name) { _, _ in
                    if let code = chat.lastProfileErrorCode, Self.nameServerCodes.contains(code) {
                        chat.clearProfileNotice()
                    }
                }
                .onChange(of: username) { _, _ in
                    availability = nil
                    if let code = chat.lastProfileErrorCode, Self.usernameServerCodes.contains(code) {
                        chat.clearProfileNotice()
                    }
                }
                .task(id: username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()) {
                    let candidate = username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                    guard candidate.range(of: Self.usernamePattern, options: .regularExpression) != nil else {
                        availability = nil
                        return
                    }
                    try? await Task.sleep(for: .milliseconds(300))
                    guard !Task.isCancelled else { return }
                    let result = await chat.checkUsernameAvailability(candidate)
                    guard !Task.isCancelled else { return }
                    if username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == candidate {
                        availability = result
                    }
                }
                if !usernameValid && usernameFeedback.message == nil {
                    Text("Letters, numbers, or underscores (3–24)")
                        .font(.footnote).foregroundStyle(VipiDesign.secondary)
                        .accessibilityIdentifier("profile-username-guidance")
                }
                VStack(spacing: 0) {
                    serverErrorBannerSection
                }
                .vipiValidationErrorAnimation(hasError: serverErrorBanner != nil, value: serverErrorBanner)
                .vipiValidationErrorFeedback(trigger: serverErrorBanner) { $0 != nil }
                if chat.needsReauthentication {
                    ReauthenticationNotice(
                        busy: authentication.busy,
                        error: authentication.errorMessage,
                        signIn: { authentication.signIn(expectedUser: chat.userID) }
                    )
                    .accessibilityIdentifier("profile-reauthenticate-card")
                }
                submitButtonSection
                profileFooterSection
            }.padding(28).frame(maxWidth: 560).frame(maxWidth: .infinity)
        }.clipped().background(VipiDesign.canvas).scrollDismissesKeyboard(.interactively)
            .sheet(isPresented: $showDelete) {
                NavigationStack {
                    DeleteAccountView(chat: chat)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) { Button("Back") { showDelete = false } }
                        }
                }
            }
    }

    @ViewBuilder private var serverErrorBannerSection: some View {
        if let notice = serverErrorBanner {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundStyle(VipiDesign.destructive)
                Text(notice)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.destructive)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("profile-error")
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiDesign.destructive.opacity(0.10), in: RoundedRectangle(cornerRadius: 14))
            .overlay(
                RoundedRectangle(cornerRadius: 14).strokeBorder(
                    VipiDesign.destructive.opacity(0.4), lineWidth: 1)
            )
            .vipiValidationErrorTransition()
        }
    }

    private var submitButtonSection: some View {
        Button {
            nameBlurred = true
            usernameBlurred = true
            submittedUsername = username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            Task {
                if chat.needsIdentitySetup {
                    _ = await chat.completeIdentity(username: username, name: name)
                } else {
                    await chat.createProfile(username: username, name: name)
                }
            }
        } label: {
            HStack {
                Spacer()
                if chat.busy {
                    ProgressView().tint(VipiDesign.onHighlight)
                } else {
                    Text("Continue").fontWeight(.semibold)
                }
                Spacer()
            }.padding(.vertical, 4)
        }.buttonStyle(VipiProminentButtonStyle()).disabled(!valid || chat.busy || chat.needsReauthentication)
            .accessibilityIdentifier("profile-submit")
    }

    private var profileFooterSection: some View {
        HStack(spacing: 16) {
            Button("Sign out") { signOutFromProfileSetup() }
                .foregroundStyle(VipiDesign.secondary)
                .disabled(chat.busy || authentication.busy)
                .accessibilityIdentifier("profile-sign-out")
            Spacer()
            Button("Delete Vipi account", role: .destructive) { showDelete = true }.foregroundStyle(
                VipiDesign.destructiveText
            ).disabled(chat.busy)
        }
    }

    private func signOutFromProfileSetup() {
        guard !authentication.busy else { return }
        let sessionToClose = chat
        let auth = authentication
        let appState = state
        let startGeneration = auth.currentSessionGeneration()
        auth.setAuthBusy(true)
        Task { @MainActor in
            defer { auth.setAuthBusy(false) }
            await sessionToClose.unregisterPushBestEffort(timeoutSeconds: 2.5)
            guard auth.currentSessionGeneration() == startGeneration else {
                PushNotifications.shared.detachIfMatching(sessionToClose)
                PushKitBridge.shared.detachIfMatching(sessionToClose)
                try? sessionToClose.close()
                return
            }
            PushNotifications.shared.detach(forcePushKitDetach: true)
            PushNotifications.shared.clearInboxPresentation()
            appState.invitationUsername = nil
            appState.pendingNotificationPreviews = nil
            appState.invitations.cancel()
            sessionToClose.wipeImmersionQuotaForSignOut()
            try? sessionToClose.close()
            ConnectedChatRoot.recoverOpenFailureSignOut(authentication: auth)
        }
    }
}
