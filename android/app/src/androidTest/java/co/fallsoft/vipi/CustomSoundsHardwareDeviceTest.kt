package co.fallsoft.vipi

import android.app.NotificationManager
import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.media.CustomSoundAudioEngine
import co.fallsoft.vipi.media.CustomSoundPreset
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.sounds.CustomSoundGlobalPolicy
import co.fallsoft.vipi.sounds.CustomSoundPeerOverride
import co.fallsoft.vipi.sounds.CustomSoundSlot
import co.fallsoft.vipi.sounds.CustomSoundsCore
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Physical-hardware instrumentation tests for Phase 3 Recordable Custom Notification Sounds:
 * - Real `MediaCodec`/`MediaMuxer` AAC `.m4a` encoding & container validation
 * - Real `FileProvider` read-only URI grant & strict `noBackupFilesDir` isolation
 * - Real OS `NotificationManager` dynamic `NotificationChannel` creation, `max 2/24h` rotation cap,
 *   and user OS override preservation
 * - Real encrypted `MessageVault` + `.vipihistory` exclusion + `AccountDeletion.eraseLocal` atomic
 *   wipe (`0` residual files and `0` residual dynamic channels)
 */
class CustomSoundsHardwareDeviceTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun cleanUpDeviceState() {
        CustomSoundChannelManager.wipeAllDynamicChannels(context)
        CustomSoundStore.wipeAllLocalFiles(context)
    }

    private fun encodePresetBytes(preset: CustomSoundPreset): ByteArray {
        val normalized = CustomSoundAudioEngine.renderNormalizedPreset(preset)
        assertTrue(normalized.accepted)
        val tmp = File.createTempFile("hw-preset-", ".m4a", context.cacheDir)
        return try {
            val encoded = CustomSoundAudioEngine.encodeNormalizedToM4aFile(normalized, tmp)
            assertTrue(encoded.bytes.size <= CustomSoundsPolicy.MAX_PAYLOAD_BYTES.toInt())
            encoded.bytes
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun realMediaCodecPresetEncodingAndFileProviderUriIsolation() {
        val peer = UUID.randomUUID()
        val entityId = CustomSoundStore.directEntityId(peer)
        val bytes = encodePresetBytes(CustomSoundPreset.CHIME)

        val stored =
            CustomSoundStore.storeVerifiedSoundFile(
                context = context,
                slot = CustomSoundSlot.MESSAGE,
                entityId = entityId,
                bytes = bytes,
                declaredMime = "audio/mp4",
                durationMs = CustomSoundPreset.CHIME.durationMs,
            )
        assertNotNull(stored)
        val uri = CustomSoundStore.notificationSoundUri(context, stored!!.file)
        assertNotNull(uri)
        assertTrue(uri.toString().startsWith("content://${context.packageName}.captures/"))

        context.contentResolver.openInputStream(uri!!).use { stream ->
            assertNotNull(stream)
            val readBack = stream!!.readBytes()
            assertEquals(bytes.size, readBack.size)
            assertEquals(stored.sha256, CustomSoundStore.sha256Hex(readBack))
        }

        // Strict isolation: vault files under noBackupFilesDir must NEVER get a FileProvider URI
        val outsideFile = File(context.noBackupFilesDir, "vault-secret-probe.sqlite")
        try {
            outsideFile.writeBytes(byteArrayOf(1, 2, 3, 4))
            assertNull(CustomSoundStore.notificationSoundUri(context, outsideFile))
        } finally {
            outsideFile.delete()
        }
    }

    @Test
    fun realNotificationManagerDynamicChannelsMaxTwoRotationsAndUserOverridePreservation() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val entityId = CustomSoundStore.directEntityId(peer)
        val vault = MessageVault(context, account)
        val nm = context.getSystemService(NotificationManager::class.java)
        val nowMs = 1_760_000_000_000L

        try {
            val s1 =
                CustomSoundStore.storeVerifiedSoundFile(
                    context = context,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    bytes = encodePresetBytes(CustomSoundPreset.CHIME),
                    declaredMime = "audio/mp4",
                    durationMs = CustomSoundPreset.CHIME.durationMs,
                )!!
            val s2 =
                CustomSoundStore.storeVerifiedSoundFile(
                    context = context,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    bytes = encodePresetBytes(CustomSoundPreset.DROP),
                    declaredMime = "audio/mp4",
                    durationMs = CustomSoundPreset.DROP.durationMs,
                )!!
            val s3 =
                CustomSoundStore.storeVerifiedSoundFile(
                    context = context,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    bytes = encodePresetBytes(CustomSoundPreset.PEBBLE),
                    declaredMime = "audio/mp4",
                    durationMs = CustomSoundPreset.PEBBLE.durationMs,
                )!!

            val r1 =
                CustomSoundChannelManager.resolveOrCreateDynamicChannel(
                    context = context,
                    vault = vault,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    soundSha256 = s1.sha256,
                    soundFile = s1.file,
                    displayLabel = "Maya",
                    nowMs = nowMs,
                )
            assertFalse(r1.usedFallbackDefault)
            assertNotNull(nm.getNotificationChannel(r1.resolvedChannelId))
            assertEquals(1, r1.rotationsUsedInWindow)

            val r2 =
                CustomSoundChannelManager.resolveOrCreateDynamicChannel(
                    context = context,
                    vault = vault,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    soundSha256 = s2.sha256,
                    soundFile = s2.file,
                    displayLabel = "Maya",
                    nowMs = nowMs + 60_000L,
                )
            assertFalse(r2.usedFallbackDefault)
            assertNull(nm.getNotificationChannel(r1.resolvedChannelId))
            assertNotNull(nm.getNotificationChannel(r2.resolvedChannelId))
            assertEquals(2, r2.rotationsUsedInWindow)

            // 3rd rotation within 24h is blocked and falls back cleanly to default channel
            val r3 =
                CustomSoundChannelManager.resolveOrCreateDynamicChannel(
                    context = context,
                    vault = vault,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    soundSha256 = s3.sha256,
                    soundFile = s3.file,
                    displayLabel = "Maya",
                    nowMs = nowMs + 120_000L,
                )
            assertTrue(r3.usedFallbackDefault)
            assertEquals("rotation_budget_exhausted", r3.reason)
            assertEquals(
                CustomSoundsPolicy.ANDROID_DEFAULT_MESSAGE_CHANNEL_ID,
                r3.resolvedChannelId,
            )

            // User OS override preservation after 24h window rolls over
            vault.transaction {
                val state = CustomSoundStore.readChannelRegistryStateInTransaction(vault)
                val marked =
                    state.copy(
                        activeChannels =
                            state.activeChannels.map {
                                if (it.channelId == r2.resolvedChannelId) {
                                    it.copy(userModifiedOsSettings = true)
                                } else it
                            }
                    )
                CustomSoundStore.saveChannelRegistryStateInTransaction(vault, marked)
            }
            val rAfterWindow =
                CustomSoundChannelManager.resolveOrCreateDynamicChannel(
                    context = context,
                    vault = vault,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    soundSha256 = s3.sha256,
                    soundFile = s3.file,
                    displayLabel = "Maya",
                    nowMs = nowMs + CustomSoundsPolicy.ANDROID_ROTATION_WINDOW_MS + 60_000L,
                )
            assertEquals("user_os_override_preserved", rAfterWindow.reason)
            assertEquals(r2.resolvedChannelId, rAfterWindow.resolvedChannelId)
            assertNotNull(nm.getNotificationChannel(r2.resolvedChannelId))
        } finally {
            vault.close()
            File(context.noBackupFilesDir, "messages/$account").deleteRecursively()
        }
    }

    @Test
    fun vipihistoryExcludesCustomSoundsAndAccountDeletionWipesFilesAndChannelsAtomically() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val entityId = CustomSoundStore.directEntityId(peer)
        val vault = MessageVault(context, account)
        val backupFile =
            File(context.cacheDir, "custom-sounds-backup-${UUID.randomUUID()}.vipihistory")
        val nm = context.getSystemService(NotificationManager::class.java)

        try {
            CustomSoundStore.setGlobalPolicy(vault, CustomSoundGlobalPolicy.ASK_PER_FRIEND)
            CustomSoundStore.setEntityOverride(
                vault,
                CustomSoundStore.directOverrideKey(peer),
                CustomSoundPeerOverride.ALLOW,
            )
            val saved =
                CustomSoundStore.storeVerifiedSoundFile(
                    context = context,
                    slot = CustomSoundSlot.CALL_ME,
                    entityId = entityId,
                    bytes = encodePresetBytes(CustomSoundPreset.WOOD),
                    declaredMime = "audio/mp4",
                    durationMs = CustomSoundPreset.WOOD.durationMs,
                )!!
            val channelRes =
                CustomSoundChannelManager.resolveOrCreateDynamicChannel(
                    context = context,
                    vault = vault,
                    slot = CustomSoundSlot.CALL_ME,
                    entityId = entityId,
                    soundSha256 = saved.sha256,
                    soundFile = saved.file,
                    displayLabel = "Sam",
                )
            assertNotNull(nm.getNotificationChannel(channelRes.resolvedChannelId))
            assertTrue(saved.file.exists())

            // Export .vipihistory: 0 messages, 0 custom sound records exported
            val backupStore = HistoryBackupStore(vault)
            val summary = backupStore.export(backupFile, "test-passphrase-12345")
            assertEquals(0, summary.messages)
            assertTrue(
                CustomSoundsCore.shouldStripVaultKindFromBackup(CustomSoundStore.KIND_POLICY)
            )
            assertTrue(
                CustomSoundsCore.shouldStripVaultKindFromBackup(CustomSoundStore.KIND_CHANNEL_STATE)
            )

            vault.close()

            // Full local AccountDeletion.eraseLocal wipes 100% of files & OS dynamic channels
            val record =
                DeletionRecord(
                    account = account,
                    userID = "user_custom_sound_test",
                    secret = "secret-token",
                    createdAt = System.currentTimeMillis(),
                )
            AccountDeletion.eraseLocal(context, record)

            val residualFiles =
                CustomSoundStore.soundCacheDir(context).listFiles()?.filter { it.isFile }.orEmpty()
            assertEquals(0, residualFiles.size)
            val residualChannels =
                nm.notificationChannels.filter {
                    CustomSoundChannelManager.isDynamicCustomChannelId(it.id)
                }
            assertEquals(0, residualChannels.size)
        } finally {
            runCatching { vault.close() }
            backupFile.delete()
            File(context.noBackupFilesDir, "messages/$account").deleteRecursively()
        }
    }
}
