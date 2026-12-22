package co.fallsoft.vipi.transport

import android.content.Context
import co.fallsoft.vipi.R

/** Identifies which user-facing flow produced a [ServiceFailure]. */
internal enum class VipiErrorContext {
    DIRECT,
    GROUP,
    AUTH,
    INVITATION,
}

/** Structured localized message metadata for a server or client error code. */
internal data class VipiErrorDescriptor(
    val stringRes: Int,
    val fallback: String,
    /**
     * `true` when retrying the exact same request cannot succeed without user action or new input.
     */
    val isTerminal: Boolean,
) {
    fun resolve(context: Context?): String = context?.getString(stringRes) ?: fallback
}

/**
 * Single source of truth mapping real `vipi-backend` HTTP/JSON error codes (plus existing client
 * media/call codes) to calm, truthful, localized copy matching iOS `VipiErrorCopy.swift`.
 */
internal object VipiErrorCopy {
    private val signInAgain =
        VipiErrorDescriptor(
            R.string.auth_reconnect_required,
            "Please sign in again to reconnect your account. Your saved conversations are still on this device.",
            isTerminal = true,
        )
    private val rateLimited =
        VipiErrorDescriptor(
            R.string.chat_rate_limited_notice,
            "Please wait a moment before trying again. Your messages are saved.",
            isTerminal = false,
        )
    private val authRateLimited =
        VipiErrorDescriptor(
            R.string.error_auth_rate_limited,
            "Too many attempts. Wait a few minutes and try again.",
            isTerminal = false,
        )
    private val groupRateLimited =
        VipiErrorDescriptor(
            R.string.group_error_rate_limited,
            "Too many requests right now. Please wait a moment and try again.",
            isTerminal = false,
        )
    private val tempUnavailable =
        VipiErrorDescriptor(
            R.string.error_temp_unavailable,
            "Vipi is temporarily unavailable. Your saved messages are safe on this device—try again shortly.",
            isTerminal = false,
        )
    private val tooLarge =
        VipiErrorDescriptor(
            R.string.error_too_large,
            "This item is too large to send. Try a smaller file or shorter message.",
            isTerminal = true,
        )
    private val mediaBusy =
        VipiErrorDescriptor(
            R.string.error_media_busy,
            "Attachment storage is busy right now. Your draft is saved—try again in a moment.",
            isTerminal = false,
        )
    private val mediaUnavailable =
        VipiErrorDescriptor(
            R.string.error_media_unavailable,
            "This attachment is no longer available.",
            isTerminal = true,
        )
    private val mediaAlreadyProcessed =
        VipiErrorDescriptor(
            R.string.error_media_already_processed,
            "This attachment was already processed. Send it again as a new message if needed.",
            isTerminal = true,
        )
    private val mediaNotReady =
        VipiErrorDescriptor(
            R.string.error_media_not_ready,
            "This attachment isn’t ready yet. Please try again in a moment.",
            isTerminal = false,
        )
    private val permissionDenied =
        VipiErrorDescriptor(
            R.string.error_permission_denied,
            "You don’t have permission to do that.",
            isTerminal = true,
        )
    private val itemUnavailable =
        VipiErrorDescriptor(
            R.string.error_item_unavailable,
            "This item is no longer available.",
            isTerminal = true,
        )
    private val authTempUnavailable =
        VipiErrorDescriptor(
            R.string.error_auth_temp_unavailable,
            "Sign-in is temporarily unavailable. Please try again in a moment.",
            isTerminal = false,
        )
    private val accountDeleted =
        VipiErrorDescriptor(
            R.string.error_account_deleted,
            "This account has been deleted.",
            isTerminal = true,
        )
    private val accountDeletionPending =
        VipiErrorDescriptor(
            R.string.error_account_deletion_pending,
            "Account deletion is already in progress for this account.",
            isTerminal = true,
        )
    private val accountDeletionTempUnavailable =
        VipiErrorDescriptor(
            R.string.error_account_deletion_temp_unavailable,
            "Account deletion status is temporarily unavailable. Please try again in a moment.",
            isTerminal = false,
        )
    private val accountRestricted =
        VipiErrorDescriptor(
            R.string.error_account_restricted,
            "This account is currently restricted and can’t complete this action.",
            isTerminal = true,
        )
    private val accountUnavailable =
        VipiErrorDescriptor(
            R.string.error_account_unavailable,
            "This account isn’t available for this action. Sign in again to check your account.",
            isTerminal = true,
        )
    private val profileRequired =
        VipiErrorDescriptor(
            R.string.error_profile_required,
            "Finish setting up your profile before continuing.",
            isTerminal = true,
        )
    private val profileAlreadyExists =
        VipiErrorDescriptor(
            R.string.error_profile_already_exists,
            "A profile is already set up for this account.",
            isTerminal = true,
        )
    private val fallsoftSignInRequired =
        VipiErrorDescriptor(
            R.string.error_fallsoft_sign_in_required,
            "Sign in with your account to continue.",
            isTerminal = true,
        )
    private val deviceRegistrationConflict =
        VipiErrorDescriptor(
            R.string.error_device_registration_conflict,
            "This device couldn’t be registered because of a conflict. Sign in again to continue.",
            isTerminal = true,
        )
    private val deviceActiveElsewhere =
        VipiErrorDescriptor(
            R.string.device_recovery_active_elsewhere,
            "This account is already active on another device. Moving your account needs a separate confirmation.",
            isTerminal = true,
        )
    private val serviceNotAvailable =
        VipiErrorDescriptor(
            R.string.auth_preview_not_enabled,
            "Vipi is temporarily unavailable for this account. Please try again later.",
            isTerminal = true,
        )
    private val groupChanged =
        VipiErrorDescriptor(
            R.string.group_error_changed_refresh,
            "The group changed. Refresh to review the people, then try again.",
            isTerminal = false,
        )
    private val groupFull =
        VipiErrorDescriptor(
            R.string.group_error_full,
            "This group is already full.",
            isTerminal = true,
        )
    private val groupsNotAvailable =
        VipiErrorDescriptor(
            R.string.group_error_not_available,
            "Groups aren’t available on this service yet.",
            isTerminal = true,
        )
    private val groupUnavailable =
        VipiErrorDescriptor(
            R.string.error_group_unavailable,
            "This group is no longer available.",
            isTerminal = true,
        )
    private val groupMemberUnavailable =
        VipiErrorDescriptor(
            R.string.error_group_member_unavailable,
            "That person is no longer in this group.",
            isTerminal = true,
        )
    private val groupInvitationUnavailable =
        VipiErrorDescriptor(
            R.string.error_group_invitation_unavailable,
            "This group invitation is no longer available.",
            isTerminal = true,
        )
    private val groupInviteLinkInvalid =
        VipiErrorDescriptor(
            R.string.error_group_invite_link_invalid,
            "This group invite link is no longer valid. Ask a group admin for a new link.",
            isTerminal = true,
        )
    private val groupAlreadyMember =
        VipiErrorDescriptor(
            R.string.error_group_already_member,
            "That person is already in this group.",
            isTerminal = true,
        )
    private val groupPermissionDenied =
        VipiErrorDescriptor(
            R.string.error_group_permission_denied,
            "You don’t have permission to make that group change.",
            isTerminal = true,
        )
    private val groupJoinRequestsFull =
        VipiErrorDescriptor(
            R.string.error_group_join_requests_full,
            "This group has too many pending join requests right now. Try again after an admin reviews them.",
            isTerminal = false,
        )
    private val groupLimitReached =
        VipiErrorDescriptor(
            R.string.group_error_limit_reached,
            "You’ve reached the limit on active groups. Leave an unused group and try again.",
            isTerminal = false,
        )
    private val groupLimitTemporary =
        VipiErrorDescriptor(
            R.string.error_group_limit_temporary,
            "You’ve reached a temporary group limit. Please wait a bit before trying again.",
            isTerminal = false,
        )
    private val groupUpdateRequired =
        VipiErrorDescriptor(
            R.string.error_group_update_required,
            "Update Vipi on all participating devices to continue using this group.",
            isTerminal = true,
        )
    private val groupUpgradeNotReady =
        VipiErrorDescriptor(
            R.string.error_group_upgrade_not_ready,
            "This group isn’t ready to upgrade yet. Try again after members update Vipi.",
            isTerminal = false,
        )
    private val groupDeviceStateInvalid =
        VipiErrorDescriptor(
            R.string.error_group_device_state_invalid,
            "Someone’s device needs to reconnect before this group change can finish.",
            isTerminal = false,
        )
    private val groupConflict =
        VipiErrorDescriptor(
            R.string.error_group_conflict,
            "This group change conflicted with another update. Refresh the group and try again.",
            isTerminal = false,
        )
    private val groupInvalidTitle =
        VipiErrorDescriptor(
            R.string.error_group_invalid_title,
            "Give your group a name with 1–80 characters.",
            isTerminal = true,
        )
    private val groupInvalidRequest =
        VipiErrorDescriptor(
            R.string.error_group_invalid_request,
            "This group request couldn’t be processed. Update Vipi or refresh the group and try again.",
            isTerminal = true,
        )
    private val groupMemberDeviceUnavailable =
        VipiErrorDescriptor(
            R.string.group_error_member_device_unavailable,
            "Someone needs to reconnect their device before this message can be sent to everyone.",
            isTerminal = false,
        )
    private val groupIdentityChanged =
        VipiErrorDescriptor(
            R.string.group_error_identity_changed,
            "Someone’s encryption identity changed. Review their encryption details before sending.",
            isTerminal = true,
        )
    private val conversationUnavailable =
        VipiErrorDescriptor(
            R.string.error_conversation_unavailable,
            "This conversation is no longer available.",
            isTerminal = true,
        )
    private val messageNotFound =
        VipiErrorDescriptor(
            R.string.error_message_not_found,
            "That message is no longer available on the server.",
            isTerminal = true,
        )
    private val messageExpired =
        VipiErrorDescriptor(
            R.string.chat_message_expired_notice,
            "This message expired before delivery. You can send it again.",
            isTerminal = true,
        )
    private val clockAhead =
        VipiErrorDescriptor(
            R.string.error_clock_ahead,
            "Check your device’s date and time settings, then try again.",
            isTerminal = true,
        )
    private val keysRefreshNeededTerminal =
        VipiErrorDescriptor(
            R.string.error_keys_refresh_needed,
            "Encryption keys need to refresh before this message can be sent. Reopen Vipi when online and try again.",
            isTerminal = true,
        )
    private val keysRefreshNeededRetryable =
        VipiErrorDescriptor(
            R.string.error_keys_refresh_needed,
            "Encryption keys need to refresh before this message can be sent. Reopen Vipi when online and try again.",
            isTerminal = false,
        )
    private val invalidRecipient =
        VipiErrorDescriptor(
            R.string.error_invalid_recipient,
            "This recipient couldn’t be reached. Check who you’re messaging and try again.",
            isTerminal = true,
        )
    private val reactionsNeedUpdate =
        VipiErrorDescriptor(
            R.string.error_reactions_need_update,
            "Reactions require an updated app on both devices.",
            isTerminal = true,
        )
    private val reactionsBusy =
        VipiErrorDescriptor(
            R.string.error_reactions_busy,
            "Reactions are busy. Try again shortly.",
            isTerminal = false,
        )
    private val invalidMediaRefs =
        VipiErrorDescriptor(
            R.string.error_invalid_media_refs,
            "One or more attachments couldn’t be verified. Try sending them again.",
            isTerminal = true,
        )
    private val notificationSettingsFailedTerminal =
        VipiErrorDescriptor(
            R.string.error_notification_settings_failed,
            "Notification settings couldn’t be updated right now. Try again in a moment.",
            isTerminal = true,
        )
    private val notificationSettingsFailedRetryable =
        VipiErrorDescriptor(
            R.string.error_notification_settings_failed,
            "Notification settings couldn’t be updated right now. Try again in a moment.",
            isTerminal = false,
        )
    private val invitationsTempUnavailable =
        VipiErrorDescriptor(
            R.string.error_invitations_temp_unavailable,
            "Invitations are temporarily unavailable. Please try again in a moment.",
            isTerminal = false,
        )
    private val inviteUnavailable =
        VipiErrorDescriptor(
            R.string.error_invite_unavailable,
            "This invitation is unavailable.",
            isTerminal = true,
        )
    private val callingTempUnavailable =
        VipiErrorDescriptor(
            R.string.error_calling_temp_unavailable,
            "Voice calling is temporarily unavailable. Try again in a moment.",
            isTerminal = false,
        )
    private val invalidRequest =
        VipiErrorDescriptor(
            R.string.error_invalid_request,
            "This request couldn’t be completed. Update Vipi and try again.",
            isTerminal = true,
        )
    private val deletionReceiptUnavailable =
        VipiErrorDescriptor(
            R.string.error_deletion_receipt_unavailable,
            "This deletion receipt is no longer available.",
            isTerminal = true,
        )
    private val deletionConflict =
        VipiErrorDescriptor(
            R.string.error_deletion_conflict,
            "This deletion request conflicted with an earlier request.",
            isTerminal = true,
        )
    private val deletionNotVerified =
        VipiErrorDescriptor(
            R.string.error_deletion_not_verified,
            "We couldn’t verify your deletion request. Please sign in again.",
            isTerminal = true,
        )
    private val invalidDeletionRequest =
        VipiErrorDescriptor(
            R.string.error_invalid_deletion_request,
            "This deletion request couldn’t be submitted. Check your details and try again.",
            isTerminal = true,
        )
    private val reportConsentRequired =
        VipiErrorDescriptor(
            R.string.error_report_consent_required,
            "Confirm your consent before submitting this report.",
            isTerminal = true,
        )
    private val reportAlreadySubmitted =
        VipiErrorDescriptor(
            R.string.error_report_already_submitted,
            "This report was already submitted.",
            isTerminal = true,
        )
    private val reportLimitReached =
        VipiErrorDescriptor(
            R.string.error_report_limit_reached,
            "You’ve reached the report limit for now. Please try again later.",
            isTerminal = false,
        )
    private val reportUnavailable =
        VipiErrorDescriptor(
            R.string.error_report_unavailable,
            "This report is no longer available.",
            isTerminal = true,
        )
    private val invalidReport =
        VipiErrorDescriptor(
            R.string.error_invalid_report,
            "This report couldn’t be submitted. Please check your entry and try again.",
            isTerminal = true,
        )
    private val identityLinkFailed =
        VipiErrorDescriptor(
            R.string.error_identity_link_failed,
            "That account link couldn’t be completed. Sign in with the right account and try again.",
            isTerminal = true,
        )
    private val purchaseInvalid =
        VipiErrorDescriptor(
            R.string.error_purchase_invalid,
            "This purchase couldn’t be verified. Check your Google Play account and try again.",
            isTerminal = true,
        )
    private val purchaseAccountMismatch =
        VipiErrorDescriptor(
            R.string.error_purchase_account_mismatch,
            "This purchase is linked to a different Vipi account.",
            isTerminal = true,
        )
    private val purchaseEnvironmentMismatch =
        VipiErrorDescriptor(
            R.string.error_purchase_environment_mismatch,
            "This purchase doesn’t match this app environment.",
            isTerminal = true,
        )
    private val purchasePending =
        VipiErrorDescriptor(
            R.string.error_purchase_pending,
            "We’re still confirming your purchase. Please try again in a moment.",
            isTerminal = false,
        )
    private val purchasesUnavailable =
        VipiErrorDescriptor(
            R.string.error_purchases_unavailable,
            "Purchases aren’t available right now.",
            isTerminal = true,
        )
    private val subscriptionRequired =
        VipiErrorDescriptor(
            R.string.error_subscription_required,
            "An active subscription is required for this feature.",
            isTerminal = true,
        )
    private val monthlyAllowanceReached =
        VipiErrorDescriptor(
            R.string.error_monthly_allowance_reached,
            "You’ve reached this month’s usage limit.",
            isTerminal = true,
        )
    private val botTempUnavailable =
        VipiErrorDescriptor(
            R.string.error_bot_temp_unavailable,
            "This assistant is temporarily unavailable. Please try again in a moment.",
            isTerminal = false,
        )
    private val botReplyInProgress =
        VipiErrorDescriptor(
            R.string.error_bot_reply_in_progress,
            "A reply is already in progress. Please wait a moment.",
            isTerminal = false,
        )
    private val confirmConsent =
        VipiErrorDescriptor(
            R.string.error_confirm_consent,
            "Confirm your consent before continuing.",
            isTerminal = true,
        )
    private val featureUnavailable =
        VipiErrorDescriptor(
            R.string.error_feature_unavailable,
            "This feature isn’t available right now.",
            isTerminal = true,
        )
    private val messageUndelivered =
        VipiErrorDescriptor(
            R.string.chat_message_delivery_failed,
            "A message couldn’t be delivered. Your other conversations can continue.",
            isTerminal = true,
        )
    private val mediaPeerUnavailable =
        VipiErrorDescriptor(
            R.string.media_peer_unavailable,
            "Attachments aren’t available for this chat right now.",
            isTerminal = true,
        )
    private val friendNeedsOpenVipi =
        VipiErrorDescriptor(
            R.string.chat_friend_needs_open_vipi,
            "Your friend needs to open Vipi before this first message can be sent. Your message is saved.",
            isTerminal = false,
        )
    private val callConversationRequired =
        VipiErrorDescriptor(
            R.string.call_conversation_required_notice,
            "Send a message first before starting a voice call with this person.",
            isTerminal = true,
        )
    private val usernameTaken =
        VipiErrorDescriptor(
            R.string.profile_username_taken,
            "That username isn’t available. Try another.",
            isTerminal = true,
        )
    private val usernameCooldown =
        VipiErrorDescriptor(
            R.string.profile_username_cooldown,
            "You can change your username once every 30 days.",
            isTerminal = true,
        )
    private val personNotFound =
        VipiErrorDescriptor(
            R.string.chat_username_not_found,
            "No one was found with that username. Check the spelling with your friend.",
            isTerminal = true,
        )
    private val invalidUsername =
        VipiErrorDescriptor(
            R.string.profile_username_invalid_short,
            "Use 3–24 letters, numbers or underscores, starting with a letter.",
            isTerminal = true,
        )
    private val invalidDisplayName =
        VipiErrorDescriptor(
            R.string.profile_invalid_display_name,
            "Enter a valid name (up to 80 characters).",
            isTerminal = true,
        )
    private val ownUsername =
        VipiErrorDescriptor(
            R.string.chat_self_username_error,
            "That’s your username. Enter your friend’s username to start a conversation.",
            isTerminal = true,
        )
    private val invalidEmail =
        VipiErrorDescriptor(
            R.string.error_invalid_email,
            "Enter a valid email address.",
            isTerminal = true,
        )
    private val invalidMagicCode =
        VipiErrorDescriptor(
            R.string.error_invalid_magic_code,
            "That code didn’t work or expired. Try again.",
            isTerminal = true,
        )
    private val deviceNotReady =
        VipiErrorDescriptor(
            R.string.chat_connect_finish_setup,
            "Connect once to finish setting up this device.",
            isTerminal = false,
        )
    private val contactBlocked =
        VipiErrorDescriptor(
            R.string.chat_unblock_to_send,
            "Unblock this person to send a new message.",
            isTerminal = true,
        )
    private val guestCapReached =
        VipiErrorDescriptor(
            R.string.guest_error_cap_reached,
            "You’ve sent all your guest messages. Save your account to keep chatting.",
            isTerminal = true,
        )
    private val guestExpired =
        VipiErrorDescriptor(
            R.string.guest_error_expired,
            "Your temporary guest session expired. Start a new chat or sign in.",
            isTerminal = true,
        )
    private val guestTextOnly =
        VipiErrorDescriptor(
            R.string.guest_error_text_only,
            "Guest chats support text only. Save your account for photos and voice notes.",
            isTerminal = true,
        )
    private val guestCallsDisabled =
        VipiErrorDescriptor(
            R.string.guest_error_calls_disabled,
            "Voice calls require a full account. Save your account to call.",
            isTerminal = true,
        )
    private val guestPeerNotAllowed =
        VipiErrorDescriptor(
            R.string.guest_error_peer_not_allowed,
            "Guest chats are limited to this conversation. Save your account to message others.",
            isTerminal = true,
        )
    private val fullAccountRequired =
        VipiErrorDescriptor(
            R.string.guest_error_full_account_required,
            "Save your account to use this feature.",
            isTerminal = true,
        )
    private val guestAccountRequired =
        VipiErrorDescriptor(
            R.string.guest_error_account_required,
            "This action is only available for temporary guest sessions.",
            isTerminal = true,
        )
    private val guestUnavailable =
        VipiErrorDescriptor(
            R.string.guest_error_unavailable,
            "Guest chat isn’t available right now. Sign in to continue.",
            isTerminal = true,
        )
    private val accountAlreadyExists =
        VipiErrorDescriptor(
            R.string.guest_error_account_already_exists,
            "An account with that sign-in already exists.",
            isTerminal = true,
        )
    private val attestationFailed =
        VipiErrorDescriptor(
            R.string.guest_error_attestation_failed,
            "We couldn’t verify this device. Please try again or sign in.",
            isTerminal = true,
        )
    private val awaitingInviter =
        VipiErrorDescriptor(
            R.string.guest_error_awaiting_inviter,
            "Waiting for your friend to finish setting up their invite.",
            isTerminal = false,
        )

    /** Canonical table of real `vipi-backend` and existing client error codes. */
    val mappedBackendCodes: Map<String, VipiErrorDescriptor> =
        mapOf(
            // Media & request sizing (413 / 408 / 409 / 429 / 503 / 507)
            "request_too_large" to tooLarge,
            "media_too_large" to tooLarge,
            "media_upload_invalid" to tooLarge,
            "media_busy" to mediaBusy,
            "media_storage_full" to mediaBusy,
            "media_storage_unavailable" to mediaBusy,
            "media_draining" to mediaBusy,
            "media_transfer_timeout" to mediaBusy,
            "media_upload_timeout" to mediaBusy,
            "media_unavailable" to mediaUnavailable,
            "media_upload_cancelled" to mediaUnavailable,
            "media_already_sent" to mediaAlreadyProcessed,
            "media_id_conflict" to mediaAlreadyProcessed,
            "media_not_ready" to mediaNotReady,
            "media_upload_incomplete" to mediaNotReady,
            "media_upload_in_progress" to mediaNotReady,
            "media_direct_upload_required" to invalidRequest,
            "media_direct_download_required" to invalidRequest,
            "invalid_media_references" to invalidMediaRefs,
            "media_peer_unavailable" to mediaPeerUnavailable,
            "media_not_enabled" to mediaPeerUnavailable,
            // Auth, account, profile & device lifecycle
            "auth_service_unavailable" to authTempUnavailable,
            "magic_auth_unavailable" to authTempUnavailable,
            "account_deleted" to accountDeleted,
            "account_deletion_pending" to accountDeletionPending,
            "account_deletion_unavailable" to accountDeletionTempUnavailable,
            "deletion_status_unavailable" to accountDeletionTempUnavailable,
            "account_restricted" to accountRestricted,
            "account_suspended" to accountRestricted,
            "account_unavailable" to accountUnavailable,
            "account_changed" to accountUnavailable,
            "profile_required" to profileRequired,
            "profile_already_exists" to profileAlreadyExists,
            "fallsoft_sign_in_required" to fallsoftSignInRequired,
            "invalid_device_credential" to signInAgain,
            "device_registration_conflict" to deviceRegistrationConflict,
            "device_replacement_confirmation_required" to deviceActiveElsewhere,
            "recent_sign_in_required" to signInAgain,
            "sign_in_required" to signInAgain,
            "device_revoked" to signInAgain,
            "device_not_ready" to deviceNotReady,
            "forbidden" to permissionDenied,
            "service_not_available" to serviceNotAvailable,
            // Profile & people
            "username_unavailable" to usernameTaken,
            "username_taken" to usernameTaken,
            "username_change_cooldown" to usernameCooldown,
            "invalid_username" to invalidUsername,
            "invalid_display_name" to invalidDisplayName,
            "display_name_too_long" to invalidDisplayName,
            "own_username" to ownUsername,
            "person_not_found" to personNotFound,
            "invalid_email" to invalidEmail,
            "invalid_magic_code" to invalidMagicCode,
            "contact_blocked" to contactBlocked,
            // Guest pre-auth E2EE chat
            "guest_unavailable" to guestUnavailable,
            "full_account_required" to fullAccountRequired,
            "guest_account_required" to guestAccountRequired,
            "guest_peer_not_allowed" to guestPeerNotAllowed,
            "guest_text_only" to guestTextOnly,
            "guest_calls_disabled" to guestCallsDisabled,
            "guest_cap_reached" to guestCapReached,
            "guest_expired" to guestExpired,
            "account_already_exists" to accountAlreadyExists,
            "attestation_not_configured" to guestUnavailable,
            "attestation_failed" to attestationFailed,
            "awaiting_inviter" to awaitingInviter,
            // Groups (v1 & v2)
            "group_epoch_changed" to groupChanged,
            "group_recipients_changed" to groupChanged,
            "stale_group_epoch" to groupChanged,
            "group_full" to groupFull,
            "groups_not_available" to groupsNotAvailable,
            "group_unavailable" to groupUnavailable,
            "group_member_unavailable" to groupMemberUnavailable,
            "group_invitation_unavailable" to groupInvitationUnavailable,
            "group_invite_link_unavailable" to groupInviteLinkInvalid,
            "invalid_group_invite_link" to groupInviteLinkInvalid,
            "group_already_member" to groupAlreadyMember,
            "group_permission_denied" to groupPermissionDenied,
            "group_join_requests_full" to groupJoinRequestsFull,
            "group_limit_reached" to groupLimitReached,
            "group_invitation_limit" to groupLimitTemporary,
            "group_cancellation_limit" to groupLimitTemporary,
            "group_protocol_upgrade_required" to groupUpdateRequired,
            "group_protocol_upgraded" to groupUpdateRequired,
            "group_v2_required" to groupUpdateRequired,
            "group_upgrade_not_ready" to groupUpgradeNotReady,
            "group_device_state_invalid" to groupDeviceStateInvalid,
            "group_member_device_unavailable" to groupMemberDeviceUnavailable,
            "group_operation_cancelled" to groupConflict,
            "group_operation_outcome_unavailable" to groupConflict,
            "group_request_conflict" to groupConflict,
            "group_control_already_admitted" to groupConflict,
            "invalid_group_title" to groupInvalidTitle,
            "invalid_join_request_batch" to groupInvalidRequest,
            "invalid_group_operation_descriptor" to groupInvalidRequest,
            "invalid_group_envelope" to groupInvalidRequest,
            "invalid_atomic_group_control" to groupInvalidRequest,
            "invalid_skdm_request" to groupInvalidRequest,
            "peer_identity_review_required" to groupIdentityChanged,
            // Direct messaging, keys, clock & delivery
            "conversation_unavailable" to conversationUnavailable,
            "message_not_found" to messageNotFound,
            "message_expired" to messageExpired,
            "recipient_queue_full" to rateLimited,
            "clock_ahead" to clockAhead,
            "key_claim_expired" to keysRefreshNeededRetryable,
            "key_claim_conflict" to keysRefreshNeededRetryable,
            "key_pool_full" to keysRefreshNeededTerminal,
            "prekeys_required" to keysRefreshNeededRetryable,
            "one_time_prekeys_required" to keysRefreshNeededRetryable,
            "signed_key_conflict" to keysRefreshNeededTerminal,
            "last_resort_kem_conflict" to keysRefreshNeededTerminal,
            "key_revision_conflict" to keysRefreshNeededTerminal,
            "key_id_reuse" to keysRefreshNeededTerminal,
            "identity_replacement_required" to keysRefreshNeededTerminal,
            "invalid_last_resort_kem_signature" to keysRefreshNeededTerminal,
            "invalid_key_claim_batch" to keysRefreshNeededTerminal,
            "recipient_keys_unavailable" to friendNeedsOpenVipi,
            "recipient_identity_changed" to messageUndelivered,
            "recipient_unavailable" to messageUndelivered,
            "message_id_conflict" to messageUndelivered,
            "invalid_ciphertext" to messageUndelivered,
            "invalid_ciphertext_size" to messageUndelivered,
            "invalid_cipher_type" to messageUndelivered,
            "invalid_recipient" to invalidRecipient,
            "chat_features_backlog_full" to reactionsBusy,
            "chat_features_unavailable" to reactionsNeedUpdate,
            "invalid_chat_features" to reactionsNeedUpdate,
            "recipient_media_unsupported" to mediaPeerUnavailable,
            "call_conversation_required" to callConversationRequired,
            // Push, events, calling, invitations & general availability
            "invalid_push_level" to notificationSettingsFailedTerminal,
            "invalid_push_registration" to notificationSettingsFailedTerminal,
            "push_registration_conflict" to notificationSettingsFailedRetryable,
            "notification_unavailable" to notificationSettingsFailedRetryable,
            "invitations_unavailable" to invitationsTempUnavailable,
            "invite_unavailable" to inviteUnavailable,
            "calling_turn_unavailable" to callingTempUnavailable,
            "calling_turn_unconfigured" to callingTempUnavailable,
            "events_unavailable" to tempUnavailable,
            "recovery_hold" to tempUnavailable,
            "service_unavailable" to tempUnavailable,
            "internal_server_error" to tempUnavailable,
            "too_many_requests" to rateLimited,
            "invalid_request" to invalidRequest,
            "invalid_inbox_cursor" to invalidRequest,
            "invalid_urgency" to invalidRequest,
            // Account deletion
            "deletion_receipt_unavailable" to deletionReceiptUnavailable,
            "deletion_request_conflict" to deletionConflict,
            "deletion_request_not_verified" to deletionNotVerified,
            "invalid_deletion_request" to invalidDeletionRequest,
            // Safety reports
            "report_consent_required" to reportConsentRequired,
            "report_id_conflict" to reportAlreadySubmitted,
            "report_limit_reached" to reportLimitReached,
            "report_unavailable" to reportUnavailable,
            "invalid_report" to invalidReport,
            "invalid_bot_report" to invalidReport,
            // Identity linking
            "identity_link_account_unavailable" to identityLinkFailed,
            "identity_link_authority_mismatch" to identityLinkFailed,
            "identity_link_conflict" to identityLinkFailed,
            "identity_link_invalid" to identityLinkFailed,
            "identity_link_unavailable" to featureUnavailable,
            // Billing & legacy assistant routes
            "purchase_invalid" to purchaseInvalid,
            "purchase_reference_corrupt" to purchaseInvalid,
            "purchase_account_mismatch" to purchaseAccountMismatch,
            "purchase_environment_mismatch" to purchaseEnvironmentMismatch,
            "purchase_sync_conflict" to purchasePending,
            "purchase_acknowledgement_pending" to purchasePending,
            "purchase_verification_unavailable" to purchasePending,
            "purchases_unavailable" to purchasesUnavailable,
            "base_subscription_required" to subscriptionRequired,
            "bot_subscription_required" to subscriptionRequired,
            "monthly_allowance_reached" to monthlyAllowanceReached,
            "bot_busy" to botTempUnavailable,
            "bot_temporarily_unavailable" to botTempUnavailable,
            "bot_reply_unconfirmed" to botTempUnavailable,
            "bot_reply_in_progress" to botReplyInProgress,
            "bot_consent_required" to confirmConsent,
            "bot_context_too_large" to tooLarge,
            "bot_request_not_found" to featureUnavailable,
            "bot_unavailable" to featureUnavailable,
        )

    fun descriptor(
        failure: ServiceFailure,
        errorContext: VipiErrorContext = VipiErrorContext.DIRECT,
    ): VipiErrorDescriptor? = descriptor(failure.code, failure.status, errorContext)

    fun descriptor(
        code: String,
        status: Int = 0,
        errorContext: VipiErrorContext = VipiErrorContext.DIRECT,
    ): VipiErrorDescriptor? {
        if (errorContext == VipiErrorContext.GROUP && code == "recipient_identity_changed") {
            return groupIdentityChanged
        }
        val authFlow =
            errorContext == VipiErrorContext.AUTH || errorContext == VipiErrorContext.INVITATION
        if (authFlow && code == "too_many_requests") {
            return authRateLimited
        }
        if (errorContext == VipiErrorContext.GROUP && code == "too_many_requests") {
            return groupRateLimited
        }
        mappedBackendCodes[code]?.let {
            return it
        }
        return when (status) {
            413 -> tooLarge
            429 ->
                when {
                    authFlow -> authRateLimited
                    errorContext == VipiErrorContext.GROUP -> groupRateLimited
                    else -> rateLimited
                }
            401 -> signInAgain
            403 -> permissionDenied
            404 -> itemUnavailable
            408,
            500,
            502,
            503,
            504,
            507 -> tempUnavailable
            else -> null
        }
    }

    fun message(
        context: Context?,
        failure: ServiceFailure,
        errorContext: VipiErrorContext = VipiErrorContext.DIRECT,
    ): String? = descriptor(failure, errorContext)?.resolve(context)
}
