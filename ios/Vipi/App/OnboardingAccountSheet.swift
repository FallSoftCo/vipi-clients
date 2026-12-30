import AuthenticationServices
import SwiftUI
import UIKit
import VipiCore

/// Shared signed-out account sheet with pre-sign-in Terms consent, native Apple
/// Sign in button + direct OAuth provider handoffs (skipping the generic AuthKit
/// chooser), and native in-app WorkOS Magic Auth (email + 6-digit code) with
/// automatic browser fallback.
struct OnboardingAccountSheet: View {
    private enum Step: Int { case chooser = 0, email = 1, code = 2 }

    var claimingGuest: Bool = false
    var clearLoginHint: Bool = false
    var continueWithoutAccount: (() -> Void)?
    @Environment(\.dismiss) private var dismiss
    @Environment(AuthenticationManager.self) private var authentication
    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var acceptedTerms = false
    @State private var termsPromptVisible = false
    @State private var termsErrorTrigger = 0
    @State private var step: Step = .chooser
    @State private var stepDirection: StepSlideDirection = .forward
    @State private var email = ""
    @State private var code = ""
    @State private var magicAuthTask: Task<Void, Never>?
    @State private var resendCooldownSeconds = 0
    @State private var resendConfirmationVisible = false
    @State private var resendCooldownTask: Task<Void, Never>?
    @State private var forceClearLoginHint = false
    @State private var registeredSheetPresentation = false

    static func shouldMoveToEmailOnCollision(currentStepRawValue: Int) -> Bool {
        currentStepRawValue != Step.email.rawValue
    }

    private var effectiveClearLoginHint: Bool { clearLoginHint || forceClearLoginHint }
    private var hasInlineError: Bool {
        authentication.pendingGuestClaimCollision != nil || authentication.errorMessage != nil
    }
    private var inlineErrorTrigger: String? {
        if let id = authentication.pendingGuestClaimCollision?.id {
            return "collision-\(id.uuidString)"
        }
        return authentication.errorMessage
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    VipiMark(size: 52, accessibleName: "Vipi")
                        .padding(.top, 8)
                    Text(claimingGuest ? "Create your account" : "Create an account to chat with friends.")
                        .font(.title.bold()).fixedSize(horizontal: false, vertical: true)
                        .accessibilityAddTraits(.isHeader)
                    VipiBrandText(
                        verbatim: claimingGuest
                            ? String(
                                localized:
                                    "Keep this conversation and unlock photos, voice notes, calls, and groups."
                            )
                            : String(
                                localized:
                                    "Messaging on Vipi is free. Sign in or create an account to invite friends and chat securely."
                            ),
                        font: .body,
                        baseFontSize: 17,
                        foregroundColor: VipiDesign.secondary
                    )
                    .fixedSize(horizontal: false, vertical: true)
                    Label(
                        "End-to-end encrypted with Signal Protocol. We can’t read your chats.",
                        systemImage: "lock.fill"
                    )
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)

                    let highlightTerms = termsPromptVisible && !acceptedTerms
                    VStack(alignment: .leading, spacing: 8) {
                        Toggle(
                            "I agree to the Terms of Service and have read the Privacy Policy.",
                            isOn: $acceptedTerms
                        )
                        .font(.subheadline)
                        .tint(VipiDesign.accent)
                        .accessibilityIdentifier("mambo-terms")
                        if highlightTerms {
                            Text("Accept the Terms of Service and Privacy Policy to continue.")
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(VipiDesign.destructive)
                                .fixedSize(horizontal: false, vertical: true)
                                .accessibilityIdentifier("mambo-terms-prompt")
                                .vipiValidationErrorTransition()
                        }
                    }
                    .padding(highlightTerms ? 12 : 0)
                    .background(
                        highlightTerms ? VipiDesign.destructive.opacity(0.08) : .clear,
                        in: RoundedRectangle(cornerRadius: 14)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 14)
                            .strokeBorder(highlightTerms ? VipiDesign.destructive : .clear, lineWidth: 1.5)
                    )
                    .vipiValidationErrorAnimation(hasError: highlightTerms, value: highlightTerms)
                    .sensoryFeedback(VipiHaptics.validationError, trigger: termsErrorTrigger) { _, count in
                        count > 0
                    }
                    legalLinks

                    if let collision = authentication.pendingGuestClaimCollision {
                        GuestClaimCollisionInlineCard(
                            busy: authentication.busy,
                            onSignInExisting: {
                                let switched = await authentication.resolveCollisionSignInToExisting(
                                    collision: collision
                                )
                                if switched { dismiss() }
                                return switched
                            },
                            onUseAnotherEmail: {
                                forceClearLoginHint = true
                                authentication.resolveCollisionUseAnotherEmail(provider: .email, launchBrowser: false)
                                email = ""
                                code = ""
                                moveToStep(.email)
                                return true
                            }
                        )
                        .id(collision.id)
                        .vipiValidationErrorTransition()
                    } else if let error = authentication.errorMessage {
                        Text(error)
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.destructive)
                            .fixedSize(horizontal: false, vertical: true)
                            .accessibilityIdentifier("mambo-auth-error")
                            .vipiValidationErrorTransition()
                    }

                    ZStack(alignment: .topLeading) {
                        Group {
                            switch step {
                            case .chooser:
                                chooserActions
                            case .email:
                                emailEntry
                            case .code:
                                codeEntry
                            }
                        }
                        .id(step)
                        .vipiStepSlideTransition(direction: stepDirection)
                    }
                    .clipped()

                    Button("Not now") {
                        authentication.setPendingGuestClaimCollision(nil)
                        dismiss()
                        continueWithoutAccount?()
                    }
                    .font(.body).foregroundStyle(VipiDesign.secondary)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .accessibilityIdentifier("mambo-not-now")
                }
                .padding(26).frame(maxWidth: 560).frame(maxWidth: .infinity)
                .vipiValidationErrorAnimation(hasError: hasInlineError, value: inlineErrorTrigger)
                .vipiValidationErrorFeedback(trigger: inlineErrorTrigger) { $0 != nil }
            }
            .scrollDismissesKeyboard(.interactively)
            .contentMargins(.top, 12, for: .scrollContent)
            .background(VipiDesign.canvas)
            .navigationTitle("Account").navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(.visible, for: .navigationBar)
            .toolbarBackground(VipiDesign.canvas, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") {
                        authentication.setPendingGuestClaimCollision(nil)
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.large])
        .onChange(of: acceptedTerms) { _, accepted in if accepted { termsPromptVisible = false } }
        .onChange(of: authentication.session?.userID) { _, user in
            if let user, !(claimingGuest && GuestProtocol.isGuestUserID(user)) { dismiss() }
        }
        .onChange(of: authentication.pendingGuestClaimCollision?.id, initial: true) { _, collisionID in
            guard collisionID != nil else { return }
            forceClearLoginHint = true
            code = ""
            resendCooldownTask?.cancel()
            resendCooldownTask = nil
            resendCooldownSeconds = 0
            resendConfirmationVisible = false
            if Self.shouldMoveToEmailOnCollision(currentStepRawValue: step.rawValue) {
                moveToStep(.email)
            }
        }
        .onAppear {
            if claimingGuest && !registeredSheetPresentation {
                registeredSheetPresentation = true
                authentication.setGuestClaimSheetPresented(true)
            }
        }
        .onDisappear {
            if registeredSheetPresentation {
                registeredSheetPresentation = false
                authentication.setGuestClaimSheetPresented(false)
            }
            magicAuthTask?.cancel()
            magicAuthTask = nil
            resendCooldownTask?.cancel()
            resendCooldownTask = nil
        }
    }

    private func startResendCooldown(showConfirmation: Bool) {
        resendCooldownTask?.cancel()
        resendCooldownSeconds = 30
        resendConfirmationVisible = showConfirmation
        resendCooldownTask = Task { @MainActor in
            while resendCooldownSeconds > 0 {
                try? await Task.sleep(for: .seconds(1))
                guard !Task.isCancelled else { return }
                resendCooldownSeconds = max(0, resendCooldownSeconds - 1)
            }
        }
    }

    private func requireTermsAccepted() -> Bool {
        guard acceptedTerms else {
            termsPromptVisible = true
            termsErrorTrigger += 1
            return false
        }
        termsPromptVisible = false
        return true
    }

    private func moveToStep(_ next: Step) {
        stepDirection = NavigationMotionMath.stepDirection(from: step.rawValue, to: next.rawValue)
        withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
            step = next
        }
    }

    private var chooserActions: some View {
        VStack(spacing: 12) {
            AppleSignInButton(
                style: colorScheme == .dark ? .white : .black,
                isEnabled: !authentication.busy
            ) {
                guard requireTermsAccepted() else { return }
                authentication.signIn(
                    provider: .apple,
                    claimingGuest: claimingGuest,
                    clearLoginHint: effectiveClearLoginHint
                )
            }
            .id(colorScheme)
            .frame(maxWidth: .infinity)
            .frame(height: typeSize.isAccessibilitySize ? 60 : 54)
            .disabled(authentication.busy)

            secondaryProviderButton(title: "Continue with Google", systemImage: "globe") {
                guard requireTermsAccepted() else { return }
                authentication.signIn(
                    provider: .google,
                    claimingGuest: claimingGuest,
                    clearLoginHint: effectiveClearLoginHint
                )
            }
            .disabled(authentication.busy)
            .accessibilityIdentifier("mambo-sign-in-google")

            secondaryProviderButton(title: "Continue with Email", systemImage: "envelope") {
                guard requireTermsAccepted() else { return }
                authentication.errorMessage = nil
                moveToStep(.email)
            }
            .disabled(authentication.busy)
            .accessibilityIdentifier("mambo-create-account")

            if authentication.busy {
                ProgressView()
                    .frame(maxWidth: .infinity)
                    .padding(.top, 4)
            }
        }
    }

    private var emailEntry: some View {
        VStack(alignment: .leading, spacing: 12) {
            TextField(
                "Email address", text: $email,
                prompt: Text("Email address").foregroundStyle(VipiDesign.secondary)
            )
            .keyboardType(.emailAddress)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .textContentType(.emailAddress)
            .padding(16)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.outline, lineWidth: 1))
            .disabled(authentication.busy)
            .accessibilityIdentifier("mambo-magic-email")
            .onChange(of: email) { oldValue, newValue in
                guard oldValue != newValue else { return }
                authentication.errorMessage = nil
                if authentication.pendingGuestClaimCollision != nil {
                    authentication.setPendingGuestClaimCollision(nil)
                }
            }

            PrimaryButton(title: "Send 6-digit code", busy: authentication.busy) {
                magicAuthTask?.cancel()
                magicAuthTask = Task {
                    let result = await authentication.requestMagicAuthCode(email: email)
                    guard !Task.isCancelled else { return }
                    switch result {
                    case .codeSent:
                        code = ""
                        startResendCooldown(showConfirmation: false)
                        moveToStep(.code)
                    case .fallbackToBrowser:
                        authentication.signIn(
                            provider: .email,
                            claimingGuest: claimingGuest,
                            clearLoginHint: effectiveClearLoginHint
                        )
                    case .failed:
                        break
                    }
                }
            }
            .disabled(
                !acceptedTerms || email.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || authentication.busy
            )
            .accessibilityIdentifier("mambo-magic-send")

            Button("Back") {
                authentication.errorMessage = nil
                moveToStep(.chooser)
            }
            .frame(maxWidth: .infinity, minHeight: 44)
            .disabled(authentication.busy)
        }
    }

    private var codeEntry: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("We emailed a 6-digit code to \(email.trimmingCharacters(in: .whitespacesAndNewlines)).")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)

            TextField(
                "6-digit code", text: $code,
                prompt: Text("123456").foregroundStyle(VipiDesign.secondary)
            )
            .keyboardType(.numberPad)
            .textContentType(.oneTimeCode)
            .padding(16)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.outline, lineWidth: 1))
            .disabled(authentication.busy)
            .accessibilityIdentifier("mambo-magic-code")
            .onChange(of: code) { _, next in
                let filtered = String(next.filter(\.isNumber).prefix(6))
                if filtered != next { code = filtered }
                authentication.errorMessage = nil
            }

            PrimaryButton(title: "Verify and sign in", busy: authentication.busy) {
                magicAuthTask?.cancel()
                magicAuthTask = Task {
                    let verified = await authentication.verifyMagicAuthCode(
                        email: email,
                        code: code,
                        claimingGuest: claimingGuest
                    )
                    guard !Task.isCancelled else { return }
                    if verified {
                        dismiss()
                    }
                }
            }
            .disabled(!acceptedTerms || code.count != 6 || authentication.busy)
            .accessibilityIdentifier("mambo-magic-verify")

            let changeEmailButton = Button("Use a different email") {
                authentication.errorMessage = nil
                resendCooldownTask?.cancel()
                resendCooldownTask = nil
                resendCooldownSeconds = 0
                resendConfirmationVisible = false
                moveToStep(.email)
            }
            .disabled(authentication.busy)

            let resendButton = Button {
                magicAuthTask?.cancel()
                magicAuthTask = Task {
                    let result = await authentication.requestMagicAuthCode(email: email)
                    guard !Task.isCancelled else { return }
                    if case .codeSent = result {
                        startResendCooldown(showConfirmation: true)
                    }
                }
            } label: {
                if resendCooldownSeconds > 0 {
                    Text("Send a new code (\(resendCooldownSeconds)s)")
                        .monospacedDigit()
                } else {
                    Text("Send a new code")
                }
            }
            .disabled(authentication.busy || resendCooldownSeconds > 0)
            .accessibilityIdentifier("mambo-magic-resend")

            ViewThatFits(in: .horizontal) {
                HStack {
                    changeEmailButton.fixedSize(horizontal: true, vertical: false)
                    Spacer(minLength: 12)
                    resendButton.fixedSize(horizontal: true, vertical: false)
                }
                VStack(alignment: .leading, spacing: 6) {
                    changeEmailButton.frame(minHeight: 44, alignment: .leading)
                    resendButton.frame(minHeight: 44, alignment: .leading)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .font(.subheadline)

            if resendConfirmationVisible {
                Text("A new code was emailed to you.")
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("mambo-magic-resend-confirmed")
            }
        }
    }

    private func secondaryProviderButton(
        title: LocalizedStringKey, systemImage: String, action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 10) {
                Image(systemName: systemImage).font(.body.weight(.semibold))
                Text(title).font(.body.weight(.semibold))
            }
            .foregroundStyle(VipiDesign.ink)
            .frame(maxWidth: .infinity, minHeight: 54)
            .contentShape(Rectangle())
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.outline, lineWidth: 1))
        }
        .buttonStyle(VipiPressStyle(scale: NavigationMotionMath.primaryPressScale))
    }

    private var legalLinks: some View {
        let layout =
            typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 12)) : AnyLayout(HStackLayout(spacing: 20))
        return layout {
            Link(destination: URL(string: "https://mambovipi.app/terms.html")!) {
                Text("Terms of Service")
                    .frame(minWidth: 48, minHeight: 48)
                    .contentShape(Rectangle())
            }
            Link(destination: URL(string: "https://mambovipi.app/privacy.html")!) {
                Text("Privacy Policy")
                    .frame(minWidth: 48, minHeight: 48)
                    .contentShape(Rectangle())
            }
        }.font(.subheadline)
    }
}

/// Official Sign in with Apple control from AuthenticationServices so typography,
/// localization, proportions, and high-contrast appearance match Apple HIG.
private struct AppleSignInButton: UIViewRepresentable {
    let style: ASAuthorizationAppleIDButton.Style
    let isEnabled: Bool
    let action: @MainActor () -> Void

    func makeCoordinator() -> Coordinator { Coordinator(action: action) }

    func makeUIView(context: Context) -> ASAuthorizationAppleIDButton {
        let button = ASAuthorizationAppleIDButton(type: .continue, style: style)
        button.cornerRadius = 16
        button.accessibilityIdentifier = "mambo-sign-in-apple"
        button.addTarget(context.coordinator, action: #selector(Coordinator.tapped), for: .touchUpInside)
        applyState(to: button, environmentEnabled: context.environment.isEnabled)
        return button
    }

    func updateUIView(_ uiView: ASAuthorizationAppleIDButton, context: Context) {
        context.coordinator.action = action
        uiView.accessibilityIdentifier = "mambo-sign-in-apple"
        applyState(to: uiView, environmentEnabled: context.environment.isEnabled)
    }

    func sizeThatFits(
        _ proposal: ProposedViewSize, uiView: ASAuthorizationAppleIDButton, context: Context
    ) -> CGSize? {
        let width = proposal.width.flatMap { $0.isFinite && $0 > 0 ? $0 : nil } ?? 280
        let height = proposal.height.flatMap { $0.isFinite && $0 > 0 ? $0 : nil } ?? 54
        return CGSize(width: width, height: height)
    }

    private func applyState(to button: ASAuthorizationAppleIDButton, environmentEnabled: Bool) {
        let enabled = isEnabled && environmentEnabled
        button.isEnabled = enabled
        button.alpha = 1.0
    }

    @MainActor final class Coordinator: NSObject {
        var action: @MainActor () -> Void
        init(action: @escaping @MainActor () -> Void) { self.action = action }
        @objc func tapped() { action() }
    }
}
