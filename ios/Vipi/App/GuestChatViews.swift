import SwiftUI
import VipiCore

/// Subtle persistent starter-message meter (`1 of 4` / `4 of 4`) with an early
/// `"Save your account"` escape hatch inside the guest conversation.
struct GuestOutboundMeterBanner: View {
    let outboundCount: Int
    let outboundCap: Int
    let onSaveAccount: () -> Void

    private var safeCap: Int { max(1, outboundCap) }
    private var clampedCount: Int { min(safeCap, max(0, outboundCount)) }

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text("\(clampedCount) of \(safeCap) starter messages")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .monospacedDigit()
                    .accessibilityIdentifier("guest-outbound-meter")
                ProgressView(value: Double(clampedCount), total: Double(safeCap))
                    .tint(VipiDesign.highlight)
                    .frame(maxWidth: 120)
            }
            Spacer(minLength: 8)
            Button("Save your account", action: onSaveAccount)
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
                .accessibilityIdentifier("guest-banner-save-account")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 4)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14))
        .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(VipiDesign.outline, lineWidth: 1))
        .padding(.horizontal, 14)
    }
}

/// Replaces the composer input once the guest hits the 4-message cap (or receives
/// `403 guest_cap_reached`) while keeping incoming replies readable above.
struct GuestCapComposerCard: View {
    let outboundCap: Int
    let onSaveAccount: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("Save your account to keep chatting", systemImage: "person.crop.circle.badge.checkmark")
                .font(.headline)
                .foregroundStyle(VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
            Text(
                "You’ve sent your \(max(1, outboundCap)) starter messages. Save your account to keep this conversation going—your chats stay right here."
            )
            .font(.subheadline)
            .foregroundStyle(VipiDesign.secondary)
            .fixedSize(horizontal: false, vertical: true)
            PrimaryButton(title: "Save your account", action: onSaveAccount)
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
                "The link may have expired or already been used. You can sign in or try a live chat with @rjuniyer (developer)."
            )
            .font(.subheadline)
            .foregroundStyle(VipiDesign.secondary)
            .fixedSize(horizontal: false, vertical: true)
            PrimaryButton(title: "Try with @rjuniyer", busy: busy, action: onTryDeveloper)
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
                Button("Delete Vipi account", role: .destructive, action: onDeleteAccount)
                    .buttonStyle(.borderless)
                    .accessibilityIdentifier("guest-expired-delete")
            }
        }
        .accessibilityIdentifier("guest-expired-recovery")
    }
}

/// Subtle persistent banner on the inbox reminding guest users they can save anytime.
struct GuestInboxBanner: View {
    let outboundCount: Int
    let outboundCap: Int
    let onSaveAccount: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Starter chat")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Text("\(min(max(1, outboundCap), max(0, outboundCount))) of \(max(1, outboundCap)) starter messages")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                    .monospacedDigit()
            }
            Spacer(minLength: 8)
            Button("Save your account", action: onSaveAccount)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
                .frame(minHeight: 44)
                .accessibilityIdentifier("guest-inbox-save-account")
        }
        .padding(14)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.outline, lineWidth: 1))
        .accessibilityIdentifier("guest-inbox-banner")
    }
}

/// Shown on `409 account_already_exists` during guest claim.
struct GuestClaimCollisionSheet: View {
    let busy: Bool
    let onSignInExisting: () -> Void
    let onUseAnotherEmail: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var resolving = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Image(systemName: "person.2.circle")
                        .font(.system(size: 40))
                        .foregroundStyle(VipiDesign.highlight)
                        .accessibilityHidden(true)
                    Text("An account already exists")
                        .font(.title2.bold())
                        .accessibilityAddTraits(.isHeader)
                    Text(
                        "That email is already linked to a Vipi account. You can sign in to it (which discards this starter chat) or use another email to keep this conversation."
                    )
                    .font(.body)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    PrimaryButton(title: "Use another email", busy: busy || resolving) {
                        guard !resolving else { return }
                        resolving = true
                        onUseAnotherEmail()
                        dismiss()
                    }
                    .accessibilityIdentifier("guest-collision-another-email")
                    Button(role: .destructive) {
                        guard !resolving else { return }
                        resolving = true
                        onSignInExisting()
                        dismiss()
                    } label: {
                        Text("Sign in to existing account")
                            .font(.body.weight(.semibold))
                            .frame(maxWidth: .infinity, minHeight: 50)
                            .contentShape(Rectangle())
                            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                            .overlay(
                                RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.destructive, lineWidth: 1)
                            )
                    }
                    .disabled(busy || resolving)
                    .accessibilityIdentifier("guest-collision-sign-in-existing")
                }
                .padding(24)
            }
            .background(VipiDesign.canvas)
            .navigationTitle("Account")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
        .presentationDetents([.large])
    }
}

/// Separate optional post-claim prompt shown only when `origin == .invite` and the
/// claimed peer was not `@rjuniyer`. Keeps the friend thread open seamlessly.
struct GuestPostClaimDeveloperCard: View {
    let busy: Bool
    let errorMessage: String?
    let onAdd: () -> Void
    let onSkip: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Add @rjuniyer (developer) to practice?")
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
