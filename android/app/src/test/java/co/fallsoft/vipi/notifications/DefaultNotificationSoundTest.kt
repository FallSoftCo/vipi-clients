package co.fallsoft.vipi.notifications

import android.app.NotificationManager
import co.fallsoft.vipi.R
import co.fallsoft.vipi.sounds.CustomSoundPlaybackAction
import co.fallsoft.vipi.sounds.CustomSoundPlaybackDecision
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultNotificationSoundTest {
    @Test
    fun replyAlwaysSelectsDoubleRibbitAndBumpedReplyChannels() {
        val ids =
            listOf("msg-1", "msg-2", "msg-3", "00000000-0000-4000-8000-000000000001", null, "")
        for (id in ids) {
            assertEquals(
                VipiDefaultNotificationSound.DOUBLE,
                VipiDefaultNotificationSound.select(isReply = true, messageId = id),
            )
            assertEquals(
                NotificationTaxonomy.CHANNEL_DM_REPLIES,
                NotificationTaxonomy.dmChannelForMessage(isReply = true, messageId = id),
            )
            assertEquals(
                NotificationTaxonomy.CHANNEL_GROUP_REPLIES,
                NotificationTaxonomy.groupChannelForMessage(isReply = true, messageId = id),
            )
        }
        assertEquals("vipi_dm_replies_v2", NotificationTaxonomy.CHANNEL_DM_REPLIES)
        assertEquals("vipi_group_replies_v2", NotificationTaxonomy.CHANNEL_GROUP_REPLIES)
    }

    @Test
    fun regularIncomingMessagesAlternateDeterministicallyBetweenCrispAndWarm() {
        val samples =
            listOf(
                "msg-1",
                "msg-2",
                "msg-3",
                "msg-4",
                "11111111-2222-4333-8444-555555555550",
                "11111111-2222-4333-8444-555555555551",
            )
        val picks = samples.map {
            VipiDefaultNotificationSound.select(isReply = false, messageId = it)
        }
        // Determinism and case-insensitivity across repeated calls.
        for ((id, expected) in samples.zip(picks)) {
            assertEquals(
                expected,
                VipiDefaultNotificationSound.select(isReply = false, messageId = id),
            )
            assertEquals(
                expected,
                VipiDefaultNotificationSound.select(
                    isReply = false,
                    messageId = "  ${id.uppercase()}  ",
                ),
            )
        }
        // Consecutive message IDs vary organically across BOTH Crisp and Warm.
        assertTrue(VipiDefaultNotificationSound.CRISP in picks)
        assertTrue(VipiDefaultNotificationSound.WARM in picks)
        assertEquals(
            VipiDefaultNotificationSound.CRISP,
            VipiDefaultNotificationSound.select(isReply = false, messageId = null),
        )
        assertEquals(
            VipiDefaultNotificationSound.CRISP,
            VipiDefaultNotificationSound.select(isReply = false, messageId = "   "),
        )
        // Cross-platform FNV-1a parity anchors shared with iOS DefaultNotificationSoundTests.
        assertEquals(
            VipiDefaultNotificationSound.CRISP,
            VipiDefaultNotificationSound.select(isReply = false, messageId = "msg-1"),
        )
        assertEquals(
            VipiDefaultNotificationSound.WARM,
            VipiDefaultNotificationSound.select(isReply = false, messageId = "msg-2"),
        )
        assertEquals(
            VipiDefaultNotificationSound.WARM,
            VipiDefaultNotificationSound.select(
                isReply = false,
                messageId = "11111111-2222-4333-8444-555555555550",
            ),
        )
        assertEquals(
            VipiDefaultNotificationSound.CRISP,
            VipiDefaultNotificationSound.select(
                isReply = false,
                messageId = "11111111-2222-4333-8444-555555555551",
            ),
        )
    }

    @Test
    fun customPerContactSoundOverridesFrogDefaultWhileFallbackUsesFrogChannel() {
        val replyChannel =
            NotificationTaxonomy.dmChannelForMessage(isReply = true, messageId = "msg-1")
        assertEquals("vipi_dm_replies_v2", replyChannel)

        val customRoute =
            CustomSoundRouteResult(
                channelId = "vipi_peer_deadbeef_cafebabe",
                decision =
                    CustomSoundPlaybackDecision(
                        action = CustomSoundPlaybackAction.PLAY_CUSTOM,
                        reason = "custom_ready",
                        resolvedMediaId = "snd_1",
                        updatedLastCustomPlayAtMs = 1_000L,
                    ),
            )
        val (customChannel, customSilent) =
            PushDelivery.resolveAlertChannelAndSilence(customRoute, replyChannel)
        assertEquals("vipi_peer_deadbeef_cafebabe", customChannel)
        assertFalse(customSilent)

        val fallbackRoute =
            CustomSoundRouteResult(
                channelId = "vipi_messages_alerts",
                decision =
                    CustomSoundPlaybackDecision(
                        action = CustomSoundPlaybackAction.FALLBACK_DEFAULT,
                        reason = "no_manifest",
                        resolvedMediaId = null,
                        updatedLastCustomPlayAtMs = null,
                    ),
            )
        val (fallbackChannel, fallbackSilent) =
            PushDelivery.resolveAlertChannelAndSilence(fallbackRoute, replyChannel)
        assertEquals("vipi_dm_replies_v2", fallbackChannel)
        assertFalse(fallbackSilent)

        val silentRoute =
            CustomSoundRouteResult(
                channelId = "vipi_messages_alerts",
                decision =
                    CustomSoundPlaybackDecision(
                        action = CustomSoundPlaybackAction.SILENT,
                        reason = "burst_rate_limited",
                        resolvedMediaId = null,
                        updatedLastCustomPlayAtMs = null,
                    ),
            )
        val (silentChannel, isSilent) =
            PushDelivery.resolveAlertChannelAndSilence(silentRoute, replyChannel)
        assertEquals("vipi_dm_replies_v2", silentChannel)
        assertTrue(isSilent)
    }

    @Test
    fun bumpedChannelsMapToBundledFrogRawResourcesAndLeaveCallsUntouched() {
        val pkg = "co.fallsoft.vipi"
        val expected =
            mapOf(
                "vipi_dm_messages_v2" to VipiDefaultNotificationSound.CRISP,
                "vipi_dm_messages_warm_v2" to VipiDefaultNotificationSound.WARM,
                "vipi_dm_replies_v2" to VipiDefaultNotificationSound.DOUBLE,
                "vipi_group_messages_v2" to VipiDefaultNotificationSound.CRISP,
                "vipi_group_messages_warm_v2" to VipiDefaultNotificationSound.WARM,
                "vipi_group_replies_v2" to VipiDefaultNotificationSound.DOUBLE,
                "vipi_group_invites_v2" to VipiDefaultNotificationSound.CRISP,
                "vipi_group_membership_v2" to VipiDefaultNotificationSound.CRISP,
                "vipi_message_requests_v2" to VipiDefaultNotificationSound.CRISP,
                "vipi_broadcasts_v2" to VipiDefaultNotificationSound.CRISP,
            )
        for ((channelId, sound) in expected) {
            assertTrue("Missing $channelId", channelId in NotificationTaxonomy.ALL_CHANNEL_IDS)
            assertEquals(sound, NotificationTaxonomy.defaultSoundForChannel(channelId))
            assertEquals(
                "android.resource://$pkg/raw/${sound.rawResourceName}",
                VipiDefaultNotificationSound.soundUriString(pkg, sound),
            )
        }
        assertEquals(
            R.raw.vipi_ribbit_crisp,
            VipiDefaultNotificationSound.rawResId(VipiDefaultNotificationSound.CRISP),
        )
        assertEquals(
            R.raw.vipi_ribbit_warm,
            VipiDefaultNotificationSound.rawResId(VipiDefaultNotificationSound.WARM),
        )
        assertEquals(
            R.raw.vipi_ribbit_double,
            VipiDefaultNotificationSound.rawResId(VipiDefaultNotificationSound.DOUBLE),
        )
        assertNull(NotificationTaxonomy.defaultSoundForChannel(NotificationTaxonomy.CHANNEL_CALLS))
        assertEquals("vipi_calls", NotificationTaxonomy.CHANNEL_CALLS)
        assertTrue(File("src/main/res/raw/vipi_ribbit_crisp.ogg").isFile)
        assertTrue(File("src/main/res/raw/vipi_ribbit_warm.ogg").isFile)
        assertTrue(File("src/main/res/raw/vipi_ribbit_double.ogg").isFile)
    }

    @Test
    fun legacyChannelMigrationDeletesUntouchedDefaultsAndPreservesCustomSounds() {
        val osDefaults = setOf("content://settings/system/notification_sound")
        assertTrue(NotificationTaxonomy.shouldDeleteLegacyChannel(null, osDefaults))
        assertTrue(NotificationTaxonomy.shouldDeleteLegacyChannel("", osDefaults))
        assertTrue(
            NotificationTaxonomy.shouldDeleteLegacyChannel(
                "content://settings/system/notification_sound",
                osDefaults,
            )
        )
        assertFalse(
            NotificationTaxonomy.shouldDeleteLegacyChannel(
                "content://media/external/audio/media/42",
                osDefaults,
            )
        )
        assertTrue("vipi_dm_messages" in NotificationTaxonomy.LEGACY_CHANNEL_MIGRATION_MAP)
        assertTrue("vipi_group_messages" in NotificationTaxonomy.LEGACY_CHANNEL_MIGRATION_MAP)
        assertTrue("vipi_messages" in NotificationTaxonomy.LEGACY_CHANNEL_MIGRATION_MAP)
        assertTrue("vipi_messages_alerts" in NotificationTaxonomy.LEGACY_CHANNEL_MIGRATION_MAP)
        assertTrue("vipi_groups_alerts" in NotificationTaxonomy.LEGACY_CHANNEL_MIGRATION_MAP)
        assertTrue("vipi_call_me_alerts" in NotificationTaxonomy.LEGACY_CHANNEL_MIGRATION_MAP)
        assertEquals(
            NotificationTaxonomy.CHANNEL_CALLS,
            PushDelivery.INCOMING_CALL_CHANNEL,
        )
        assertEquals(
            "vipi_incoming_calls",
            NotificationTaxonomy.LEGACY_INCOMING_CALL_CHANNEL,
        )
    }

    @Test
    fun allowedDenyReasonCoversMutedV2DmChannelsPartialMuteAndFreshInstall() {
        assertEquals(
            listOf(
                NotificationTaxonomy.CHANNEL_DM_MESSAGES,
                NotificationTaxonomy.CHANNEL_DM_MESSAGES_WARM,
                NotificationTaxonomy.CHANNEL_DM_REPLIES,
            ),
            PushDelivery.DM_ALERT_CHANNEL_IDS,
        )
        assertEquals(
            "post_notifications_denied",
            PushDelivery.evaluateAllowedDenyReason(
                permissionGranted = false,
                notificationsEnabled = true,
                dmChannelImportances = listOf(NotificationManager.IMPORTANCE_HIGH),
            ),
        )
        assertEquals(
            "notifications_disabled",
            PushDelivery.evaluateAllowedDenyReason(
                permissionGranted = true,
                notificationsEnabled = false,
                dmChannelImportances = listOf(NotificationManager.IMPORTANCE_HIGH),
            ),
        )
        // All three _v2 DM channels muted -> strictly denied as channel_muted.
        assertEquals(
            "channel_muted",
            PushDelivery.evaluateAllowedDenyReason(
                permissionGranted = true,
                notificationsEnabled = true,
                dmChannelImportances =
                    listOf(
                        NotificationManager.IMPORTANCE_NONE,
                        NotificationManager.IMPORTANCE_NONE,
                        NotificationManager.IMPORTANCE_NONE,
                    ),
            ),
        )
        // Only one or two muted -> still allowed so unmuted DM categories deliver.
        assertNull(
            PushDelivery.evaluateAllowedDenyReason(
                permissionGranted = true,
                notificationsEnabled = true,
                dmChannelImportances =
                    listOf(
                        NotificationManager.IMPORTANCE_NONE,
                        NotificationManager.IMPORTANCE_HIGH,
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ),
            )
        )
        assertNull(
            PushDelivery.evaluateAllowedDenyReason(
                permissionGranted = true,
                notificationsEnabled = true,
                dmChannelImportances =
                    listOf(
                        NotificationManager.IMPORTANCE_NONE,
                        NotificationManager.IMPORTANCE_NONE,
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ),
            )
        )
        // Fresh install where notification channels have not been created yet -> allowed.
        assertNull(
            PushDelivery.evaluateAllowedDenyReason(
                permissionGranted = true,
                notificationsEnabled = true,
                dmChannelImportances = emptyList(),
            )
        )
    }
}
