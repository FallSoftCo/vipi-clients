import SwiftUI

private enum NewChatDestination: Hashable { case groupForm, directory }

struct NewChatView: View {
    var chat: ChatSession? = nil
    var invitationUsername: String? = nil
    var groupCreated: (UUID) -> Void
    var selected: (UUID) -> Void = { _ in }
    @Environment(\.dismiss) private var dismiss
    @State private var username = ""
    @State private var error: String?
    @State private var busy = false
    @State private var lookup: Task<Void, Never>?
    @State private var showingInvitation = false
    @State private var path: [NewChatDestination] = []
    @State private var savedDraft = false
    @FocusState private var editingName: Bool

    private var availableGroupSession: GroupsSession? {
        guard let chat else { return nil }
        if let composed = chat.groupComposeSession { return composed }
        guard chat.ready, !chat.needsReauthentication, !chat.isGuestAccount else { return nil }
        return chat.groups
    }

    var body: some View {
        NavigationStack(path: $path) {
            Form {
                if availableGroupSession != nil {
                    Section {
                        Button {
                            savedDraft = false
                            path.append(.groupForm)
                        } label: {
                            HStack(spacing: 12) {
                                Image(decorative: "SpotNewGroup").resizable().scaledToFit().frame(width: 44, height: 30)
                                Text("New group").font(.headline)
                            }.frame(minHeight: 44)
                        }.accessibilityIdentifier("new-chat-new-group")
                        Button {
                            path.append(.directory)
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "person.3").font(.body.weight(.semibold))
                                    .foregroundStyle(VipiDesign.accent)
                                    .frame(width: 44)
                                    .accessibilityHidden(true)
                                Text("Groups and invitations").font(.body.weight(.medium))
                                Spacer()
                                Image(systemName: "chevron.forward").font(.caption.bold())
                                    .foregroundStyle(VipiDesign.secondary)
                                    .accessibilityHidden(true)
                            }.frame(minHeight: 44)
                        }.accessibilityIdentifier("open-groups")
                    } footer: {
                        if savedDraft {
                            Text("Draft saved on this phone.").accessibilityIdentifier("group-draft-saved")
                        }
                    }
                }
                Section {
                    VStack(alignment: .leading, spacing: 6) {
                        TextField("Name or @username", text: $username)
                            .accessibilityIdentifier("Friend’s username")
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                            .onSubmit { findFriend() }
                            .focused($editingName)
                        if let error {
                            Text(error).font(.subheadline).foregroundStyle(VipiDesign.destructiveText)
                                .accessibilityIdentifier("friend-lookup-error")
                                .fixedSize(horizontal: false, vertical: true)
                                .vipiValidationErrorTransition()
                        }
                    }
                    .vipiValidationErrorAnimation(hasError: error != nil, value: error)
                    .vipiValidationErrorFeedback(trigger: error) { $0 != nil }
                    Button(action: findFriend) {
                        if busy { ProgressView("Finding your friend") } else { Text("Find friend") }
                    }.disabled(FriendLookupUsername.normalize(username) == nil || busy)
                } header: {
                    VipiBrandText(
                        "Find friend looks up an exact Vipi username.",
                        font: .footnote,
                        baseFontSize: 13,
                        foregroundColor: VipiDesign.secondary
                    )
                    .textCase(nil).fixedSize(horizontal: false, vertical: true)
                    .modifier(ScreenSpot(asset: "SpotNewChat", editing: editingName))
                }
                if let chat, !chat.needsReauthentication, let account = chat.profile?.id {
                    let friends = chat.savedFriends(matching: username)
                    if !friends.isEmpty {
                        Section("Saved Vipi friends") {
                            ForEach(friends) { friend in
                                Button {
                                    guard let valid = chat.savedFriend(friend.id, account: account) else { return }
                                    selected(valid.id)
                                    dismiss()
                                } label: {
                                    HStack {
                                        ContactAvatar(
                                            peer: friend.id, name: friend.display_name, size: 38,
                                            jpeg: chat.cachedAvatar(friend.id))
                                        VStack(alignment: .leading) {
                                            Text(verbatim: friend.display_name).font(.headline)
                                            Text(verbatim: "@" + friend.username).font(.subheadline).foregroundStyle(
                                                .secondary)
                                        }
                                    }.frame(maxWidth: .infinity, minHeight: 44, alignment: .leading).contentShape(
                                        Rectangle())
                                }.accessibilityIdentifier("saved-vipi-friend-" + friend.id.uuidString.lowercased())
                            }
                        }
                    }
                    Section {
                        Button {
                            showingInvitation = true
                        } label: {
                            Label("Invite a friend", systemImage: "person.badge.plus")
                        }
                        .accessibilityIdentifier("new-chat-invite-friend")
                    }
                }
            }
            .scrollContentBackground(.hidden).background(VipiDesign.canvas)
            .navigationTitle("New chat")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
            .onChange(of: invitationUsername, initial: true) { _, value in
                if let value {
                    path.removeAll()
                    showingInvitation = false
                    username = value
                    error = nil
                }
            }
            .onChange(of: availableGroupSession?.account) { _, current in
                if current == nil, path.contains(.directory) { path.removeAll() }
            }
            .onChange(of: username) { _, _ in
                lookup?.cancel()
                busy = false
                error = nil
            }
            .onChange(of: chat?.profile?.id) { _, _ in
                lookup?.cancel()
                showingInvitation = false
                dismiss()
            }
            .onChange(of: chat?.needsReauthentication) { _, expired in
                if expired == true {
                    lookup?.cancel()
                    showingInvitation = false
                    dismiss()
                }
            }
            .onDisappear { lookup?.cancel() }
            .navigationDestination(for: NewChatDestination.self) { destination in
                switch destination {
                case .groupForm:
                    if let chat, let drafts = chat.groupDraftStore {
                        GroupCreateView(
                            groups: availableGroupSession, drafts: drafts, people: chat.groupCandidates,
                            onSaved: { savedDraft = true }, onCreated: groupCreated
                        )
                        .navigationBarBackButtonHidden()
                    }
                case .directory:
                    if let chat, let groups = availableGroupSession {
                        GroupsHomeView(
                            groups: groups, people: chat.groupCandidates, chat: chat, openCreatedGroup: groupCreated
                        ) { peer in
                            selected(peer)
                            dismiss()
                        }
                    }
                }
            }
            .sheet(isPresented: $showingInvitation) {
                if let chat, let profile = chat.profile {
                    FriendInviteView(chat: chat, username: profile.username).id(profile.id)
                }
            }
        }
    }
    private func findFriend() {
        guard !busy else { return }
        guard let chat, let account = chat.profile?.id else {
            error = String(localized: "Sign in to find your friends.")
            return
        }
        guard let normalized = FriendLookupUsername.normalize(username) else { return }
        if let saved = chat.savedFriends(matching: "@" + normalized).first(where: { $0.username == normalized }) {
            selected(saved.id)
            dismiss()
            return
        }
        busy = true
        error = nil
        lookup = Task {
            defer { if !Task.isCancelled { busy = false } }
            do {
                let person = try await chat.find(normalized)
                guard !Task.isCancelled, chat.savedFriend(person.id, account: account) != nil else { return }
                selected(person.id)
                dismiss()
            } catch { if !Task.isCancelled { self.error = ChatSession.explanation(error) } }
        }
    }
}

struct PrivacyPromiseMark: View {
    let maxWidth: CGFloat
    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "lock.shield.fill")
                .font(.title2.weight(.semibold))
                .foregroundStyle(VipiDesign.accent)
            VStack(alignment: .leading, spacing: 2) {
                Text("End-to-end encrypted")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Text("No ads · No tracking · On-device translation")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        .frame(maxWidth: maxWidth)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(VipiDesign.surface)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(VipiDesign.accent.opacity(0.28), lineWidth: 1)
        )
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("FallSoft’s privacy mark")
        .accessibilityAddTraits(.isImage)
        .frame(maxWidth: .infinity)
    }
}

struct PrivacyPromiseView: View {
    let vault: MessageVault?
    var onSharingChanged: (() -> Void)? = nil
    @State private var automatic = false
    @State private var sharePracticeLanguage = true
    @State private var shareLocalTime = true
    static let policy = URL(string: "https://mambovipi.app/privacy.html")!
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                VStack(spacing: 6) {
                    PrivacyPromiseMark(maxWidth: 392)
                    Text("FallSoft’s privacy promise").font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary).multilineTextAlignment(.center)
                }
                Text("We don’t sell your chat content.")
                    .font(.title2.bold()).accessibilityAddTraits(.isHeader)
                VipiBrandText(
                    "Phone contacts stay on this device. Vipi saves your Vipi friends separately.",
                    font: .footnote,
                    baseFontSize: 13,
                    foregroundColor: VipiDesign.secondary
                )
                if let vault {
                    Toggle(
                        "Automatically add link previews",
                        isOn: Binding(
                            get: { automatic },
                            set: { value in
                                do {
                                    try vault.transaction {
                                        try vault.put("privacy", "automatic-link-previews", Data([value ? 1 : 0]))
                                    }
                                    automatic = value
                                } catch { automatic = false }
                            }))
                    Text(
                        "When you add a preview, your device contacts the website. People who receive it see the copy you sent."
                    ).font(.footnote)
                    ShareLearningLanguageToggle(
                        vault: vault,
                        isOn: $sharePracticeLanguage,
                        identifier: "privacy-share-learning-language",
                        onChanged: onSharingChanged)
                    ShareLocalTimeToggle(
                        vault: vault,
                        isOn: $shareLocalTime,
                        identifier: "privacy-share-local-time",
                        onChanged: onSharingChanged)
                }
                Link("Privacy Policy", destination: Self.policy).frame(minHeight: 44)
            }
            .frame(maxWidth: 560, alignment: .leading).padding(24)
            .frame(maxWidth: .infinity)
        }
        .background(VipiDesign.canvas).foregroundStyle(VipiDesign.ink)
        .navigationTitle("Privacy").navigationBarTitleDisplayMode(.inline)
        .task(id: vault?.account) {
            guard let vault else {
                automatic = false
                sharePracticeLanguage = true
                shareLocalTime = true
                return
            }
            automatic =
                (try? vault.transaction { try vault.get("privacy", "automatic-link-previews") == Data([1]) }) == true
            sharePracticeLanguage = PeerLearningStore.isGlobalSharingEnabled(in: vault)
            shareLocalTime = PeerTimezoneStore.isSharingEnabled(in: vault)
        }
    }
}
