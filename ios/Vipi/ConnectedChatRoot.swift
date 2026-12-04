import SwiftUI

struct ConnectedChatRoot: View {
    #if DEBUG
    @MainActor struct Qualification {
        let makeChat: (AuthenticationManager, String) throws -> ChatSession
        let makeSubscriptions: (AuthenticationManager, String, UUID) throws -> SubscriptionStore
        let makeBotOwner: (UUID?) -> BotConversationOwner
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
    @State private var subscriptions: SubscriptionStore?
    @State private var botOwner = BotConversationOwner()
    @State private var error: String?
    @State private var replacement: OwnDeviceReplacement?
    @State private var showReplacement = false
    @State private var openAttempt = 0
    @State private var confirmingSignOut = false

    static func cachedAccountID(for userID: String) -> UUID? {
        guard let data = try? KeychainStore.read(account: "profile-" + userID),
            let cached = try? JSONDecoder().decode(ChatProfile.self, from: data)
        else { return nil }
        return cached.id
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

    /// Clears orphaned Keychain credentials after an app delete/reinstall when no local database exists yet.
    @MainActor static func recoverStaleInstallSessionIfNeeded(
        authentication: AuthenticationManager,
        defaults: UserDefaults = .standard,
        shared: URL? = NotificationAccess.root,
        legacy: URL = NotificationAccess.legacyRoot
    ) {
        defer { defaults.set(true, forKey: installMarkerKey) }
        guard !defaults.bool(forKey: installMarkerKey),
            shared != nil,
            let userID = authentication.session?.userID,
            !hasSavedMessageDatabase(forUser: userID, shared: shared, legacy: legacy)
        else { return }
        recoverOpenFailureSignOut(authentication: authentication, shared: shared, legacy: legacy)
    }

    @MainActor static func recoverOpenFailureSignOut(
        authentication: AuthenticationManager, shared: URL? = NotificationAccess.root,
        legacy: URL = NotificationAccess.legacyRoot
    ) {
        defer { authentication.signOutLocally() }
        guard let userID = authentication.session?.userID else { return }
        let profileKey = "profile-" + userID
        guard let data = try? KeychainStore.read(account: profileKey) else { return }
        guard let cached = try? JSONDecoder().decode(ChatProfile.self, from: data) else {
            KeychainStore.delete(account: profileKey)
            return
        }
        guard !hasSavedMessageDatabase(for: cached.id, shared: shared, legacy: legacy) else { return }
        let accountKey = cached.id.uuidString.lowercased()
        KeychainStore.delete(account: "messages-" + accountKey)
        KeychainStore.delete(account: "messages-initializing-" + accountKey)
        KeychainStore.delete(account: "notification-store-location-" + accountKey)
        KeychainStore.delete(account: profileKey)
        if let grant = try? NotificationAccess.grant(), grant.account == cached.id {
            try? NotificationAccess.revoke()
        }
    }

    private struct OpenTrigger: Equatable {
        var userID: String?
        var attempt: Int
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
            if hasDatabase {
                Button("Try again") {
                    self.error = nil
                    openAttempt += 1
                }
                .buttonStyle(.borderedProminent)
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

    var body: some View {
        Group {
            if let chat {
                if chat.profile != nil {
                    HomeView(
                        chat: chat, subscriptions: subscriptions, botOwner: botOwner,
                        reauthenticate: { authentication.signIn(expectedUser: chat.userID) },
                        authenticationBusy: authentication.busy, authenticationError: authentication.errorMessage
                    )
                    .safeAreaInset(edge: .top) {
                        if !chat.ready && !chat.needsReauthentication {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("Chatting is paused").font(.headline)
                                Text(
                                    chat.notice
                                        ?? "Your saved conversations are available while this device reconnects."
                                ).font(.footnote)
                                if let error = authentication.errorMessage { Text(error).font(.footnote) }
                                HStack {
                                    if chat.needsDeviceReplacement {
                                        Button("Review this device") {
                                            do {
                                                replacement = try chat.deviceReplacementCandidate()
                                                showReplacement = true
                                            } catch { self.error = ChatSession.explanation(error) }
                                        }.accessibilityIdentifier("device-replacement-review")
                                    } else {
                                        Button("Try again") { Task { await chat.start() } }
                                    }
                                    Button("Sign in again") { authentication.signIn(expectedUser: chat.userID) }
                                }.disabled(chat.busy || authentication.busy)
                            }.padding(16).frame(maxWidth: .infinity, alignment: .leading).background(VipiDesign.surface)
                        }
                    }
                } else if chat.needsProfile {
                    ProfileSetupView(chat: chat)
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
                }
            } else if let error {
                openFailureView(message: error)
            } else {
                ProgressView("Connecting to your chats")
            }
        }
        .background(VipiDesign.canvas)
        .background { if let owner = chat?.translationOwner { ConversationTranslationTask(immersion: owner) } }
        .task(
            id: "\(state.knownLanguage)-\(state.targetLanguage)-\(state.immersionMode.rawValue)-\(chat?.userID ?? "")"
        ) {
            if let chat {
                await chat.configureTranslation(
                    pair: .init(source: state.knownLanguage, target: state.targetLanguage), mode: state.immersionMode,
                    services: state.translationServices)
                botOwner.useTranslation(chat.translationOwner)
            }
        }
        .sheet(isPresented: $showReplacement) {
            if let chat, let replacement { OwnDeviceReplacementView(chat: chat, candidate: replacement) }
        }
        .onChange(of: authentication.session?.accessToken) { _, _ in
            if let chat, !chat.ready || chat.needsReauthentication { Task { await chat.start() } }
        }
        .task(id: OpenTrigger(userID: authentication.session?.userID, attempt: openAttempt)) {
            self.error = nil
            try? botOwner.close()
            #if DEBUG
            botOwner = qualification?.makeBotOwner(nil) ?? BotConversationOwner()
            #else
            botOwner = BotConversationOwner()
            #endif
            subscriptions?.close()
            subscriptions = nil
            PushNotifications.shared.detach()
            try? chat?.close()
            chat = nil
            guard let userID = authentication.session?.userID else { return }
            do {
                #if DEBUG
                let value =
                    try qualification?.makeChat(authentication, userID)
                    ?? ChatSession(authentication: authentication, userID: userID)
                #else
                let value = try ChatSession(authentication: authentication, userID: userID)
                #endif
                await value.configureTranslation(
                    pair: .init(source: state.knownLanguage, target: state.targetLanguage), mode: state.immersionMode,
                    services: state.translationServices)
                chat = value
                await value.start()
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
            try? botOwner.close()
            subscriptions?.close()
            PushNotifications.shared.detach()
            try? chat?.close()
        }
        .task(id: chat?.ready == true && chat?.needsReauthentication == false) {
            chat?.setForeground(scenePhase == .active)
            if let chat, chat.ready && !chat.needsReauthentication { await PushNotifications.shared.attach(chat) }
        }
        .onChange(of: scenePhase) { _, phase in
            chat?.setForeground(phase == .active)
            if phase == .active {
                Task {
                    await chat?.synchronize()
                    await PushNotifications.shared.refresh()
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

    private static let maximumNameLength = 80
    private static let minimumUsernameLength = 3
    private static let maximumUsernameLength = 24
    private static let usernamePattern = "^[a-zA-Z][a-zA-Z0-9_]{2,23}$"
    private static let usernameServerCodes: Set<String> = ["username_unavailable", "username_taken", "invalid_username"]
    private static let nameServerCodes: Set<String> = ["invalid_display_name", "display_name_too_long"]

    let chat: ChatSession
    @State private var name = ""
    @State private var username = ""
    @State private var nameBlurred = false
    @State private var usernameBlurred = false
    @State private var submittedUsername: String?
    @State private var showDelete = false
    @State private var acceptedTerms = false
    @FocusState private var focusedField: Field?

    private var nameValid: Bool {
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && name.count <= Self.maximumNameLength
    }
    private var usernameValid: Bool {
        username.range(of: Self.usernamePattern, options: .regularExpression) != nil
    }
    private var valid: Bool { nameValid && usernameValid }

    private var nameError: String? {
        if name.count > Self.maximumNameLength {
            return String(localized: "Name is too long (\(name.count)/\(Self.maximumNameLength) characters max).")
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
        if usernameValid {
            return .init(
                message: String(localized: "Username looks good (\(username.count)/\(Self.maximumUsernameLength))"),
                isValid: true)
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
                    eyebrow: "Your profile", title: "How will friends\nfind you?",
                    detail: "Choose a name they’ll recognise and a username to share.")
                VStack(alignment: .leading, spacing: 14) {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            TextField(
                                "Your name", text: $name,
                                prompt: Text("Your name").foregroundStyle(VipiDesign.secondary)
                            )
                            .textContentType(.name).focused($focusedField, equals: .name)
                            .accessibilityIdentifier("profile-name")
                            if !name.isEmpty || nameError != nil {
                                Text("\(name.count)/\(Self.maximumNameLength)")
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(
                                        name.count > Self.maximumNameLength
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
                        }
                    }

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
                            if usernameFeedback.isValid {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(VipiDesign.highlight)
                                    .accessibilityHidden(true)
                            } else if usernameFeedback.isError {
                                Image(systemName: "exclamationmark.circle.fill")
                                    .foregroundStyle(VipiDesign.destructive)
                                    .accessibilityHidden(true)
                            }
                            Text("\(username.count)/\(Self.maximumUsernameLength)")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(
                                    username.count > Self.maximumUsernameLength
                                        ? VipiDesign.destructive : VipiDesign.secondary)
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
                        }
                    }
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
                    if let code = chat.lastProfileErrorCode, Self.usernameServerCodes.contains(code) {
                        chat.clearProfileNotice()
                    }
                }
                Text(
                    "Use 3–24 English letters, numbers or underscores. Start with a letter. Your phone number and contacts stay private."
                )
                .font(.subheadline).foregroundStyle(VipiDesign.secondary)
                Toggle("I agree to the Terms of Service and have read the Privacy Policy.", isOn: $acceptedTerms)
                    .font(.subheadline).tint(VipiDesign.accent).accessibilityIdentifier("profile-accept-terms")
                HStack(spacing: 20) {
                    Link(destination: URL(string: "https://mambovipi.app/terms.html")!) {
                        Text("Terms").frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                    }
                    Link(destination: URL(string: "https://mambovipi.app/privacy.html")!) {
                        Text("Privacy").frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                    }
                }.font(.subheadline)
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
                } else if valid && !acceptedTerms {
                    Text("Accept the Terms of Service and Privacy Policy above to continue.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                }
                Button {
                    nameBlurred = true
                    usernameBlurred = true
                    submittedUsername = username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                    Task { await chat.createProfile(username: username, name: name) }
                } label: {
                    HStack {
                        Spacer()
                        if chat.busy {
                            ProgressView().tint(VipiDesign.onHighlight)
                        } else {
                            Text("Start chatting").fontWeight(.semibold)
                        }
                        Spacer()
                    }.padding(.vertical, 12)
                }.buttonStyle(.borderedProminent).foregroundStyle(VipiDesign.onHighlight).disabled(
                    !valid || !acceptedTerms || chat.busy
                ).accessibilityIdentifier("profile-submit")
                Button("Delete Vipi account", role: .destructive) { showDelete = true }.foregroundStyle(
                    VipiDesign.destructive
                ).disabled(chat.busy)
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
}

struct OwnDeviceReplacementView: View {
    let chat: ChatSession
    let candidate: OwnDeviceReplacement
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.dismiss) private var dismiss
    @State private var confirming = false
    @State private var working = false
    @State private var error: String?
    @State private var attempted = false
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text("Use Vipi on this device").font(.title2.weight(.semibold))
                    Text(
                        "This device will replace whichever other device is currently active and sign it out. A recent sign-in is required."
                    )
                    Text(
                        "Your saved history stays here. Pending messages from the previous device won’t be resent. Friends will see changed encryption keys."
                    )
                }
                Section {
                    if chat.needsRecentSignIn {
                        Text("Sign in again to finish moving your account. The device change you confirmed is saved.")
                            .font(.footnote)
                        Button("Sign in again") { authentication.signIn(expectedUser: chat.userID) }
                            .accessibilityIdentifier("device-replacement-sign-in")
                            .disabled(working || authentication.busy || chat.busy)
                    } else if chat.hasPendingDeviceReplacement {
                        Button("Try again") {
                            working = true
                            Task {
                                defer { working = false }
                                do {
                                    try await chat.resumeDeviceReplacement()
                                    dismiss()
                                } catch { self.error = ChatSession.explanation(error) }
                            }
                        }.disabled(working || chat.busy).accessibilityIdentifier("device-replacement-retry")
                    } else if attempted && chat.needsDeviceReplacement {
                        Text("The active device changed again. Review this device once more before replacing it.").font(
                            .footnote)
                        Button("Review again") { dismiss() }.accessibilityIdentifier("device-replacement-review-again")
                    } else {
                        Button("Use this device") { confirming = true }.disabled(
                            working || !chat.needsDeviceReplacement
                        )
                        .accessibilityIdentifier("device-replacement-confirm")
                    }
                    if working { ProgressView("Registering this device") }
                    if let error { Text(error).font(.footnote) }
                    if let error = authentication.errorMessage { Text(error).font(.footnote) }
                }
            }.scrollContentBackground(.hidden).background(VipiDesign.canvas)
                .navigationTitle("Move your account").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() }.disabled(working) }
                }
                .alert("Replace the active device?", isPresented: $confirming) {
                    Button("Cancel", role: .cancel) {}
                    Button("Use this device") {
                        working = true
                        attempted = true
                        Task {
                            defer { working = false }
                            do {
                                try await chat.confirmDeviceReplacement(candidate)
                                dismiss()
                            } catch { self.error = ChatSession.explanation(error) }
                        }
                    }
                } message: {
                    Text(
                        "The currently active device will be signed out. Saved history remains, but pending old messages won’t be resent."
                    )
                }
        }.tint(VipiDesign.highlight).interactiveDismissDisabled(working)
            .onChange(of: chat.ready) { _, ready in if ready { dismiss() } }
    }
}
