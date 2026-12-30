import SwiftUI

struct OwnDeviceReplacementView: View {
    let chat: ChatSession
    let candidate: OwnDeviceReplacement
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.dismiss) private var dismiss
    @State private var confirming = false
    @State private var working = false
    @State private var error: String?
    @State private var attempted = false

    private var activeError: String? { error ?? authentication.errorMessage }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    VipiBrandText(
                        "Use Vipi on this device",
                        font: .title2.weight(.semibold),
                        baseFontSize: 22
                    )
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
                            .buttonStyle(VipiProminentButtonStyle(cornerRadius: 12, verticalPadding: 10))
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
                    if let activeError {
                        Text(activeError)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.destructive)
                            .vipiValidationErrorTransition()
                    }
                }
                .vipiValidationErrorAnimation(hasError: activeError != nil, value: activeError)
                .vipiValidationErrorFeedback(trigger: activeError) { $0 != nil }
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
