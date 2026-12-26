import SwiftUI
import VipiCore

/// Clean warm-paper modal sheet triggered directly by tapping the user's own display name header
/// (Settings or `VipiProfileShellView(.self)`). Zero redundant "Display name" Settings row.
struct EditDisplayNameSheet: View {
    let chat: ChatSession
    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var attemptedSave = false

    init(chat: ChatSession) {
        self.chat = chat
        _name = State(initialValue: chat.profile?.display_name ?? "")
    }

    private var currentName: String { chat.profile?.display_name ?? "" }
    private var validation: DisplayNameValidation { IdentityOnboardingPolicy.validateDisplayName(name) }
    private var scalarCount: Int { name.unicodeScalars.count }

    private var shownError: String? {
        switch validation {
        case .valid:
            return chat.notice
        case .empty:
            return attemptedSave ? String(localized: "Enter your name.") : nil
        case .tooLong(let count, let max):
            return String(localized: "Name is too long (\(count)/\(max) characters max).")
        }
    }

    private var canSave: Bool {
        if case .valid(let normalized) = validation {
            return normalized != currentName.trimmingCharacters(in: .whitespacesAndNewlines) && !chat.busy
        }
        return false
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text("This is the name friends see in your chats. You can change it anytime.")
                        .font(.body)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)

                    HStack {
                        TextField(
                            "Your name", text: $name,
                            prompt: Text("Your name").foregroundStyle(VipiDesign.secondary)
                        )
                        .textContentType(.name)
                        .disabled(chat.busy)
                        .accessibilityIdentifier("edit-display-name-input")
                        Text("\(scalarCount)/\(IdentityOnboardingPolicy.maximumDisplayNameScalars)")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(
                                scalarCount > IdentityOnboardingPolicy.maximumDisplayNameScalars
                                    ? VipiDesign.destructive : VipiDesign.secondary)
                    }
                    .padding(16)
                    .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                    .overlay(
                        RoundedRectangle(cornerRadius: 16)
                            .strokeBorder(shownError != nil ? VipiDesign.destructive : VipiDesign.outline, lineWidth: 1)
                    )
                    .onChange(of: name) { _, _ in chat.clearProfileNotice() }

                    if let error = shownError {
                        Text(error)
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.destructive)
                            .fixedSize(horizontal: false, vertical: true)
                            .accessibilityIdentifier("edit-display-name-error")
                            .vipiValidationErrorTransition()
                    }

                    PrimaryButton(title: "Save", busy: chat.busy) {
                        attemptedSave = true
                        guard case .valid(let normalized) = validation else {
                            VipiHaptics.selectionChanged()
                            return
                        }
                        Task {
                            if await chat.changeDisplayName(normalized) {
                                VipiHaptics.selectionChanged()
                                dismiss()
                            }
                        }
                    }
                    .disabled(!canSave)
                    .accessibilityIdentifier("edit-display-name-save")
                }
                .padding(24)
                .frame(maxWidth: 560)
                .frame(maxWidth: .infinity)
                .vipiValidationErrorAnimation(hasError: shownError != nil, value: shownError)
                .vipiValidationErrorFeedback(trigger: shownError) { $0 != nil }
            }
            .scrollDismissesKeyboard(.interactively)
            .background(VipiDesign.canvas)
            .navigationTitle("Edit name")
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
