package co.fallsoft.vipi.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import co.fallsoft.vipi.MainActivity
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.crypto.VaultStore
import java.util.Locale
import java.util.UUID

internal data class GroupInviteAlertPayload(
    val id: UUID,
    val title: String,
    val invitedBy: UUID,
)

/**
 * Canonical typed push taxonomy for zero-generic-notification routing on Android. Every backend
 * push `kind` maps to a dedicated [NotificationChannel] and specific localized fallback copy —
 * never `"You have a new message."`.
 */
internal enum class VipiPushKind(val wire: String) {
    DM_MESSAGE("dm_message"),
    GROUP_MESSAGE("group_message"),
    GROUP_INVITE("group_invite"),
    GROUP_MEMBERSHIP("group_membership"),
    MESSAGE_REQUEST("message_request"),
    INCOMING_CALL("incoming_call"),
    MISSED_CALL("missed_call"),
    CALLBACK_REQUEST("callback_request"),
    BROADCAST_MOMENT("broadcast_moment");

    companion object {
        private val BY_WIRE = entries.associateBy(VipiPushKind::wire)

        fun parse(raw: String?): VipiPushKind? {
            val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (clean == "inbox_changed") return DM_MESSAGE
            return BY_WIRE[clean]
        }

        fun isHandledWireKind(raw: String?): Boolean {
            val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return false
            return clean in BY_WIRE
        }

        /**
         * Resolves the typed push kind from a two-field push payload (`push_kind ?: kind`). Returns
         * `null` for bare `"inbox_changed"` (without `push_kind`) or unknown kinds, matching
         * `VipiPushKind.parse(userInfo:)` on iOS.
         */
        fun parseFromPushData(data: Map<String, String>): VipiPushKind? {
            val raw =
                data["push_kind"]?.trim()?.takeIf { it.isNotEmpty() }
                    ?: data["kind"]?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return null
            if (raw == "inbox_changed") return null
            return BY_WIRE[raw]
        }
    }
}

/**
 * Signature CC0-1.0 default notification sound trio (USC Optical Sound Effects Archive / Craig
 * Smith). Used strictly when no custom per-contact notification sound is active; calls remain on
 * their existing system ringtone.
 */
internal enum class VipiDefaultNotificationSound(val rawResourceName: String) {
    CRISP("vipi_ribbit_crisp"),
    WARM("vipi_ribbit_warm"),
    DOUBLE("vipi_ribbit_double");

    companion object {
        /**
         * Deterministic cross-platform FNV-1a 32-bit parity selector (matches iOS
         * `VipiDefaultNotificationSound.select`). Never uses JVM `hashCode()` or random seeds.
         */
        fun select(isReply: Boolean, messageId: String?): VipiDefaultNotificationSound {
            if (isReply) return DOUBLE
            val trimmed = messageId?.trim()?.takeIf { it.isNotEmpty() } ?: return CRISP
            var hash = 0x811c9dc5u
            for (byte in trimmed.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)) {
                hash = hash xor (byte.toUInt() and 0xFFu)
                hash *= 0x01000193u
            }
            return if ((hash and 1u) == 0u) CRISP else WARM
        }

        fun rawResId(sound: VipiDefaultNotificationSound): Int =
            when (sound) {
                CRISP -> R.raw.vipi_ribbit_crisp
                WARM -> R.raw.vipi_ribbit_warm
                DOUBLE -> R.raw.vipi_ribbit_double
            }

        fun soundUriString(packageName: String, sound: VipiDefaultNotificationSound): String =
            "android.resource://$packageName/raw/${sound.rawResourceName}"
    }
}

internal object NotificationTaxonomy {
    const val CHANNEL_GROUP_MESSAGES_CATEGORY = "vipi_messages_group"

    const val CHANNEL_DM_MESSAGES = "vipi_dm_messages_v2"
    const val CHANNEL_DM_MESSAGES_WARM = "vipi_dm_messages_warm_v2"
    const val CHANNEL_DM_REPLIES = "vipi_dm_replies_v2"
    const val CHANNEL_GROUP_MESSAGES = "vipi_group_messages_v2"
    const val CHANNEL_GROUP_MESSAGES_WARM = "vipi_group_messages_warm_v2"
    const val CHANNEL_GROUP_REPLIES = "vipi_group_replies_v2"
    const val CHANNEL_GROUP_INVITES = "vipi_group_invites_v2"
    const val CHANNEL_GROUP_MEMBERSHIP = "vipi_group_membership_v2"
    const val CHANNEL_MESSAGE_REQUESTS = "vipi_message_requests_v2"
    const val CHANNEL_CALLS = "vipi_calls"
    const val CHANNEL_BROADCASTS = "vipi_broadcasts_v2"

    internal val LEGACY_CHANNEL_MIGRATION_MAP: Map<String, List<String>> =
        mapOf(
            "vipi_dm_messages" to
                listOf(CHANNEL_DM_MESSAGES, CHANNEL_DM_MESSAGES_WARM, CHANNEL_DM_REPLIES),
            "vipi_group_messages" to
                listOf(CHANNEL_GROUP_MESSAGES, CHANNEL_GROUP_MESSAGES_WARM, CHANNEL_GROUP_REPLIES),
            "vipi_group_invites" to listOf(CHANNEL_GROUP_INVITES),
            "vipi_group_membership" to listOf(CHANNEL_GROUP_MEMBERSHIP),
            "vipi_message_requests" to listOf(CHANNEL_MESSAGE_REQUESTS),
            "vipi_broadcasts" to listOf(CHANNEL_BROADCASTS),
            "vipi_messages" to
                listOf(CHANNEL_DM_MESSAGES, CHANNEL_DM_MESSAGES_WARM, CHANNEL_DM_REPLIES),
            "vipi_messages_alerts" to
                listOf(CHANNEL_DM_MESSAGES, CHANNEL_DM_MESSAGES_WARM, CHANNEL_DM_REPLIES),
            "vipi_groups_alerts" to
                listOf(CHANNEL_GROUP_MESSAGES, CHANNEL_GROUP_MESSAGES_WARM, CHANNEL_GROUP_REPLIES),
            "vipi_call_me_alerts" to listOf(CHANNEL_CALLS),
        )

    internal const val LEGACY_INCOMING_CALL_CHANNEL = "vipi_incoming_calls"

    const val POSTED_GROUP_INVITE_KIND = "posted-group-invite-notification"
    internal const val GROUP_INVITE_TAG_PREFIX = "vipi-group-invite-"
    internal const val GROUP_INVITE_ALERT_ID = 5

    val ALL_CHANNEL_IDS: Set<String> =
        setOf(
            CHANNEL_DM_MESSAGES,
            CHANNEL_DM_MESSAGES_WARM,
            CHANNEL_DM_REPLIES,
            CHANNEL_GROUP_MESSAGES,
            CHANNEL_GROUP_MESSAGES_WARM,
            CHANNEL_GROUP_REPLIES,
            CHANNEL_GROUP_INVITES,
            CHANNEL_GROUP_MEMBERSHIP,
            CHANNEL_MESSAGE_REQUESTS,
            CHANNEL_CALLS,
            CHANNEL_BROADCASTS,
        )

    fun defaultSoundForChannel(channelId: String): VipiDefaultNotificationSound? =
        when (channelId) {
            CHANNEL_DM_MESSAGES,
            CHANNEL_GROUP_MESSAGES,
            CHANNEL_GROUP_INVITES,
            CHANNEL_GROUP_MEMBERSHIP,
            CHANNEL_MESSAGE_REQUESTS,
            CHANNEL_BROADCASTS -> VipiDefaultNotificationSound.CRISP
            CHANNEL_DM_MESSAGES_WARM,
            CHANNEL_GROUP_MESSAGES_WARM -> VipiDefaultNotificationSound.WARM
            CHANNEL_DM_REPLIES,
            CHANNEL_GROUP_REPLIES -> VipiDefaultNotificationSound.DOUBLE
            else -> null
        }

    fun dmChannelForMessage(isReply: Boolean, messageId: String?): String =
        when (VipiDefaultNotificationSound.select(isReply = isReply, messageId = messageId)) {
            VipiDefaultNotificationSound.CRISP -> CHANNEL_DM_MESSAGES
            VipiDefaultNotificationSound.WARM -> CHANNEL_DM_MESSAGES_WARM
            VipiDefaultNotificationSound.DOUBLE -> CHANNEL_DM_REPLIES
        }

    fun groupChannelForMessage(isReply: Boolean, messageId: String?): String =
        when (VipiDefaultNotificationSound.select(isReply = isReply, messageId = messageId)) {
            VipiDefaultNotificationSound.CRISP -> CHANNEL_GROUP_MESSAGES
            VipiDefaultNotificationSound.WARM -> CHANNEL_GROUP_MESSAGES_WARM
            VipiDefaultNotificationSound.DOUBLE -> CHANNEL_GROUP_REPLIES
        }

    internal fun shouldDeleteLegacyChannel(
        soundUri: String?,
        defaultSoundUris: Set<String>,
    ): Boolean = soundUri == null || soundUri.isBlank() || soundUri in defaultSoundUris

    fun channelForKind(kind: VipiPushKind?): String =
        when (kind) {
            VipiPushKind.DM_MESSAGE,
            null -> CHANNEL_DM_MESSAGES
            VipiPushKind.GROUP_MESSAGE -> CHANNEL_GROUP_MESSAGES
            VipiPushKind.GROUP_INVITE -> CHANNEL_GROUP_INVITES
            VipiPushKind.GROUP_MEMBERSHIP -> CHANNEL_GROUP_MEMBERSHIP
            VipiPushKind.MESSAGE_REQUEST -> CHANNEL_MESSAGE_REQUESTS
            VipiPushKind.INCOMING_CALL,
            VipiPushKind.MISSED_CALL,
            VipiPushKind.CALLBACK_REQUEST -> CHANNEL_CALLS
            VipiPushKind.BROADCAST_MOMENT -> CHANNEL_BROADCASTS
        }

    fun fallbackStringResForKind(kind: VipiPushKind?): Int =
        when (kind) {
            VipiPushKind.DM_MESSAGE,
            null -> R.string.notification_new_dm_body
            VipiPushKind.GROUP_MESSAGE -> R.string.notification_new_group_message_body
            VipiPushKind.GROUP_INVITE -> R.string.notification_new_group_invite_body
            VipiPushKind.GROUP_MEMBERSHIP -> R.string.notification_new_group_membership_body
            VipiPushKind.MESSAGE_REQUEST -> R.string.notification_new_message_request_body
            VipiPushKind.INCOMING_CALL -> R.string.notification_incoming_call_title
            VipiPushKind.MISSED_CALL -> R.string.notification_missed_call_body
            VipiPushKind.CALLBACK_REQUEST -> R.string.notification_callback_request_body
            VipiPushKind.BROADCAST_MOMENT -> R.string.notification_broadcast_moment_body
        }

    fun fallbackCopyForKind(context: Context, kind: VipiPushKind?): String =
        context.getString(fallbackStringResForKind(kind))

    fun groupInviteTag(account: String, invitationId: UUID): String =
        GROUP_INVITE_TAG_PREFIX +
            UUID.nameUUIDFromBytes("$account/invite/$invitationId".toByteArray())

    private data class FrogChannelSpec(
        val id: String,
        val nameRes: Int,
        val baseImportance: Int,
        val groupId: String? = null,
        val descriptionRes: Int? = null,
    )

    private val FROG_CHANNEL_SPECS: List<FrogChannelSpec> =
        listOf(
            FrogChannelSpec(
                CHANNEL_DM_MESSAGES,
                R.string.notification_channel_dm_messages,
                NotificationManager.IMPORTANCE_HIGH,
                CHANNEL_GROUP_MESSAGES_CATEGORY,
                R.string.notification_channel_description,
            ),
            FrogChannelSpec(
                CHANNEL_DM_MESSAGES_WARM,
                R.string.notification_channel_dm_messages_warm,
                NotificationManager.IMPORTANCE_HIGH,
                CHANNEL_GROUP_MESSAGES_CATEGORY,
                R.string.notification_channel_description,
            ),
            FrogChannelSpec(
                CHANNEL_DM_REPLIES,
                R.string.notification_channel_dm_replies,
                NotificationManager.IMPORTANCE_HIGH,
                CHANNEL_GROUP_MESSAGES_CATEGORY,
                R.string.notification_channel_description,
            ),
            FrogChannelSpec(
                CHANNEL_GROUP_MESSAGES,
                R.string.notification_channel_group_messages,
                NotificationManager.IMPORTANCE_HIGH,
                CHANNEL_GROUP_MESSAGES_CATEGORY,
                R.string.custom_sound_channel_groups_desc,
            ),
            FrogChannelSpec(
                CHANNEL_GROUP_MESSAGES_WARM,
                R.string.notification_channel_group_messages_warm,
                NotificationManager.IMPORTANCE_HIGH,
                CHANNEL_GROUP_MESSAGES_CATEGORY,
                R.string.custom_sound_channel_groups_desc,
            ),
            FrogChannelSpec(
                CHANNEL_GROUP_REPLIES,
                R.string.notification_channel_group_replies,
                NotificationManager.IMPORTANCE_HIGH,
                CHANNEL_GROUP_MESSAGES_CATEGORY,
                R.string.custom_sound_channel_groups_desc,
            ),
            FrogChannelSpec(
                CHANNEL_GROUP_INVITES,
                R.string.notification_channel_group_invites,
                NotificationManager.IMPORTANCE_HIGH,
            ),
            FrogChannelSpec(
                CHANNEL_GROUP_MEMBERSHIP,
                R.string.notification_channel_group_membership,
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
            FrogChannelSpec(
                CHANNEL_MESSAGE_REQUESTS,
                R.string.notification_channel_message_requests,
                NotificationManager.IMPORTANCE_HIGH,
            ),
            FrogChannelSpec(
                CHANNEL_BROADCASTS,
                R.string.notification_channel_broadcasts,
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )

    private fun buildFrogChannel(
        context: Context,
        spec: FrogChannelSpec,
        muted: Boolean,
        notifAttrs: AudioAttributes,
    ): NotificationChannel {
        val importance = if (muted) NotificationManager.IMPORTANCE_NONE else spec.baseImportance
        val sound =
            defaultSoundForChannel(spec.id) ?: error("Missing default sound mapping for ${spec.id}")
        return NotificationChannel(spec.id, context.getString(spec.nameRes), importance).apply {
            if (spec.descriptionRes != null) description = context.getString(spec.descriptionRes)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            if (spec.groupId != null) group = spec.groupId
            setSound(
                Uri.parse(VipiDefaultNotificationSound.soundUriString(context.packageName, sound)),
                notifAttrs,
            )
        }
    }

    private fun buildCallsChannel(context: Context, muted: Boolean = false): NotificationChannel =
        NotificationChannel(
                CHANNEL_CALLS,
                context.getString(R.string.notification_channel_calls),
                if (muted) NotificationManager.IMPORTANCE_NONE
                else NotificationManager.IMPORTANCE_HIGH,
            )
            .apply {
                description = context.getString(R.string.notification_channel_calls_description)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                enableVibration(true)
                setShowBadge(false)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }

    fun ensureCallsChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val defaultRingtoneUris =
            setOfNotNull(
                Settings.System.DEFAULT_RINGTONE_URI?.toString(),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.toString(),
            )
        val legacyCalls = manager.getNotificationChannel(LEGACY_INCOMING_CALL_CHANNEL)
        val muteCalls =
            legacyCalls?.importance == NotificationManager.IMPORTANCE_NONE &&
                manager.getNotificationChannel(CHANNEL_CALLS) == null
        manager.createNotificationChannel(buildCallsChannel(context, muted = muteCalls))
        if (
            legacyCalls != null &&
                shouldDeleteLegacyChannel(legacyCalls.sound?.toString(), defaultRingtoneUris)
        ) {
            runCatching { manager.deleteNotificationChannel(LEGACY_INCOMING_CALL_CHANNEL) }
        }
    }

    fun ensureTypedChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val defaultSoundUris =
            setOfNotNull(
                Settings.System.DEFAULT_NOTIFICATION_URI?.toString(),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.toString(),
            )
        val mutedTargetIds = mutableSetOf<String>()
        val legacyIdsToDelete = mutableListOf<String>()
        for ((legacyId, targetIds) in LEGACY_CHANNEL_MIGRATION_MAP) {
            val legacy = manager.getNotificationChannel(legacyId) ?: continue
            if (legacy.importance == NotificationManager.IMPORTANCE_NONE) {
                targetIds.filterTo(mutedTargetIds) { manager.getNotificationChannel(it) == null }
            }
            if (shouldDeleteLegacyChannel(legacy.sound?.toString(), defaultSoundUris)) {
                legacyIdsToDelete += legacyId
            }
        }
        val defaultRingtoneUris =
            setOfNotNull(
                Settings.System.DEFAULT_RINGTONE_URI?.toString(),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.toString(),
            )
        val legacyCalls = manager.getNotificationChannel(LEGACY_INCOMING_CALL_CHANNEL)
        if (legacyCalls != null) {
            if (
                legacyCalls.importance == NotificationManager.IMPORTANCE_NONE &&
                    manager.getNotificationChannel(CHANNEL_CALLS) == null
            ) {
                mutedTargetIds += CHANNEL_CALLS
            }
            if (shouldDeleteLegacyChannel(legacyCalls.sound?.toString(), defaultRingtoneUris)) {
                legacyIdsToDelete += LEGACY_INCOMING_CALL_CHANNEL
            }
        }
        manager.createNotificationChannelGroup(
            NotificationChannelGroup(
                CHANNEL_GROUP_MESSAGES_CATEGORY,
                context.getString(R.string.notification_channel_messages),
            )
        )
        val notifAttrs =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        FROG_CHANNEL_SPECS.forEach { spec ->
            manager.createNotificationChannel(
                buildFrogChannel(context, spec, spec.id in mutedTargetIds, notifAttrs)
            )
        }
        manager.createNotificationChannel(
            buildCallsChannel(context, muted = CHANNEL_CALLS in mutedTargetIds)
        )
        for (legacyId in legacyIdsToDelete) {
            runCatching { manager.deleteNotificationChannel(legacyId) }
        }
    }

    internal fun formatInviterLabel(profile: ChatProfile?): String? {
        if (profile == null) return null
        val display = PushDelivery.previewLine(profile.displayName)
        if (!display.isNullOrBlank()) return display
        val handle = PushDelivery.previewLine(profile.username)?.trimStart('@')
        return if (!handle.isNullOrBlank()) "@$handle" else null
    }

    internal fun formatGroupInviteBody(
        context: Context,
        inviterName: String?,
        groupTitle: String?,
        previewsAllowed: Boolean,
    ): String {
        if (!previewsAllowed) return context.getString(R.string.notification_new_group_invite_body)
        val cleanTitle =
            groupTitle?.let(PushDelivery::previewLine)?.takeUnless {
                it == "Group invitation" || it == "Encrypted group"
            }
        val cleanInviter = inviterName?.let(PushDelivery::previewLine)
        return when {
            cleanInviter != null && cleanTitle != null ->
                context.getString(
                    R.string.notification_group_invite_named_body,
                    cleanInviter,
                    cleanTitle,
                )
            cleanTitle != null ->
                context.getString(R.string.notification_group_invite_title_only_body, cleanTitle)
            else -> context.getString(R.string.notification_new_group_invite_body)
        }
    }

    internal fun shouldPostGroupInviteAlert(
        vault: VaultStore,
        invitationId: UUID,
    ): Boolean = vault.transaction {
        vault.get(POSTED_GROUP_INVITE_KIND, invitationId.toString()) == null
    }

    internal fun markGroupInviteAlertPosted(
        vault: VaultStore,
        invitationId: UUID,
    ) {
        vault.transaction {
            vault.put(POSTED_GROUP_INVITE_KIND, invitationId.toString(), byteArrayOf(1))
        }
    }

    internal fun buildGroupInviteNotification(
        context: Context,
        account: String,
        invitation: GroupInviteAlertPayload,
        inviterLabel: String?,
        previewsAllowed: Boolean,
    ): Notification {
        ensureTypedChannels(context)
        val tag = groupInviteTag(account, invitation.id)
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(PushDelivery.ACTION)
                .setIdentifier(tag)
                .putExtra("notification_account", account)
                .putExtra("notification_group_invite", invitation.id.toString())
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending =
            PendingIntent.getActivity(
                context,
                GROUP_INVITE_ALERT_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val body =
            formatGroupInviteBody(
                context = context,
                inviterName = inviterLabel,
                groupTitle = invitation.title,
                previewsAllowed = previewsAllowed,
            )
        val publicVersion =
            NotificationCompat.Builder(context, CHANNEL_GROUP_INVITES)
                .setSmallIcon(R.drawable.vipi_notification)
                .setContentTitle(context.getString(R.string.app_brand_name))
                .setContentText(context.getString(R.string.notification_new_group_invite_body))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                .build()
        return NotificationCompat.Builder(context, CHANNEL_GROUP_INVITES)
            .setSmallIcon(R.drawable.vipi_notification)
            .setContentTitle(context.getString(R.string.groups_invitations_heading))
            .setContentText(body)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .build()
    }

    internal fun postGroupInviteNotifications(
        context: Context,
        chat: ChatSession,
        protectedStorageAvailable: Boolean,
    ) {
        val pendingInvites = chat.pendingGroupInviteAlerts()
        if (pendingInvites.isEmpty()) return
        val vault = chat.activeVaultForNotifications() ?: return
        val previewsAllowed = chat.notificationPreviews && protectedStorageAvailable
        val manager = NotificationManagerCompat.from(context)
        for (invitation in pendingInvites) {
            if (!shouldPostGroupInviteAlert(vault, invitation.id)) continue
            val inviterLabel = formatInviterLabel(chat.contacts[invitation.invitedBy])
            val notification =
                buildGroupInviteNotification(
                    context = context,
                    account = chat.userID,
                    invitation = invitation,
                    inviterLabel = inviterLabel,
                    previewsAllowed = previewsAllowed,
                )
            try {
                manager.notify(
                    groupInviteTag(chat.userID, invitation.id),
                    GROUP_INVITE_ALERT_ID,
                    notification,
                )
                markGroupInviteAlertPosted(vault, invitation.id)
            } catch (_: SecurityException) {
                return
            }
        }
    }

    internal fun clearGroupInviteNotifications(context: Context) {
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val compat = NotificationManagerCompat.from(context)
        manager.activeNotifications
            .filter {
                it.id == GROUP_INVITE_ALERT_ID &&
                    it.tag?.startsWith(GROUP_INVITE_TAG_PREFIX) == true
            }
            .forEach { compat.cancel(it.tag, it.id) }
    }
}
