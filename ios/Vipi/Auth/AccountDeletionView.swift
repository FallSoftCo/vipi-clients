import SwiftUI

struct DeleteAccountView: View {
    var chat: ChatSession? = nil
    @Environment(AccountDeletion.self) private var deletion
    @Environment(AuthenticationManager.self) private var authentication
    @State private var confirm = false
    @State private var error: String?
    var body: some View {
        Form {
            Section {
                VipiBrandText(
                    "Your profile, sign-in session on this device, and messages waiting for delivery will be permanently removed from Vipi. Saved chats on this device will also be erased.",
                    baseFontSize: 17
                )
                VipiBrandText(
                    "If you signed in with Apple, you can also remove Vipi under iOS Settings > Apple Account > Sign in with Apple after deleting.",
                    baseFontSize: 17
                )
                Text("This won’t erase friends’ copies or backups you saved elsewhere.")
                VipiBrandText(
                    "Deleting your Vipi account does not cancel any active Apple App Store subscription. Manage or cancel subscriptions in your Apple Account settings.",
                    baseFontSize: 17
                )
                Link(
                    "Manage FallSoft account deletion online",
                    destination: URL(string: "https://api.mambovipi.app/delete-account")!
                )
            } header: {
                Text("What will be deleted")
            }
            Section {
                Button("Delete Vipi account", role: .destructive) { confirm = true }.accessibilityIdentifier(
                    "delete-account")
                if let error { Text(error).font(.body) }
            }
        }.scrollContentBackground(.hidden).background(VipiDesign.canvas)
            .navigationTitle("Delete Vipi account").navigationBarTitleDisplayMode(.inline)
            .alert("Delete your Vipi account?", isPresented: $confirm) {
                Button("Cancel", role: .cancel) {}
                Button("Delete Vipi account", role: .destructive) {
                    do {
                        let resolvedAccount: UUID
                        let resolvedUserID: String
                        if let chat {
                            if let profileID = chat.profile?.id {
                                resolvedAccount = profileID
                            } else if let guestID = authentication.guestSession?.userID {
                                resolvedAccount = guestID
                            } else if GuestProtocol.isGuestUserID(chat.userID),
                                let parsed = UUID(
                                    uuidString: String(chat.userID.dropFirst(GuestProtocol.subjectPrefix.count)))
                            {
                                resolvedAccount = parsed
                            } else if chat.needsProfile {
                                resolvedAccount = UUID()
                            } else {
                                throw ServiceFailure(status: 0, code: "profile_required")
                            }
                            resolvedUserID = chat.userID
                        } else if let guest = authentication.guestSession {
                            resolvedAccount = guest.userID
                            resolvedUserID = guest.subject
                        } else if let sessionUserID = authentication.session?.userID,
                            GuestProtocol.isGuestUserID(sessionUserID),
                            let parsed = UUID(
                                uuidString: String(sessionUserID.dropFirst(GuestProtocol.subjectPrefix.count)))
                        {
                            resolvedAccount = parsed
                            resolvedUserID = sessionUserID
                        } else {
                            throw ServiceFailure(status: 0, code: "profile_required")
                        }
                        try deletion.begin(account: resolvedAccount, userID: resolvedUserID) {
                            try chat?.close()
                        }
                    } catch {
                        self.error = String(
                            localized: "Deletion couldn’t be prepared. Close and reopen Vipi to try again.")
                    }
                }
            } message: {
                Text("Your Vipi account and chats on this device will be permanently deleted. This can’t be undone.")
            }
    }
}

struct AccountDeletionProgressView: View {
    @Environment(AppState.self) private var appState
    @Environment(AccountDeletion.self) private var deletion
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.scenePhase) private var phase
    @State private var confirmForceClear = false
    private var finished: Bool { deletion.pending?.phase == .completed && deletion.pending?.localErased == true }
    private var accepted: Bool { deletion.pending.map { $0.phase != .prepared } ?? false }
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 24) {
                    Image(systemName: "person.crop.circle.badge.minus").font(.system(size: 38)).foregroundStyle(
                        VipiDesign.secondary)
                    Text(
                        LocalizedStringKey(
                            finished
                                ? "Vipi account deleted" : accepted ? "Deletion requested" : "Delete your Vipi account")
                    )
                    .font(.largeTitle.weight(.bold)).accessibilityAddTraits(.isHeader)
                    Text(
                        LocalizedStringKey(
                            finished
                                ? "Your Vipi account and chats on this device have been removed."
                                : accepted
                                    ? "Vipi has accepted your request. We’re finishing deletion. You can close the app and check back later."
                                    : "We’ll confirm the request and remove your saved chats from this device. Vipi saves your progress if the connection drops."
                        )
                    )
                    .foregroundStyle(VipiDesign.secondary)
                    if let notice = deletion.notice {
                        Text(notice).font(.subheadline).accessibilityIdentifier("deletion-notice")
                    }
                    if let error = authentication.errorMessage, deletion.needsSignIn { Text(error).font(.subheadline) }
                    if deletion.busy {
                        ProgressView("Checking deletion…")
                    } else if finished {
                        Button("Done") {
                            deletion.finish()
                            appState.resetForFreshStart()
                        }.buttonStyle(.borderedProminent).foregroundStyle(
                            VipiDesign.onHighlight)
                    } else {
                        if !deletion.loadFailed {
                            if deletion.needsSignIn, let record = deletion.pending {
                                Button("Sign in to confirm") { authentication.signIn(expectedUser: record.userID) }
                                    .buttonStyle(.borderedProminent).foregroundStyle(VipiDesign.onHighlight).disabled(
                                        authentication.busy)
                                if record.phase == .prepared {
                                    Button("Cancel") {
                                        _ = deletion.cancelPendingDeletionIfUnconfirmed()
                                    }
                                    .buttonStyle(.bordered)
                                    .accessibilityIdentifier("deletion-cancel")
                                }
                            }
                            Button(accepted ? "Check status" : "Continue deletion") { Task { await deletion.resume() } }
                                .buttonStyle(.bordered).accessibilityIdentifier("deletion-retry")
                        }
                        if deletion.canOfferForceClearEscape {
                            Button(
                                deletion.needsSignIn
                                    ? String(localized: "Sign out & clear this device")
                                    : String(localized: "Clear this device & sign out"),
                                role: .destructive
                            ) {
                                confirmForceClear = true
                            }
                            .buttonStyle(.bordered)
                            .accessibilityIdentifier("deletion-force-clear")
                        }
                    }
                    Text(
                        "If you signed in with Apple, you can also remove Vipi under iOS Settings > Apple Account > Sign in with Apple."
                    )
                    .font(.body).foregroundStyle(VipiDesign.secondary)
                    Text("Friends’ copies and backups saved elsewhere remain.")
                        .font(.body).foregroundStyle(VipiDesign.secondary)
                    Text(
                        "Deleting your Vipi account does not cancel any active Apple App Store subscription. Manage or cancel subscriptions in your Apple Account settings."
                    )
                    .font(.body).foregroundStyle(VipiDesign.secondary)
                }.padding(28).frame(maxWidth: 560).frame(maxWidth: .infinity)
            }.background(VipiDesign.canvas)
        }
        .alert("Clear this device and sign out?", isPresented: $confirmForceClear) {
            Button("Cancel", role: .cancel) {}
            Button("Clear this device & sign out", role: .destructive) {
                Task {
                    await deletion.forceClearDeviceAndSignOut()
                    authentication.signOutLocally()
                    appState.resetForFreshStart()
                }
            }
        } message: {
            Text(
                "This removes all saved chats and local session data from this device so you can start fresh. You can also manage account deletion online if needed."
            )
        }
        .task { await deletion.resume() }
        .onChange(of: authentication.session?.accessToken) { _, _ in
            if deletion.needsSignIn { Task { await deletion.resume() } }
        }
        .onChange(of: phase) { _, value in if value == .active { Task { await deletion.resume() } } }
    }
}
