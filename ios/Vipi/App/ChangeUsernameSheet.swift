import SwiftUI
import VipiCore

/// Rate-limited handle update sheet presented from Settings.
struct ChangeUsernameSheet: View {
    let chat: ChatSession
    @Environment(\.dismiss) private var dismiss
    @State private var username: String

    init(chat: ChatSession) {
        self.chat = chat
        _username = State(initialValue: chat.profile?.username ?? "")
    }

    private var currentUsername: String { chat.profile?.username ?? "" }
    private var normalized: String {
        username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }
    private var inCooldown: Bool {
        if let next = chat.nextUsernameChangeAt { return next > Date() }
        return false
    }
    private var valid: Bool {
        normalized != currentUsername && HandleGenerator.isValid(normalized)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text("You can change your handle once every 30 days. Your chats stay connected.")
                        .font(.body)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)

                    if inCooldown, let next = chat.nextUsernameChangeAt {
                        let dateText = next.formatted(date: .abbreviated, time: .omitted)
                        Text("You can change your username again on \(dateText).")
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.destructive)
                            .fixedSize(horizontal: false, vertical: true)
                            .accessibilityIdentifier("change-username-cooldown")
                            .vipiValidationErrorTransition()
                    }

                    HStack(spacing: 6) {
                        Text("@").foregroundStyle(VipiDesign.secondary)
                        TextField(
                            "Username", text: $username,
                            prompt: Text("Username").foregroundStyle(VipiDesign.secondary)
                        )
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .textContentType(.username)
                        .disabled(inCooldown || chat.busy)
                        .accessibilityIdentifier("change-username-input")
                        Button {
                            username = HandleGenerator.generate(excluding: username)
                            chat.clearProfileNotice()
                        } label: {
                            Image(systemName: "shuffle")
                                .font(.body.weight(.medium))
                                .foregroundStyle(VipiDesign.accent)
                                .frame(minWidth: 36, minHeight: 36)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(inCooldown || chat.busy)
                        .accessibilityLabel("Shuffle username")
                        .accessibilityIdentifier("change-username-shuffle")
                    }
                    .padding(16)
                    .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.outline, lineWidth: 1)
                    )
                    .onChange(of: username) { _, _ in chat.clearProfileNotice() }

                    Text("Use 3–24 English letters, numbers or underscores, starting with a letter.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)

                    if let error = chat.notice {
                        Text(error)
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.destructive)
                            .fixedSize(horizontal: false, vertical: true)
                            .accessibilityIdentifier("change-username-error")
                            .vipiValidationErrorTransition()
                    }

                    PrimaryButton(title: "Save", busy: chat.busy) {
                        Task {
                            if await chat.changeUsername(normalized) { dismiss() }
                        }
                    }
                    .disabled(!valid || inCooldown || chat.busy)
                    .accessibilityIdentifier("change-username-save")
                }
                .padding(24)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
                .vipiValidationErrorAnimation(hasError: chat.notice != nil, value: chat.notice)
                .vipiValidationErrorFeedback(trigger: chat.notice) { $0 != nil }
            }
            .scrollDismissesKeyboard(.interactively)
            .background(VipiDesign.canvas)
            .navigationTitle("Change username")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") {
                        chat.clearProfileNotice()
                        dismiss()
                    }
                    .disabled(chat.busy)
                }
            }
        }
    }
}
