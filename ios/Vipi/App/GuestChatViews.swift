import SwiftUI
import VipiCore

/// Replaces the composer input once the guest hits the 4-message cap (or receives
/// `403 guest_cap_reached`) while keeping incoming replies readable above.
struct GuestCapComposerCard: View {
    let outboundCap: Int
    let onSaveAccount: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Create your account to keep chatting", systemImage: "person.crop.circle.badge.checkmark")
                .font(.headline)
                .foregroundStyle(VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
            Text(
                "You’ve sent your \(max(1, outboundCap)) starter messages. Create your account to keep this conversation going—your chats stay right here."
            )
            .font(.subheadline)
            .foregroundStyle(VipiDesign.secondary)
            .fixedSize(horizontal: false, vertical: true)
            PrimaryButton(title: "Create your account", action: onSaveAccount)
                .accessibilityIdentifier("guest-cap-save-account")
        }
        .padding(16)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(VipiDesign.highlight.opacity(0.3), lineWidth: 1))
        .padding(.horizontal, 14)
        .padding(.bottom, 10)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("guest-cap-card")
    }
}

/// Calm waiting card for `202 awaiting_inviter`; never redirects to `@rjuniyer`.
struct GuestAwaitingInviterCard: View {
    let busy: Bool
    let onCheckAgain: () -> Void
    let onSignIn: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("Waiting for your friend", systemImage: "clock")
                .font(.headline)
                .foregroundStyle(VipiDesign.ink)
            Text(
                "Your friend’s invite link isn’t active yet. Once they finish signing up, tap Check again to open your encrypted chat."
            )
            .font(.subheadline)
            .foregroundStyle(VipiDesign.secondary)
            .fixedSize(horizontal: false, vertical: true)
            PrimaryButton(title: "Check again", busy: busy, action: onCheckAgain)
                .accessibilityIdentifier("guest-awaiting-retry")
            HStack(spacing: 12) {
                Button("Sign in", action: onSignIn)
                    .font(.subheadline.weight(.medium))
                    .frame(minHeight: 44)
                    .accessibilityIdentifier("guest-awaiting-sign-in")
                Spacer()
                Button("Dismiss", action: onDismiss)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(minHeight: 44)
                    .accessibilityIdentifier("guest-awaiting-dismiss")
            }
        }
        .padding(16)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(VipiDesign.outline, lineWidth: 1))
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("guest-awaiting-inviter-card")
    }
}

/// Shown on `404 invite_unavailable` / `person_not_found`; offers explicit organic
/// `@rjuniyer` trial or Sign in without silently redirecting.
struct GuestInviteUnavailableCard: View {
    let busy: Bool
    let onTryDeveloper: () -> Void
    let onSignIn: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("This invitation is unavailable", systemImage: "link.badge.plus")
                .font(.headline)
                .foregroundStyle(VipiDesign.ink)
            Text(
                "The link may have expired or already been used. You can sign in or try a live chat with the developer."
            )
            .font(.subheadline)
            .foregroundStyle(VipiDesign.secondary)
            .fixedSize(horizontal: false, vertical: true)
            PrimaryButton(title: "Try with the developer", busy: busy, action: onTryDeveloper)
                .accessibilityIdentifier("guest-invite-try-developer")
            HStack(spacing: 12) {
                Button("Sign in", action: onSignIn)
                    .font(.subheadline.weight(.medium))
                    .frame(minHeight: 44)
                    .accessibilityIdentifier("guest-invite-unavailable-sign-in")
                Spacer()
                Button("Dismiss", action: onDismiss)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(minHeight: 44)
                    .accessibilityIdentifier("guest-invite-unavailable-dismiss")
            }
        }
        .padding(16)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(VipiDesign.outline, lineWidth: 1))
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("guest-invite-unavailable-card")
    }
}

/// Non-looping recovery card for `401 guest_expired` or `403 account_deleted`.
struct GuestExpiredRecoveryCard: View {
    let accountDeleted: Bool
    let onSaveAccount: (() -> Void)?
    let onStartFresh: () -> Void
    let onDeleteAccount: (() -> Void)?

    var body: some View {
        ContentUnavailableView {
            Label(
                accountDeleted ? "Guest account deleted" : "Your starter chat expired",
                systemImage: "clock.badge.exclamationmark"
            )
        } description: {
            Text(
                accountDeleted
                    ? "This starter chat account has been deleted. You can start fresh anytime."
                    : "Starter chats expire after 7 days. Start fresh or sign in with a full account."
            )
        } actions: {
            if !accountDeleted, let onSaveAccount {
                Button("Sign in", action: onSaveAccount)
                    .buttonStyle(.borderedProminent)
                    .foregroundStyle(VipiDesign.onHighlight)
                    .accessibilityIdentifier("guest-expired-sign-in")
            }
            Button("Start fresh", action: onStartFresh)
                .buttonStyle(.bordered)
                .accessibilityIdentifier("guest-expired-start-fresh")
            if !accountDeleted, let onDeleteAccount {
                Button(role: .destructive, action: onDeleteAccount) {
                    VipiBrandText(
                        "Delete Vipi account",
                        foregroundColor: VipiDesign.destructiveText,
                        useBrandTint: false
                    )
                }
                .buttonStyle(.borderless)
                .accessibilityIdentifier("guest-expired-delete")
            }
        }
        .accessibilityIdentifier("guest-expired-recovery")
    }
}

/// Tracks in-flight recovery actions for `GuestClaimCollisionInlineCard`, guaranteeing
/// `resolving` always resets via `defer` when recovery fails or is cancelled.
@MainActor @Observable final class GuestClaimCollisionState {
    private(set) var resolving = false

    @discardableResult
    func perform(_ action: () async -> Bool) async -> Bool {
        guard !resolving else { return false }
        resolving = true
        defer { resolving = false }
        return await action()
    }
}

/// Inline recovery card shown directly inside `OnboardingAccountSheet` on
/// `409 account_already_exists` during guest claim (no modal sheet popup).
struct GuestClaimCollisionInlineCard: View {
    let busy: Bool
    let onSignInExisting: () async -> Bool
    let onUseAnotherEmail: () async -> Bool
    @State private var actionState = GuestClaimCollisionState()

    var body: some View {
        let resolving = actionState.resolving
        VStack(alignment: .leading, spacing: 12) {
            Label("Account already exists", systemImage: "exclamationmark.circle.fill")
                .font(.headline)
                .foregroundStyle(VipiDesign.destructive)
                .accessibilityAddTraits(.isHeader)
            VipiBrandText(
                "That email is already linked to a Vipi account. Sign in to that account (which discards this starter chat) or use a different email to keep this conversation.",
                font: .subheadline,
                baseFontSize: 15,
                foregroundColor: VipiDesign.ink
            )
            .fixedSize(horizontal: false, vertical: true)
            PrimaryButton(title: "Use a different email", busy: busy || resolving) {
                Task { @MainActor in
                    await actionState.perform(onUseAnotherEmail)
                }
            }
            .accessibilityIdentifier("guest-collision-another-email")
            Button(role: .destructive) {
                Task { @MainActor in
                    await actionState.perform(onSignInExisting)
                }
            } label: {
                Text("Sign in to existing account")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiDesign.destructive)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .contentShape(Rectangle())
                    .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14)
                            .strokeBorder(VipiDesign.destructive.opacity(0.65), lineWidth: 1)
                    )
            }
            .disabled(busy || resolving)
            .accessibilityIdentifier("guest-collision-sign-in-existing")
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.destructive.opacity(0.08), in: RoundedRectangle(cornerRadius: 16))
        .overlay(
            RoundedRectangle(cornerRadius: 16)
                .strokeBorder(VipiDesign.destructive.opacity(0.4), lineWidth: 1)
        )
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("guest-collision-inline")
    }
}

/// Separate optional post-claim prompt shown only when `origin == .invite` and the
/// claimed peer was not the developer. Keeps the friend thread open seamlessly.
struct GuestPostClaimDeveloperCard: View {
    let busy: Bool
    let errorMessage: String?
    let onAdd: () -> Void
    let onSkip: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Add the developer to practice?")
                .font(.headline)
                .foregroundStyle(VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
            Text("Optional—your friend chat stays open. You can also start a chat anytime from New chat.")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            if let errorMessage {
                Text(errorMessage)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.destructiveText)
                    .fixedSize(horizontal: false, vertical: true)
            }
            HStack(spacing: 12) {
                PrimaryButton(title: "Add", busy: busy, action: onAdd)
                    .accessibilityIdentifier("guest-post-claim-add-developer")
                Button("Skip", action: onSkip)
                    .font(.body.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(minWidth: 72, minHeight: 50)
                    .disabled(busy)
                    .accessibilityIdentifier("guest-post-claim-skip-developer")
            }
        }
        .padding(16)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18))
        .overlay(RoundedRectangle(cornerRadius: 18).strokeBorder(VipiDesign.highlight.opacity(0.3), lineWidth: 1))
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("guest-post-claim-developer-card")
    }
}
