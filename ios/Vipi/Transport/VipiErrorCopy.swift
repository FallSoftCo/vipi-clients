import Foundation

/// Identifies which user-facing flow produced a `ServiceFailure` so shared copy
/// stays accurate when the same HTTP status or code means something slightly different.
enum VipiErrorContext: Sendable {
    case direct
    case group
    case auth
    case invitation
}

/// Structured localized message metadata for a server or local error code.
struct VipiErrorDescriptor: Equatable, Sendable {
    /// Canonical English key present in `ios/Vipi/Localizable.xcstrings`.
    let key: String
    /// `true` when retrying the exact same request cannot succeed without user action or new input.
    let isTerminal: Bool

    var localizedMessage: String {
        String(localized: String.LocalizationValue(key))
    }
}

/// Single source of truth mapping real `vipi-backend` HTTP/JSON error codes
/// (plus client-generated call/media codes) to calm, truthful, localized copy.
enum VipiErrorCopy {
    // Reusable keys already shipped in Localizable.xcstrings or added in I7.
    private static let keySignInAgain =
        "Please sign in again to reconnect your account. Your saved conversations are still on this device."
    private static let keyRateLimited =
        "Please wait a moment before trying again. Your messages are saved."
    private static let keyAuthRateLimited =
        "Too many attempts. Wait a few minutes and try again."
    private static let keyTempUnavailable =
        "Vipi is temporarily unavailable. Your saved messages are safe on this device—try again shortly."
    private static let keyTooLarge =
        "This item is too large to send. Try a smaller file or shorter message."
    private static let keyMediaBusy =
        "Attachment storage is busy right now. Your draft is saved—try again in a moment."
    private static let keyMediaUnavailable =
        "This attachment is no longer available."
    private static let keyMediaAlreadyProcessed =
        "This attachment was already processed. Send it again as a new message if needed."
    private static let keyMediaNotReady =
        "This attachment isn’t ready yet. Please try again in a moment."
    private static let keyPermissionDenied =
        "You don’t have permission to do that."
    private static let keyItemUnavailable =
        "This item is no longer available."
    private static let keyAuthTempUnavailable =
        "Sign-in is temporarily unavailable. Please try again in a moment."
    private static let keyAccountDeleted =
        "This account has been deleted."
    private static let keyAccountDeletionPending =
        "Account deletion is already in progress for this account."
    private static let keyAccountDeletionTempUnavailable =
        "Account deletion status is temporarily unavailable. Please try again in a moment."
    private static let keyAccountRestricted =
        "This account is currently restricted and can’t complete this action."
    private static let keyAccountUnavailable =
        "This account isn’t available for this action. Sign in again to check your account."
    private static let keyProfileRequired =
        "Finish setting up your profile before continuing."
    private static let keyProfileAlreadyExists =
        "A profile is already set up for this account."
    private static let keyFallsoftSignInRequired =
        "Sign in with your account to continue."
    private static let keyGuestUnavailable =
        "Starter chats aren’t available right now. Please try again later."
    private static let keyFullAccountRequired =
        "Create your account to keep using this feature."
    private static let keyGuestAccountRequired =
        "That action needs a starter chat session."
    private static let keyGuestPeerNotAllowed =
        "Starter chats can message only the person who invited you or the developer."
    private static let keyGuestTextOnly =
        "Starter chats support text messages only. Create your account to send photos, videos, or voice notes."
    private static let keyGuestCallsDisabled =
        "Create your account to make voice calls."
    private static let keyGuestCapReached =
        "You’ve reached your starter message limit. Create your account to keep chatting."
    private static let keyGuestExpired =
        "Your starter chat has expired. Start fresh or sign in to continue."
    private static let keyAccountAlreadyExists =
        "An account already exists for that email. Sign in to it or use another email."
    private static let keyAttestationFailed =
        "This device couldn’t be verified right now. Please try again later."
    private static let keyAwaitingInviter =
        "Waiting for your friend to finish signing up."
    private static let keyDeviceRegistrationConflict =
        "This device couldn’t be registered because of a conflict. Sign in again to continue."
    private static let keyGroupChanged =
        "The group changed. Refresh to review the people, then send your message again."
    private static let keyGroupFull =
        "This group is full."
    private static let keyGroupsNotAvailable =
        "Groups aren’t available on this service yet."
    private static let keyGroupUnavailable =
        "This group is no longer available."
    private static let keyGroupMemberUnavailable =
        "That person is no longer in this group."
    private static let keyGroupInvitationUnavailable =
        "This group invitation is no longer available."
    private static let keyGroupInviteLinkInvalid =
        "This group invite link is no longer valid. Ask a group admin for a new link."
    private static let keyGroupAlreadyMember =
        "That person is already in this group."
    private static let keyGroupPermissionDenied =
        "You don’t have permission to make that group change."
    private static let keyGroupJoinRequestsFull =
        "This group has too many pending join requests right now. Try again after an admin reviews them."
    private static let keyGroupLimitReached =
        "You’ve reached a temporary group limit. Please wait a bit before trying again."
    private static let keyGroupUpdateRequired =
        "Update Vipi on all participating devices to continue using this group."
    private static let keyGroupUpgradeNotReady =
        "This group isn’t ready to upgrade yet. Try again after members update Vipi."
    private static let keyGroupDeviceStateInvalid =
        "Someone’s device needs to reconnect before this group change can finish."
    private static let keyGroupConflict =
        "This group change conflicted with another update. Refresh the group and try again."
    private static let keyGroupInvalidTitle =
        "Give your group a name with 1–80 characters."
    private static let keyGroupInvalidRequest =
        "This group request couldn’t be processed. Update Vipi or refresh the group and try again."
    private static let keyGroupMemberDeviceUnavailable =
        "Someone needs to reconnect their device before this message can be sent to everyone."
    private static let keyGroupIdentityChanged =
        "Someone’s encryption identity changed. Review their encryption details before sending."
    private static let keyConversationUnavailable =
        "This conversation is no longer available."
    private static let keyMessageNotFound =
        "That message is no longer available on the server."
    private static let keyClockAhead =
        "Check your device’s date and time settings, then try again."
    private static let keyKeysRefreshNeeded =
        "Encryption keys need to refresh before this message can be sent. Reopen Vipi when online and try again."
    private static let keyInvalidRecipient =
        "This recipient couldn’t be reached. Check who you’re messaging and try again."
    private static let keyReactionsNeedUpdate =
        "Reactions require an updated app on both devices."
    private static let keyInvalidMediaRefs =
        "One or more attachments couldn’t be verified. Try sending them again."
    private static let keyNotificationSettingsFailed =
        "Notification settings couldn’t be updated right now. Try again in a moment."
    private static let keyInvitationsTempUnavailable =
        "Invitations are temporarily unavailable. Please try again in a moment."
    private static let keyInviteUnavailable =
        "This invitation is unavailable."
    private static let keyCallingTempUnavailable =
        "Voice calling is temporarily unavailable. Try again in a moment."
    private static let keyInvalidRequest =
        "This request couldn’t be completed. Update Vipi and try again."
    private static let keyDeletionReceiptUnavailable =
        "This deletion receipt is no longer available."
    private static let keyDeletionConflict =
        "This deletion request conflicted with an earlier request."
    private static let keyDeletionNotVerified =
        "We couldn’t verify your deletion request. Please sign in again."
    private static let keyInvalidDeletionRequest =
        "This deletion request couldn’t be submitted. Check your details and try again."
    private static let keyReportConsentRequired =
        "Confirm your consent before submitting this report."
    private static let keyReportAlreadySubmitted =
        "This report was already submitted."
    private static let keyReportLimitReached =
        "You’ve reached the report limit for now. Please try again later."
    private static let keyReportUnavailable =
        "This report is no longer available."
    private static let keyInvalidReport =
        "This report couldn’t be submitted. Please check your entry and try again."
    private static let keyIdentityLinkFailed =
        "That account link couldn’t be completed. Sign in with the right account and try again."
    private static let keyPurchaseInvalid =
        "This purchase couldn’t be verified. Check your App Store account and try again."
    private static let keyPurchaseAccountMismatch =
        "This purchase is linked to a different Vipi account."
    private static let keyPurchaseEnvironmentMismatch =
        "This purchase doesn’t match this app environment."
    private static let keyPurchasePending =
        "We’re still confirming your purchase. Please try again in a moment."
    private static let keyPurchasesUnavailable =
        "Purchases aren’t available right now."
    private static let keySubscriptionRequired =
        "An active subscription is required for this feature."
    private static let keyMonthlyAllowanceReached =
        "You’ve reached this month’s usage limit."
    private static let keyBotTempUnavailable =
        "This assistant is temporarily unavailable. Please try again in a moment."
    private static let keyBotReplyInProgress =
        "A reply is already in progress. Please wait a moment."
    private static let keyConfirmConsent =
        "Confirm your consent before continuing."
    private static let keyFeatureUnavailable =
        "This feature isn’t available right now."
    private static let keyMessageUndelivered =
        "A message couldn’t be delivered. Your other conversations can continue."

    /// Canonical table of every real client-facing `vipi-backend` error code mapped here.
    static let mappedBackendCodes: [String: VipiErrorDescriptor] = [
        // Media & request sizing (413 / 408 / 409 / 429 / 503 / 507)
        "request_too_large": .init(key: keyTooLarge, isTerminal: true),
        "media_too_large": .init(key: keyTooLarge, isTerminal: true),
        "media_upload_invalid": .init(key: keyTooLarge, isTerminal: true),
        "media_busy": .init(key: keyMediaBusy, isTerminal: false),
        "media_storage_full": .init(key: keyMediaBusy, isTerminal: false),
        "media_storage_unavailable": .init(key: keyMediaBusy, isTerminal: false),
        "media_draining": .init(key: keyMediaBusy, isTerminal: false),
        "media_transfer_timeout": .init(key: keyMediaBusy, isTerminal: false),
        "media_upload_timeout": .init(key: keyMediaBusy, isTerminal: false),
        "media_unavailable": .init(key: keyMediaUnavailable, isTerminal: true),
        "media_upload_cancelled": .init(key: keyMediaUnavailable, isTerminal: true),
        "media_already_sent": .init(key: keyMediaAlreadyProcessed, isTerminal: true),
        "media_id_conflict": .init(key: keyMediaAlreadyProcessed, isTerminal: true),
        "media_not_ready": .init(key: keyMediaNotReady, isTerminal: false),
        "media_upload_incomplete": .init(key: keyMediaNotReady, isTerminal: false),
        "media_upload_in_progress": .init(key: keyMediaNotReady, isTerminal: false),
        "media_direct_upload_required": .init(key: keyInvalidRequest, isTerminal: true),
        "media_direct_download_required": .init(key: keyInvalidRequest, isTerminal: true),
        "invalid_media_references": .init(key: keyInvalidMediaRefs, isTerminal: true),

        // Auth, account, profile & device lifecycle
        "auth_service_unavailable": .init(key: keyAuthTempUnavailable, isTerminal: false),
        "magic_auth_unavailable": .init(key: keyAuthTempUnavailable, isTerminal: false),
        "account_deleted": .init(key: keyAccountDeleted, isTerminal: true),
        "account_deletion_pending": .init(key: keyAccountDeletionPending, isTerminal: true),
        "account_deletion_unavailable": .init(key: keyAccountDeletionTempUnavailable, isTerminal: false),
        "deletion_status_unavailable": .init(key: keyAccountDeletionTempUnavailable, isTerminal: false),
        "account_restricted": .init(key: keyAccountRestricted, isTerminal: true),
        "account_unavailable": .init(key: keyAccountUnavailable, isTerminal: true),
        "account_changed": .init(key: keyAccountUnavailable, isTerminal: true),
        "profile_required": .init(key: keyProfileRequired, isTerminal: true),
        "profile_already_exists": .init(key: keyProfileAlreadyExists, isTerminal: true),
        "fallsoft_sign_in_required": .init(key: keyFallsoftSignInRequired, isTerminal: true),
        "account_already_exists": .init(key: keyAccountAlreadyExists, isTerminal: true),
        "attestation_failed": .init(key: keyAttestationFailed, isTerminal: true),
        "attestation_not_configured": .init(key: keyAttestationFailed, isTerminal: false),
        "awaiting_inviter": .init(key: keyAwaitingInviter, isTerminal: false),
        "full_account_required": .init(key: keyFullAccountRequired, isTerminal: true),
        "guest_account_required": .init(key: keyGuestAccountRequired, isTerminal: true),
        "guest_calls_disabled": .init(key: keyGuestCallsDisabled, isTerminal: true),
        "guest_cap_reached": .init(key: keyGuestCapReached, isTerminal: true),
        "guest_expired": .init(key: keyGuestExpired, isTerminal: true),
        "guest_peer_not_allowed": .init(key: keyGuestPeerNotAllowed, isTerminal: true),
        "guest_text_only": .init(key: keyGuestTextOnly, isTerminal: true),
        "guest_unavailable": .init(key: keyGuestUnavailable, isTerminal: false),
        "invalid_device_credential": .init(key: keySignInAgain, isTerminal: true),
        "device_registration_conflict": .init(key: keyDeviceRegistrationConflict, isTerminal: true),
        "device_replacement_confirmation_required": .init(
            key: "This account is already active on another device. Moving your account needs a separate confirmation.",
            isTerminal: true
        ),
        "recent_sign_in_required": .init(key: keySignInAgain, isTerminal: true),
        "sign_in_required": .init(key: keySignInAgain, isTerminal: true),
        "device_revoked": .init(key: keySignInAgain, isTerminal: true),
        "forbidden": .init(key: keyPermissionDenied, isTerminal: true),
        "service_not_available": .init(
            key: "Vipi isn’t available for this account right now. Please try again later.",
            isTerminal: true
        ),

        // Profile & people
        "username_unavailable": .init(key: "That username isn’t available. Try another.", isTerminal: true),
        "username_change_cooldown": .init(key: "You can change your username once every 30 days.", isTerminal: true),
        "person_not_found": .init(
            key: "No one was found with that username. Check the spelling with your friend.",
            isTerminal: true
        ),
        "invalid_email": .init(key: "Enter a valid email address.", isTerminal: true),
        "invalid_magic_code": .init(key: "That code didn’t work or expired. Try again.", isTerminal: true),

        // Groups (v1 & v2)
        "group_epoch_changed": .init(key: keyGroupChanged, isTerminal: false),
        "group_recipients_changed": .init(key: keyGroupChanged, isTerminal: false),
        "stale_group_epoch": .init(key: keyGroupChanged, isTerminal: false),
        "group_full": .init(key: keyGroupFull, isTerminal: true),
        "groups_not_available": .init(key: keyGroupsNotAvailable, isTerminal: true),
        "group_unavailable": .init(key: keyGroupUnavailable, isTerminal: true),
        "group_member_unavailable": .init(key: keyGroupMemberUnavailable, isTerminal: true),
        "group_invitation_unavailable": .init(key: keyGroupInvitationUnavailable, isTerminal: true),
        "group_invite_link_unavailable": .init(key: keyGroupInviteLinkInvalid, isTerminal: true),
        "invalid_group_invite_link": .init(key: keyGroupInviteLinkInvalid, isTerminal: true),
        "group_already_member": .init(key: keyGroupAlreadyMember, isTerminal: true),
        "group_permission_denied": .init(key: keyGroupPermissionDenied, isTerminal: true),
        "group_join_requests_full": .init(key: keyGroupJoinRequestsFull, isTerminal: false),
        "group_limit_reached": .init(key: keyGroupLimitReached, isTerminal: false),
        "group_invitation_limit": .init(key: keyGroupLimitReached, isTerminal: false),
        "group_cancellation_limit": .init(key: keyGroupLimitReached, isTerminal: false),
        "group_protocol_upgrade_required": .init(key: keyGroupUpdateRequired, isTerminal: true),
        "group_protocol_upgraded": .init(key: keyGroupUpdateRequired, isTerminal: true),
        "group_v2_required": .init(key: keyGroupUpdateRequired, isTerminal: true),
        "group_upgrade_not_ready": .init(key: keyGroupUpgradeNotReady, isTerminal: false),
        "group_device_state_invalid": .init(key: keyGroupDeviceStateInvalid, isTerminal: false),
        "group_member_device_unavailable": .init(key: keyGroupMemberDeviceUnavailable, isTerminal: false),
        "group_operation_cancelled": .init(key: keyGroupConflict, isTerminal: false),
        "group_operation_outcome_unavailable": .init(key: keyGroupConflict, isTerminal: false),
        "group_request_conflict": .init(key: keyGroupConflict, isTerminal: false),
        "group_control_already_admitted": .init(key: keyGroupConflict, isTerminal: false),
        "invalid_group_title": .init(key: keyGroupInvalidTitle, isTerminal: true),
        "invalid_join_request_batch": .init(key: keyGroupInvalidRequest, isTerminal: true),
        "invalid_group_operation_descriptor": .init(key: keyGroupInvalidRequest, isTerminal: true),
        "invalid_group_envelope": .init(key: keyGroupInvalidRequest, isTerminal: true),
        "invalid_atomic_group_control": .init(key: keyGroupInvalidRequest, isTerminal: true),
        "invalid_skdm_request": .init(key: keyGroupInvalidRequest, isTerminal: true),

        // Direct messaging, keys, clock & delivery
        "conversation_unavailable": .init(key: keyConversationUnavailable, isTerminal: true),
        "message_not_found": .init(key: keyMessageNotFound, isTerminal: true),
        "message_expired": .init(
            key: "This message expired before delivery. You can send it again.",
            isTerminal: true
        ),
        "recipient_queue_full": .init(key: keyRateLimited, isTerminal: false),
        "clock_ahead": .init(key: keyClockAhead, isTerminal: true),
        "key_claim_expired": .init(key: keyKeysRefreshNeeded, isTerminal: false),
        "key_claim_conflict": .init(key: keyKeysRefreshNeeded, isTerminal: false),
        "key_pool_full": .init(key: keyKeysRefreshNeeded, isTerminal: true),
        "prekeys_required": .init(key: keyKeysRefreshNeeded, isTerminal: false),
        "one_time_prekeys_required": .init(key: keyKeysRefreshNeeded, isTerminal: false),
        "signed_key_conflict": .init(key: keyKeysRefreshNeeded, isTerminal: true),
        "last_resort_kem_conflict": .init(key: keyKeysRefreshNeeded, isTerminal: true),
        "key_revision_conflict": .init(key: keyKeysRefreshNeeded, isTerminal: true),
        "identity_replacement_required": .init(key: keyKeysRefreshNeeded, isTerminal: true),
        "invalid_last_resort_kem_signature": .init(key: keyKeysRefreshNeeded, isTerminal: true),
        "invalid_key_claim_batch": .init(key: keyKeysRefreshNeeded, isTerminal: true),
        "recipient_keys_unavailable": .init(
            key: "Your friend needs to open Vipi before this first message can be sent. Your message is saved.",
            isTerminal: false
        ),
        "recipient_identity_changed": .init(key: keyMessageUndelivered, isTerminal: true),
        "recipient_unavailable": .init(key: keyMessageUndelivered, isTerminal: true),
        "message_id_conflict": .init(key: keyMessageUndelivered, isTerminal: true),
        "invalid_ciphertext": .init(key: keyMessageUndelivered, isTerminal: true),
        "invalid_ciphertext_size": .init(key: keyMessageUndelivered, isTerminal: true),
        "invalid_cipher_type": .init(key: keyMessageUndelivered, isTerminal: true),
        "invalid_recipient": .init(key: keyInvalidRecipient, isTerminal: true),
        "chat_features_backlog_full": .init(key: "Reactions are busy. Try again shortly.", isTerminal: false),
        "chat_features_unavailable": .init(key: keyReactionsNeedUpdate, isTerminal: true),
        "invalid_chat_features": .init(key: keyReactionsNeedUpdate, isTerminal: true),
        "recipient_media_unsupported": .init(
            key: "Attachments aren’t available for this chat right now.",
            isTerminal: true
        ),
        "call_conversation_required": .init(
            key: "Send a message first to start a conversation before calling this friend.",
            isTerminal: true
        ),

        // Push, events, calling, invitations & general availability
        "invalid_push_level": .init(key: keyNotificationSettingsFailed, isTerminal: true),
        "invalid_push_registration": .init(key: keyNotificationSettingsFailed, isTerminal: true),
        "push_registration_conflict": .init(key: keyNotificationSettingsFailed, isTerminal: false),
        "notification_unavailable": .init(key: keyNotificationSettingsFailed, isTerminal: false),
        "invitations_unavailable": .init(key: keyInvitationsTempUnavailable, isTerminal: false),
        "invite_unavailable": .init(key: keyInviteUnavailable, isTerminal: true),
        "calling_turn_unavailable": .init(key: keyCallingTempUnavailable, isTerminal: false),
        "calling_turn_unconfigured": .init(key: keyCallingTempUnavailable, isTerminal: false),
        "events_unavailable": .init(key: keyTempUnavailable, isTerminal: false),
        "recovery_hold": .init(key: keyTempUnavailable, isTerminal: false),
        "service_unavailable": .init(key: keyTempUnavailable, isTerminal: false),
        "internal_server_error": .init(key: keyTempUnavailable, isTerminal: false),
        "too_many_requests": .init(key: keyRateLimited, isTerminal: false),
        "invalid_request": .init(key: keyInvalidRequest, isTerminal: true),
        "invalid_inbox_cursor": .init(key: keyInvalidRequest, isTerminal: true),
        "invalid_urgency": .init(key: keyInvalidRequest, isTerminal: true),

        // Account deletion
        "deletion_receipt_unavailable": .init(key: keyDeletionReceiptUnavailable, isTerminal: true),
        "deletion_request_conflict": .init(key: keyDeletionConflict, isTerminal: true),
        "deletion_request_not_verified": .init(key: keyDeletionNotVerified, isTerminal: true),
        "invalid_deletion_request": .init(key: keyInvalidDeletionRequest, isTerminal: true),

        // Safety reports
        "report_consent_required": .init(key: keyReportConsentRequired, isTerminal: true),
        "report_id_conflict": .init(key: keyReportAlreadySubmitted, isTerminal: true),
        "report_limit_reached": .init(key: keyReportLimitReached, isTerminal: false),
        "report_unavailable": .init(key: keyReportUnavailable, isTerminal: true),
        "invalid_report": .init(key: keyInvalidReport, isTerminal: true),
        "invalid_bot_report": .init(key: keyInvalidReport, isTerminal: true),

        // Identity linking
        "identity_link_account_unavailable": .init(key: keyIdentityLinkFailed, isTerminal: true),
        "identity_link_authority_mismatch": .init(key: keyIdentityLinkFailed, isTerminal: true),
        "identity_link_conflict": .init(key: keyIdentityLinkFailed, isTerminal: true),
        "identity_link_invalid": .init(key: keyIdentityLinkFailed, isTerminal: true),
        "identity_link_unavailable": .init(key: keyFeatureUnavailable, isTerminal: true),

        // Billing & legacy assistant routes
        "purchase_invalid": .init(key: keyPurchaseInvalid, isTerminal: true),
        "purchase_reference_corrupt": .init(key: keyPurchaseInvalid, isTerminal: true),
        "purchase_account_mismatch": .init(key: keyPurchaseAccountMismatch, isTerminal: true),
        "purchase_environment_mismatch": .init(key: keyPurchaseEnvironmentMismatch, isTerminal: true),
        "purchase_sync_conflict": .init(key: keyPurchasePending, isTerminal: false),
        "purchase_acknowledgement_pending": .init(key: keyPurchasePending, isTerminal: false),
        "purchase_verification_unavailable": .init(key: keyPurchasePending, isTerminal: false),
        "purchases_unavailable": .init(key: keyPurchasesUnavailable, isTerminal: true),
        "base_subscription_required": .init(key: keySubscriptionRequired, isTerminal: true),
        "bot_subscription_required": .init(key: keySubscriptionRequired, isTerminal: true),
        "monthly_allowance_reached": .init(key: keyMonthlyAllowanceReached, isTerminal: true),
        "bot_busy": .init(key: keyBotTempUnavailable, isTerminal: false),
        "bot_temporarily_unavailable": .init(key: keyBotTempUnavailable, isTerminal: false),
        "bot_reply_unconfirmed": .init(key: keyBotTempUnavailable, isTerminal: false),
        "bot_reply_in_progress": .init(key: keyBotReplyInProgress, isTerminal: false),
        "bot_consent_required": .init(key: keyConfirmConsent, isTerminal: true),
        "bot_context_too_large": .init(key: keyTooLarge, isTerminal: true),
        "bot_request_not_found": .init(key: keyFeatureUnavailable, isTerminal: true),
        "bot_unavailable": .init(key: keyFeatureUnavailable, isTerminal: true)
    ]

    static func descriptor(
        for failure: ServiceFailure,
        context: VipiErrorContext = .direct
    ) -> VipiErrorDescriptor? {
        descriptor(code: failure.code, status: failure.status, context: context)
    }

    static func descriptor(
        code: String,
        status: Int = 0,
        context: VipiErrorContext = .direct
    ) -> VipiErrorDescriptor? {
        if context == .group, code == "recipient_identity_changed" {
            return VipiErrorDescriptor(key: keyGroupIdentityChanged, isTerminal: true)
        }
        if context == .auth || context == .invitation, code == "too_many_requests" {
            return VipiErrorDescriptor(key: keyAuthRateLimited, isTerminal: false)
        }
        if let mapped = mappedBackendCodes[code] {
            return mapped
        }
        switch status {
        case 413:
            return VipiErrorDescriptor(key: keyTooLarge, isTerminal: true)
        case 429:
            return VipiErrorDescriptor(
                key: (context == .auth || context == .invitation) ? keyAuthRateLimited : keyRateLimited,
                isTerminal: false
            )
        case 401:
            return VipiErrorDescriptor(key: keySignInAgain, isTerminal: true)
        case 403:
            return VipiErrorDescriptor(key: keyPermissionDenied, isTerminal: true)
        case 404:
            return VipiErrorDescriptor(key: keyItemUnavailable, isTerminal: true)
        case 408, 500, 502, 503, 504, 507:
            return VipiErrorDescriptor(key: keyTempUnavailable, isTerminal: false)
        default:
            return nil
        }
    }

    static func message(
        for failure: ServiceFailure,
        context: VipiErrorContext = .direct
    ) -> String? {
        descriptor(for: failure, context: context)?.localizedMessage
    }

    static func isTransientBillingOutage(_ error: Error) -> Bool {
        if error is URLError { return true }
        if let failure = error as? ServiceFailure {
            return failure.status == 0 || failure.status == 408 || failure.status == 429 || failure.status >= 500
                || failure.code == "purchase_verification_unavailable"
        }
        return false
    }

    static func isBillingPurchaseSyncConflict(_ error: Error) -> Bool {
        guard let failure = error as? ServiceFailure else { return false }
        return failure.status == 409 && failure.code == "purchase_sync_conflict"
    }

    private static let authoritativeBillingRejectionCodes: Set<String> = [
        "purchase_invalid",
        "purchase_reference_corrupt",
        "purchase_account_mismatch",
        "purchase_environment_mismatch",
        "entitlement_revoked",
        "full_account_required",
        "account_unavailable",
        "purchases_unavailable"
    ]

    static func isHardBillingPurchaseRejection(_ error: Error) -> Bool {
        guard let failure = error as? ServiceFailure else { return false }
        if authoritativeBillingRejectionCodes.contains(failure.code) {
            return true
        }
        return failure.status == 400 || failure.status == 422
    }
}
