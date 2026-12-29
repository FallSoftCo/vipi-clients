package co.fallsoft.vipi

import co.fallsoft.vipi.auth.DeviceRecovery
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.CallMeAction
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.CallMeWindow
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.CustomSoundSyncCoordinator
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.BroadcastItem
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupV2BroadcastPayload
import co.fallsoft.vipi.groups.GroupsV2BroadcastCodec
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.CustomSoundAudioEngine
import co.fallsoft.vipi.media.CustomSoundPreset
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.CustomSoundRouteRequest
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.notifications.LocalVerifiedSoundAsset
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.StoredSoundDescriptor
import co.fallsoft.vipi.sounds.AndroidChannelRegistryState
import co.fallsoft.vipi.sounds.CustomSoundEvaluationContext
import co.fallsoft.vipi.sounds.CustomSoundGcTrigger
import co.fallsoft.vipi.sounds.CustomSoundGlobalPolicy
import co.fallsoft.vipi.sounds.CustomSoundManifest
import co.fallsoft.vipi.sounds.CustomSoundPeerOverride
import co.fallsoft.vipi.sounds.CustomSoundPlaybackAction
import co.fallsoft.vipi.sounds.CustomSoundSlot
import co.fallsoft.vipi.sounds.CustomSoundsCore
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import kotlin.math.abs
import kotlin.math.log10
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomSoundsAppTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested transaction" }
            val snapshot = records.entries.associate { it.key to it.value.copyOf() }
            inTx = true
            return try {
                block()
            } catch (error: Throwable) {
                records.clear()
                records.putAll(snapshot)
                throw error
            } finally {
                inTx = false
            }
        }

        private fun checkTx() {
            check(inTx) { "Vault requires transaction" }
        }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            records[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            checkTx()
            records.remove(kind to id)
        }

        override fun ids(kind: String): List<String> {
            checkTx()
            return records.keys.filter { it.first == kind }.map { it.second }.sorted()
        }

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> {
            checkTx()
            val upper = prefix + '\uFFFF'
            val bound = before ?: upper
            return records.keys
                .asSequence()
                .filter { it.first == kind }
                .map { it.second }
                .filter { it >= prefix && it < upper && it < bound }
                .sortedDescending()
                .take(limit)
                .toList()
        }
    }

    private fun fakeValidM4aBytes(seed: Int, sizeBytes: Int = 4096): ByteArray {
        val bytes = ByteArray(sizeBytes) { idx -> ((idx * 31 + seed * 17) and 0xFF).toByte() }
        // ISO BMFF header: 32-bit size + "ftyp" + "M4A "
        bytes[0] = 0
        bytes[1] = 0
        bytes[2] = 0
        bytes[3] = 24
        "ftypM4A ".toByteArray(Charsets.US_ASCII).copyInto(bytes, 4)
        return bytes
    }

    @Test
    fun builtInCalmPresetsMasterThroughNormalizerToMinus16LufsMinus1DbtpAnd50msFadeIn() {
        for (preset in CustomSoundPreset.BUILT_IN_TONES) {
            val normalized = CustomSoundAudioEngine.renderNormalizedPreset(preset)
            assertTrue("Preset ${preset.id} must pass normalizer", normalized.accepted)
            assertNull(normalized.rejectedReason)
            assertEquals(CustomSoundAudioEngine.SAMPLE_RATE_HZ, normalized.sampleRateHz)
            assertTrue(
                "Preset ${preset.id} duration ${normalized.durationMs}ms out of recommended bounds",
                normalized.durationMs in 500L..4_000L,
            )
            assertTrue(
                "Preset ${preset.id} loudness ${normalized.outputLoudnessLufs} LUFS off target",
                normalized.outputLoudnessLufs in -18.5..-14.0,
            )
            assertTrue(
                "Preset ${preset.id} true peak ${normalized.outputTruePeakLinear} exceeds -1 dBTP",
                normalized.outputTruePeakLinear <= CustomSoundsPolicy.MAX_LINEAR_PEAK + 1e-4,
            )
            assertEquals(
                (CustomSoundAudioEngine.SAMPLE_RATE_HZ * CustomSoundsPolicy.FADE_IN_MS) / 1000,
                normalized.fadeInSamples,
            )
            assertEquals(0.0f, normalized.outputSamples.first(), 1e-6f)
            assertEquals(0.0f, normalized.outputSamples.last(), 1e-6f)
            val first10MsCount = (CustomSoundAudioEngine.SAMPLE_RATE_HZ * 10) / 1000
            var first10MsPeak = 0.0
            for (i in 0 until first10MsCount) {
                first10MsPeak = maxOf(first10MsPeak, abs(normalized.outputSamples[i].toDouble()))
            }
            val attenDb =
                if (first10MsPeak <= 1e-9) 100.0
                else 20.0 * log10(normalized.outputSamplePeakLinear / first10MsPeak)
            assertTrue(
                "Preset ${preset.id} 0..10ms fade-in attenuation was $attenDb dB (expected > 20 dB)",
                attenDb > 20.0,
            )
            val pcm16 = CustomSoundAudioEngine.floatToPcm16Le(normalized.outputSamples)
            assertTrue(pcm16.size <= CustomSoundsPolicy.MAX_PAYLOAD_BYTES.toInt())
        }
    }

    @Test
    fun trimAndNormalizeRejectsSilenceAndTamesJumpScareTransient() {
        val silence = FloatArray(CustomSoundAudioEngine.SAMPLE_RATE_HZ) { 0f }
        val silenceResult = CustomSoundAudioEngine.trimAndNormalize(silence)
        assertFalse(silenceResult.accepted)
        assertEquals("silence_only", silenceResult.rejectedReason)

        // Full-scale 0 dBFS jump-scare step wave lasting 6 seconds -> trimmed & capped <= 5.0s
        val blast =
            FloatArray(CustomSoundAudioEngine.SAMPLE_RATE_HZ * 6) { i ->
                if ((i / 12) % 2 == 0) 1.0f else -1.0f
            }
        val mastered =
            CustomSoundAudioEngine.trimAndNormalize(blast, startFraction = 0.0f, endFraction = 1.0f)
        assertTrue(mastered.accepted)
        assertTrue(mastered.durationMs <= CustomSoundsPolicy.MAX_DURATION_MS)
        assertEquals(0.0f, mastered.outputSamples.first(), 1e-6f)
        assertTrue(mastered.outputTruePeakLinear <= CustomSoundsPolicy.MAX_LINEAR_PEAK + 1e-4)
        assertTrue(mastered.outputLoudnessLufs <= -15.0)
    }

    @Test
    fun storeGlobalDefaultIsAllowTrustedFriendsAndBackupStripsCustomSoundKinds() {
        val vault = InMemoryVaultStore()
        // Locked default MUST be ALLOW_TRUSTED_FRIENDS (never ASK_PER_FRIEND).
        assertEquals(
            CustomSoundGlobalPolicy.ALLOW_TRUSTED_FRIENDS,
            CustomSoundStore.readGlobalPolicy(vault),
        )
        CustomSoundStore.setGlobalPolicy(vault, CustomSoundGlobalPolicy.ASK_PER_FRIEND)
        assertEquals(
            CustomSoundGlobalPolicy.ASK_PER_FRIEND,
            CustomSoundStore.readGlobalPolicy(vault),
        )
        val peer = UUID.randomUUID()
        val peerKey = CustomSoundStore.directOverrideKey(peer)
        assertEquals(
            CustomSoundPeerOverride.INHERIT,
            CustomSoundStore.readEntityOverride(vault, peerKey),
        )
        CustomSoundStore.setEntityOverride(
            vault,
            peerKey,
            CustomSoundPeerOverride.MUTE_CUSTOM_USE_DEFAULT,
        )
        assertEquals(
            CustomSoundPeerOverride.MUTE_CUSTOM_USE_DEFAULT,
            CustomSoundStore.readEntityOverride(vault, peerKey),
        )
        CustomSoundStore.setEntityOverride(vault, peerKey, CustomSoundPeerOverride.INHERIT)
        assertEquals(
            CustomSoundPeerOverride.INHERIT,
            CustomSoundStore.readEntityOverride(vault, peerKey),
        )

        val allKinds =
            listOf(
                "incoming",
                "outgoing",
                CustomSoundStore.KIND_POLICY,
                CustomSoundStore.KIND_OVERRIDE,
                CustomSoundStore.KIND_PEER_MANIFEST,
                CustomSoundStore.KIND_OWN_MANIFEST,
                CustomSoundStore.KIND_SENT_LEDGER,
                CustomSoundStore.KIND_BURST,
                CustomSoundStore.KIND_CHANNEL_STATE,
            )
        assertEquals(listOf("incoming", "outgoing"), HistoryBackupStore.exportableKinds(allKinds))
        val backup = HistoryBackupStore(vault)
        for (kind in allKinds.drop(2)) {
            assertNull(backup.portable(kind, "{}".toByteArray()))
        }
    }

    @Test
    fun fileCacheEnforcesLru20FilesAnd5MiBCapAndRejectsTamperedSha256() {
        val tempDir = Files.createTempDirectory("vipi-custom-sound-cache-test").toFile()
        try {
            // Reject > 256 KiB payload
            val oversized = fakeValidM4aBytes(99, CustomSoundsPolicy.MAX_PAYLOAD_BYTES.toInt() + 1)
            assertNull(
                CustomSoundStore.storeVerifiedSoundFile(
                    cacheDir = tempDir,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = "peer-big",
                    bytes = oversized,
                    declaredMime = "audio/mp4",
                    durationMs = 1_000L,
                )
            )

            // Seed 25 distinct peer files -> LRU cap must prune down to <= 20 files
            var newestFile: File? = null
            var newestManifest: CustomSoundManifest? = null
            var newestEntity = ""
            for (i in 1..25) {
                val entity = "peer-$i"
                val bytes = fakeValidM4aBytes(i, 4096)
                val saved =
                    CustomSoundStore.storeVerifiedSoundFile(
                        cacheDir = tempDir,
                        slot = CustomSoundSlot.MESSAGE,
                        entityId = entity,
                        bytes = bytes,
                        declaredMime = "audio/mp4",
                        durationMs = 900L,
                        nowMs = 1_760_000_000_000L + i * 1_000L,
                    )
                assertNotNull(saved)
                newestFile = saved!!.file
                newestEntity = entity
                newestManifest =
                    CustomSoundManifest(
                        slot = CustomSoundSlot.MESSAGE,
                        mediaId = "snd_test_${i.toString().padStart(8, '0')}",
                        sha256 = saved.sha256,
                        durationMs = 900L,
                        byteLength = saved.byteLength,
                        mimeType = "audio/mp4",
                        updatedAtMs = 1_760_000_000_000L + i * 1_000L,
                    )
            }
            val remaining = tempDir.listFiles()?.filter { it.isFile }.orEmpty()
            assertTrue("Expected <= 20 files, got ${remaining.size}", remaining.size <= 20)
            assertTrue(remaining.sumOf { it.length() } <= CustomSoundStore.MAX_CACHE_BYTES)

            // Valid read succeeds
            val resolved =
                CustomSoundStore.resolveVerifiedSoundFile(
                    cacheDir = tempDir,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = newestEntity,
                    manifest = newestManifest!!,
                )
            assertNotNull(resolved)

            // Flip 1 byte on disk -> SHA-256 verification fails and deletes tampered file
            val tampered = newestFile!!.readBytes()
            tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
            newestFile.writeBytes(tampered)
            assertNull(
                CustomSoundStore.resolveVerifiedSoundFile(
                    cacheDir = tempDir,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = newestEntity,
                    manifest = newestManifest,
                )
            )
            assertFalse("Tampered file must be purged", newestFile.exists())

            // Atomic wipe removes everything
            assertTrue(CustomSoundStore.wipeAllLocalFiles(tempDir))
            assertFalse(tempDir.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun e2eeMessageJournalCarriesDirectAndCallMeSoundManifestsAndTombstone() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val aliceVault = InMemoryVaultStore(alice)
        val bobVault = InMemoryVaultStore(bob)
        val aliceJournal = MessageJournal(aliceVault)
        val bobJournal = MessageJournal(bobVault)
        val nowMs = 1_760_000_000_000L

        aliceVault.transaction { MessageRequests.markAcceptedInTransaction(aliceVault, bob) }
        bobVault.transaction { MessageRequests.markAcceptedInTransaction(bobVault, alice) }

        val msgBytes = fakeValidM4aBytes(1, 3072)
        val msgSha = CustomSoundStore.sha256Hex(msgBytes)
        val msgManifest =
            CustomSoundManifest(
                slot = CustomSoundSlot.MESSAGE,
                mediaId = "preset_chime_${msgSha.take(12)}",
                sha256 = msgSha,
                durationMs = 900L,
                byteLength = msgBytes.size.toLong(),
                mimeType = "audio/mp4",
                updatedAtMs = nowMs,
            )
        CustomSoundStore.saveOwnDescriptor(
            aliceVault,
            StoredSoundDescriptor(manifest = msgManifest, presetId = "chime"),
        )

        val callMeBytes = fakeValidM4aBytes(2, 2048)
        val callMeSha = CustomSoundStore.sha256Hex(callMeBytes)
        val callMeManifest =
            CustomSoundManifest(
                slot = CustomSoundSlot.CALL_ME,
                mediaId = "preset_drop_${callMeSha.take(12)}",
                sha256 = callMeSha,
                durationMs = 650L,
                byteLength = callMeBytes.size.toLong(),
                mimeType = "audio/mp4",
                updatedAtMs = nowMs,
            )
        CustomSoundStore.saveOwnDescriptor(
            aliceVault,
            StoredSoundDescriptor(manifest = callMeManifest, presetId = "drop"),
        )

        // 1. Regular message carries MESSAGE custom sound inside E2EE plaintext
        var capturedPlaintext = ByteArray(0)
        val env1 =
            aliceJournal.queue(
                id = UUID.randomUUID(),
                recipient = bob,
                text = "Hey Bob!",
                createdAt = nowMs,
                now = nowMs,
            ) { clear ->
                capturedPlaintext = clear
                2 to ByteArray(64) { 5 }
            }
        assertTrue(JSONObject(capturedPlaintext.toString(Charsets.UTF_8)).has("notification_sound"))
        bobJournal.receive(env1, nowMs) { _, _ -> capturedPlaintext }
        val bobReceivedMsg =
            CustomSoundStore.readPeerDescriptor(
                bobVault,
                CustomSoundSlot.MESSAGE,
                CustomSoundStore.directEntityId(alice),
            )
        assertEquals(msgManifest, bobReceivedMsg?.manifest)
        assertEquals("chime", bobReceivedMsg?.presetId)

        // 2. CallMe message carries distinct CALL_ME sound slot
        val callMePayload =
            CallMePayload(
                id = "ping-1",
                action = CallMeAction.REQUEST,
                urgency = CallMeUrgency.CASUAL,
                window = CallMeWindow.WHEN_FREE,
                delayMin = 0,
                expiresAtMs = nowMs + 3_600_000L,
            )
        val env2 =
            aliceJournal.queue(
                id = UUID.randomUUID(),
                recipient = bob,
                text = "Call me when free",
                createdAt = nowMs + 1_000L,
                now = nowMs + 1_000L,
                features = ChatFeatures(callMe = callMePayload),
            ) { clear ->
                capturedPlaintext = clear
                2 to ByteArray(64) { 6 }
            }
        bobJournal.receive(env2, nowMs + 1_000L) { _, _ -> capturedPlaintext }
        val bobReceivedCallMe =
            CustomSoundStore.readPeerDescriptor(
                bobVault,
                CustomSoundSlot.CALL_ME,
                CustomSoundStore.directEntityId(alice),
            )
        assertEquals(callMeManifest, bobReceivedCallMe?.manifest)
        assertEquals("drop", bobReceivedCallMe?.presetId)

        // 3. Revert to default emits removed=true tombstone and clears peer sound
        val tombstone =
            CustomSoundStore.resetOwnSound(
                aliceVault,
                CustomSoundSlot.MESSAGE,
                nowMs = nowMs + 2_000L,
            )
        assertTrue(tombstone.removed)
        val env3 =
            aliceJournal.queue(
                id = UUID.randomUUID(),
                recipient = bob,
                text = "Back to default",
                createdAt = nowMs + 2_000L,
                now = nowMs + 2_000L,
            ) { clear ->
                capturedPlaintext = clear
                2 to ByteArray(64) { 7 }
            }
        bobJournal.receive(env3, nowMs + 2_000L) { _, _ -> capturedPlaintext }
        val bobAfterReset =
            CustomSoundStore.readPeerDescriptor(
                bobVault,
                CustomSoundSlot.MESSAGE,
                CustomSoundStore.directEntityId(alice),
            )
        assertTrue(bobAfterReset?.manifest?.removed == true)
    }

    @Test
    fun groupsV2BroadcastCarriesSingleGroupSlotAndRejectsDirectMessageSlot() {
        val groupId = UUID.randomUUID()
        val senderId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val nowMs = 1_760_000_000_000L
        val vault = InMemoryVaultStore(UUID.randomUUID())

        val bytes = fakeValidM4aBytes(7, 2500)
        val sha = CustomSoundStore.sha256Hex(bytes)
        val groupManifest =
            CustomSoundManifest(
                slot = CustomSoundSlot.GROUP,
                mediaId = "preset_wood_${sha.take(12)}",
                sha256 = sha,
                durationMs = 600L,
                byteLength = bytes.size.toLong(),
                mimeType = "audio/mp4",
                updatedAtMs = nowMs,
            )
        val wireJson =
            CustomSoundStore.encodeWireDescriptor(
                    StoredSoundDescriptor(manifest = groupManifest, presetId = "wood")
                )!!
                .toString()
        val payload =
            GroupV2BroadcastPayload(
                messageId = msgId.toString(),
                groupId = groupId.toString(),
                senderId = senderId.toString(),
                senderDeviceId = deviceId.toString(),
                epoch = 1,
                membershipRevision = 1,
                createdAtMs = nowMs,
                text = "Group chime update",
                notificationSoundJson = wireJson,
            )
        val encoded = payload.encode()
        val decodedPayload = GroupV2BroadcastPayload.decode(encoded)
        assertNotNull(decodedPayload.notificationSoundJson)

        val snapshot =
            GroupSnapshot(
                id = groupId,
                title = "Hiking",
                epoch = 1,
                state = "active",
                members =
                    listOf(
                        GroupMember(
                            senderId,
                            "Alex",
                            "alex",
                            GroupRole.OWNER,
                            joinedEpoch = 1,
                            device = deviceId,
                            chatFeaturesVersion = 1,
                        )
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        val item =
            BroadcastItem(
                seq = 1L,
                messageId = msgId,
                senderId = senderId,
                senderDeviceId = deviceId,
                epoch = 1,
                kind = "message",
                cipherType = 7,
                ciphertextB64 = "AAAA",
                attachmentIds = emptyList(),
                silent = false,
                createdAtMs = nowMs,
                expiresAt = "",
            )
        val decoded =
            GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(snapshot, item, encoded, nowMs)
        val rawSound = decoded.featurePayload.opt(CustomSoundStore.WIRE_FIELD_NAME)
        val stored = vault.transaction {
            CustomSoundStore.receiveGroupInTransaction(vault, groupId, rawSound, nowMs)
        }
        assertEquals(groupManifest, stored?.manifest)

        // Direct MESSAGE slot injected into group must be rejected
        val wrongSlotManifest =
            groupManifest.copy(slot = CustomSoundSlot.MESSAGE, updatedAtMs = nowMs + 10_000L)
        val wrongWire =
            CustomSoundStore.encodeWireDescriptor(StoredSoundDescriptor(wrongSlotManifest))!!
        val rejected = vault.transaction {
            CustomSoundStore.receiveGroupInTransaction(vault, groupId, wrongWire, nowMs + 10_000L)
        }
        assertNull(rejected)
    }

    @Test
    fun hardSafetySilencerMatrixAndTwoPer24hRotationCapEnforcedDeterministically() {
        val nowMs = 1_760_000_000_000L
        val sha1 = "a".repeat(64)
        val sha2 = "b".repeat(64)
        val sha3 = "c".repeat(64)
        val validManifest =
            CustomSoundManifest(
                slot = CustomSoundSlot.MESSAGE,
                mediaId = "snd_matrix_0001",
                sha256 = sha1,
                durationMs = 900L,
                byteLength = 4096L,
                mimeType = "audio/mp4",
                updatedAtMs = nowMs - 1000L,
            )
        val base =
            CustomSoundEvaluationContext(
                eventSlot = CustomSoundSlot.MESSAGE,
                entityId = "peer-1",
                globalPolicy = CustomSoundGlobalPolicy.ALLOW_TRUSTED_FRIENDS,
                peerOverride = CustomSoundPeerOverride.INHERIT,
                nowMs = nowMs,
                manifest = validManifest,
                verifiedBlobSha256 = sha1,
                verifiedBlobBytes = 4096L,
                isLocalAssetReady = true,
            )

        assertEquals(
            CustomSoundPlaybackAction.PLAY_CUSTOM,
            CustomSoundsCore.evaluatePlayback(base).action,
        )
        assertEquals(
            "recipient_downtime",
            CustomSoundsCore.evaluatePlayback(base.copy(isDowntimeActive = true)).reason,
        )
        assertEquals(
            "etiquette_quiet_window",
            CustomSoundsCore.evaluatePlayback(base.copy(isEtiquetteQuietWindow = true)).reason,
        )
        assertEquals(
            "os_dnd_active",
            CustomSoundsCore.evaluatePlayback(base.copy(isOsDndActive = true)).reason,
        )
        assertEquals(
            "message_request",
            CustomSoundsCore.evaluatePlayback(base.copy(isMessageRequest = true)).reason,
        )
        assertEquals(
            "blocked_peer",
            CustomSoundsCore.evaluatePlayback(base.copy(isBlocked = true)).reason,
        )
        assertEquals(
            "identity_key_changed",
            CustomSoundsCore.evaluatePlayback(base.copy(hasUnreviewedIdentityChange = true)).reason,
        )
        assertEquals(
            "guest_mode",
            CustomSoundsCore.evaluatePlayback(base.copy(isGuest = true)).reason,
        )
        assertEquals(
            "signed_out",
            CustomSoundsCore.evaluatePlayback(base.copy(isSignedIn = false)).reason,
        )
        assertEquals(
            "burst_rate_limited",
            CustomSoundsCore.evaluatePlayback(base.copy(lastCustomPlayAtMs = nowMs - 5_000L))
                .reason,
        )
        assertEquals(
            CustomSoundPlaybackAction.PLAY_CUSTOM,
            CustomSoundsCore.evaluatePlayback(base.copy(lastCustomPlayAtMs = nowMs - 15_000L))
                .action,
        )

        // Outer FCM push privacy: zero sound metadata allowed
        assertTrue(
            CustomSoundsCore.validateOuterPushPayload(listOf("wake_token", "version"), "default")
                .isPrivacySafe
        )
        assertFalse(
            CustomSoundsCore.validateOuterPushPayload(listOf("custom_sound"), "default")
                .isPrivacySafe
        )
        assertFalse(
            CustomSoundsCore.validateOuterPushPayload(listOf("aps"), "peer_chime.caf").isPrivacySafe
        )

        // Android rolling 24h max-2 rotation cap + GC
        var state = AndroidChannelRegistryState()
        val r1 =
            CustomSoundsCore.resolveAndroidNotificationChannel(
                state,
                CustomSoundSlot.MESSAGE,
                "peer-1",
                sha1,
                nowMs,
            )
        assertFalse(r1.usedFallbackDefault)
        assertEquals(1, r1.rotationsUsedInWindow)
        state = r1.updatedState

        val r2 =
            CustomSoundsCore.resolveAndroidNotificationChannel(
                state,
                CustomSoundSlot.MESSAGE,
                "peer-1",
                sha2,
                nowMs + 60_000L,
            )
        assertFalse(r2.usedFallbackDefault)
        assertEquals(2, r2.rotationsUsedInWindow)
        assertEquals(listOf(r1.resolvedChannelId), r2.deletedChannelIds)
        state = r2.updatedState

        val r3 =
            CustomSoundsCore.resolveAndroidNotificationChannel(
                state,
                CustomSoundSlot.MESSAGE,
                "peer-1",
                sha3,
                nowMs + 120_000L,
            )
        assertTrue(r3.usedFallbackDefault)
        assertEquals("rotation_budget_exhausted", r3.reason)
        assertEquals(CustomSoundsPolicy.ANDROID_DEFAULT_MESSAGE_CHANNEL_ID, r3.resolvedChannelId)

        val gc =
            CustomSoundsCore.collectGarbageChannels(
                r3.updatedState,
                CustomSoundGcTrigger.ACCOUNT_ERASURE,
            )
        assertEquals(listOf(r2.resolvedChannelId), gc.deletedChannelIds)
        assertTrue(gc.updatedState.activeChannels.isEmpty())
    }

    private fun buildSyntheticLinearPcmCaf(
        samples: FloatArray,
        sampleRateHz: Int = 24_000,
    ): ByteArray {
        val pcmBytes = ByteArray(samples.size * 2)
        val pcmBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.BIG_ENDIAN)
        for (s in samples) {
            pcmBuf.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        }
        val out = ByteArrayOutputStream()
        // File header: "caff", version=1, flags=0
        out.write("caff".toByteArray(Charsets.US_ASCII))
        out.write(
            ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putShort(1).putShort(0).array()
        )
        // desc chunk: 32 bytes
        out.write("desc".toByteArray(Charsets.US_ASCII))
        out.write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(32L).array())
        val desc =
            ByteBuffer.allocate(32)
                .order(ByteOrder.BIG_ENDIAN)
                .putDouble(sampleRateHz.toDouble())
                .put("lpcm".toByteArray(Charsets.US_ASCII))
                .putInt(0) // big-endian signed integer PCM
                .putInt(2) // bytes per packet
                .putInt(1) // frames per packet
                .putInt(1) // mono
                .putInt(16) // 16-bit
        out.write(desc.array())
        // data chunk: 4-byte edit count + PCM
        out.write("data".toByteArray(Charsets.US_ASCII))
        out.write(
            ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(4L + pcmBytes.size).array()
        )
        out.write(ByteArray(4))
        out.write(pcmBytes)
        return out.toByteArray()
    }

    @Test
    fun crossPlatformWireDescriptorParityAndCafDecoding() {
        val nowMs = 1_760_000_000_000L
        val mediaId = UUID.randomUUID().toString()
        val blobId = UUID.randomUUID().toString()
        val keyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { (it + 3).toByte() })
        val sha = "a".repeat(64)
        val cipherSha = "b".repeat(64)

        val manifest =
            CustomSoundManifest(
                slot = CustomSoundSlot.MESSAGE,
                mediaId = mediaId,
                sha256 = sha,
                durationMs = 900L,
                byteLength = 4096L,
                mimeType = "audio/mp4",
                updatedAtMs = nowMs,
            )
        val desc =
            StoredSoundDescriptor(
                manifest = manifest,
                blobId = blobId,
                keyB64 = keyB64,
                cipherSha256 = cipherSha,
                cipherBytes = 4124L,
            )
        val encoded = CustomSoundStore.encodeWireDescriptor(desc)
        assertNotNull(encoded)
        assertEquals(blobId, encoded!!.getString("blob_id"))
        assertEquals(keyB64, encoded.getString("key_b64"))
        assertEquals(cipherSha, encoded.getString("cipher_sha256"))
        assertEquals(4124L, encoded.getLong("cipher_bytes"))
        assertFalse(
            "Wire JSON must emit compact flat fields, not nested attachment",
            encoded.has("attachment"),
        )

        // Decode iOS-originated `audio/x-caf` flat wire descriptor & reconstruct AttachmentManifest
        val iosJson =
            """{"version":1,"slot":"message","mediaId":"$mediaId","sha256":"$sha","durationMs":850,"byteLength":4096,"mimeType":"audio/x-caf","updatedAtMs":$nowMs,"removed":false,"blob_id":"$blobId","key_b64":"$keyB64","cipher_sha256":"$cipherSha","cipher_bytes":4124}"""
        val decodedIos = CustomSoundStore.decodeWireDescriptor(iosJson)
        assertNotNull(decodedIos)
        assertEquals("audio/x-caf", decodedIos!!.manifest.mimeType)
        assertEquals(blobId, decodedIos.blobId)
        val att = CustomSoundSyncCoordinator.resolveAttachmentManifest(decodedIos)
        assertNotNull(att)
        assertEquals(AttachmentKind.FILE, att!!.kind)
        assertEquals("audio/x-caf", att.contentType)
        assertEquals("sound.caf", att.filename)

        // Reject half-populated blob quad (missing key_b64)
        val partialJson =
            """{"version":1,"slot":"message","mediaId":"$mediaId","sha256":"$sha","durationMs":850,"byteLength":4096,"mimeType":"audio/x-caf","updatedAtMs":$nowMs,"removed":false,"blob_id":"$blobId"}"""
        assertNull(CustomSoundStore.decodeWireDescriptor(partialJson))

        // Decode synthetic Apple CAF v1 linear PCM into mono FloatArray
        val presetPcm = CustomSoundAudioEngine.synthesizePresetPcm(CustomSoundPreset.WOOD)
        val cafBytes = buildSyntheticLinearPcmCaf(presetPcm, CustomSoundAudioEngine.SAMPLE_RATE_HZ)
        val decodedCaf = CustomSoundAudioEngine.decodeLinearPcmCaf(cafBytes)
        assertNotNull(decodedCaf)
        assertEquals(CustomSoundAudioEngine.SAMPLE_RATE_HZ, decodedCaf!!.second)
        assertEquals(presetPcm.size, decodedCaf.first.size)
        assertNull(CustomSoundAudioEngine.decodeLinearPcmCaf(ByteArray(32)))
    }

    @Test
    fun channelManagerRoutesVerifiedCustomAndCrossPlatformSoundsAndEnforcesSilencerAndCap() {
        val tempDir = Files.createTempDirectory("vipi-channel-route-test").toFile()
        try {
            val account = UUID.randomUUID()
            val peer = UUID.randomUUID()
            val entityId = CustomSoundStore.directEntityId(peer)
            val overrideKey = CustomSoundStore.directOverrideKey(peer)
            val vault = InMemoryVaultStore(account)
            val nowMs = 1_760_000_000_000L

            val s1 =
                CustomSoundStore.storeVerifiedSoundFile(
                    cacheDir = tempDir,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    bytes = fakeValidM4aBytes(11, 3072),
                    declaredMime = "audio/mp4",
                    durationMs = 900L,
                    nowMs = nowMs,
                )!!
            val s2 =
                CustomSoundStore.storeVerifiedSoundFile(
                    cacheDir = tempDir,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    bytes = fakeValidM4aBytes(12, 3072),
                    declaredMime = "audio/mp4",
                    durationMs = 900L,
                    nowMs = nowMs + 1_000L,
                )!!
            val s3 =
                CustomSoundStore.storeVerifiedSoundFile(
                    cacheDir = tempDir,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    bytes = fakeValidM4aBytes(13, 3072),
                    declaredMime = "audio/mp4",
                    durationMs = 900L,
                    nowMs = nowMs + 2_000L,
                )!!

            fun setPeerSound(sha: String, bytes: Long, ts: Long) {
                val m =
                    CustomSoundManifest(
                        slot = CustomSoundSlot.MESSAGE,
                        mediaId = "snd_route_${sha.take(10)}",
                        sha256 = sha,
                        durationMs = 900L,
                        byteLength = bytes,
                        mimeType = "audio/mp4",
                        updatedAtMs = ts,
                    )
                vault.transaction {
                    CustomSoundStore.receiveDirectInTransaction(
                        vault = vault,
                        sender = peer,
                        rawField = CustomSoundStore.encodeWireDescriptor(StoredSoundDescriptor(m)),
                        isTrusted = true,
                        isBlocked = false,
                        hasRecovery = false,
                        nowMs = ts,
                    )
                }
            }

            setPeerSound(s1.sha256, s1.byteLength, nowMs)
            val baseReq =
                CustomSoundRouteRequest(
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    overrideKey = overrideKey,
                    nowMs = nowMs,
                )

            // 1. Trusted peer with ALLOW_TRUSTED_FRIENDS default routes to dynamic channel #1
            val r1 =
                CustomSoundChannelManager.resolveNotificationRouteWithCacheDir(
                    tempDir,
                    vault,
                    baseReq,
                )
            assertEquals(CustomSoundPlaybackAction.PLAY_CUSTOM, r1.decision.action)
            assertTrue(CustomSoundChannelManager.isDynamicCustomChannelId(r1.channelId))
            val (pushCh1, pushSilent1) = PushDelivery.resolveAlertChannelAndSilence(r1)
            assertEquals(r1.channelId, pushCh1)
            assertFalse(pushSilent1)

            // 2. Hard safety silencer matrix via CustomSoundChannelManager + PushDelivery
            val burst =
                CustomSoundChannelManager.resolveNotificationRouteWithCacheDir(
                    tempDir,
                    vault,
                    baseReq.copy(nowMs = nowMs + 5_000L),
                )
            assertEquals(CustomSoundPlaybackAction.SILENT, burst.decision.action)
            assertTrue(PushDelivery.resolveAlertChannelAndSilence(burst).second)

            val downtime =
                CustomSoundChannelManager.resolveNotificationRouteWithCacheDir(
                    tempDir,
                    vault,
                    baseReq.copy(isDowntimeActive = true, nowMs = nowMs + 20_000L),
                )
            assertEquals(CustomSoundPlaybackAction.SILENT, downtime.decision.action)
            assertEquals("recipient_downtime", downtime.decision.reason)
            assertTrue(PushDelivery.resolveAlertChannelAndSilence(downtime).second)

            val blocked =
                CustomSoundChannelManager.resolveNotificationRouteWithCacheDir(
                    tempDir,
                    vault,
                    baseReq.copy(isBlocked = true, nowMs = nowMs + 20_000L),
                )
            assertEquals(CustomSoundPlaybackAction.SILENT, blocked.decision.action)

            val request =
                CustomSoundChannelManager.resolveNotificationRouteWithCacheDir(
                    tempDir,
                    vault,
                    baseReq.copy(isMessageRequest = true, nowMs = nowMs + 20_000L),
                )
            assertEquals(CustomSoundPlaybackAction.FALLBACK_DEFAULT, request.decision.action)
            assertEquals(CustomSoundsPolicy.ANDROID_DEFAULT_MESSAGE_CHANNEL_ID, request.channelId)

            val idChanged =
                CustomSoundChannelManager.resolveNotificationRouteWithCacheDir(
                    tempDir,
                    vault,
                    baseReq.copy(hasUnreviewedIdentityChange = true, nowMs = nowMs + 20_000L),
                )
            assertEquals(CustomSoundPlaybackAction.FALLBACK_DEFAULT, idChanged.decision.action)

            // 3. Rotation #2 succeeds; Rotation #3 within 24h hits cap and falls back to default
            setPeerSound(s2.sha256, s2.byteLength, nowMs + 30_000L)
            val r2 =
                CustomSoundChannelManager.resolveNotificationRouteWithCacheDir(
                    tempDir,
                    vault,
                    baseReq.copy(nowMs = nowMs + 30_000L),
                )
            assertEquals(CustomSoundPlaybackAction.PLAY_CUSTOM, r2.decision.action)
            assertEquals(2, r2.channelResolution?.rotationsUsedInWindow)

            setPeerSound(s3.sha256, s3.byteLength, nowMs + 60_000L)
            val r3 =
                CustomSoundChannelManager.resolveNotificationRouteWithCacheDir(
                    tempDir,
                    vault,
                    baseReq.copy(nowMs = nowMs + 60_000L),
                )
            assertTrue(r3.channelResolution?.usedFallbackDefault == true)
            assertEquals(CustomSoundsPolicy.ANDROID_DEFAULT_MESSAGE_CHANNEL_ID, r3.channelId)

            // 4. Cross-platform iOS `.caf` manifest resolved via verified LocalVerifiedSoundAsset
            val iosSourceSha = "e".repeat(64)
            val iosManifest =
                CustomSoundManifest(
                    slot = CustomSoundSlot.CALL_ME,
                    mediaId = "preset_chime_ios01",
                    sha256 = iosSourceSha,
                    durationMs = 900L,
                    byteLength = 12_000L,
                    mimeType = "audio/x-caf",
                    updatedAtMs = nowMs + 90_000L,
                )
            val localTranscoded =
                CustomSoundStore.storeVerifiedSoundFile(
                    cacheDir = tempDir,
                    slot = CustomSoundSlot.CALL_ME,
                    entityId = entityId,
                    bytes = fakeValidM4aBytes(21, 2048),
                    declaredMime = "audio/mp4",
                    durationMs = 900L,
                    nowMs = nowMs + 90_000L,
                )!!
            vault.transaction {
                CustomSoundStore.receiveDirectInTransaction(
                    vault = vault,
                    sender = peer,
                    rawField =
                        CustomSoundStore.encodeWireDescriptor(
                            StoredSoundDescriptor(iosManifest, presetId = "chime")
                        ),
                    isTrusted = true,
                    isBlocked = false,
                    hasRecovery = false,
                    nowMs = nowMs + 90_000L,
                )
                CustomSoundStore.saveLocalAssetInTransaction(
                    vault = vault,
                    slot = CustomSoundSlot.CALL_ME,
                    entityId = entityId,
                    asset =
                        LocalVerifiedSoundAsset(
                            sourceSha256 = iosSourceSha,
                            filename = localTranscoded.file.name,
                            localSha256 = localTranscoded.sha256,
                            localBytes = localTranscoded.byteLength,
                            localMime = "audio/mp4",
                        ),
                )
            }
            val crossRoute =
                CustomSoundChannelManager.resolveNotificationRouteWithCacheDir(
                    tempDir,
                    vault,
                    baseReq.copy(slot = CustomSoundSlot.CALL_ME, nowMs = nowMs + 90_000L),
                )
            assertEquals(CustomSoundPlaybackAction.PLAY_CUSTOM, crossRoute.decision.action)
            assertTrue(CustomSoundChannelManager.isDynamicCustomChannelId(crossRoute.channelId))

            // Garbage collection wipes peer dynamic channels from vault registry
            val gc =
                CustomSoundChannelManager.collectGarbageInVault(
                    vault,
                    CustomSoundGcTrigger.PEER_BLOCKED,
                    entityId,
                )
            assertTrue(gc.deletedChannelIds.isNotEmpty())
            assertTrue(gc.updatedState.activeChannels.isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun slotScopedWipeContainerMagicOnReadGroupMirrorGuestGatesAndDeviceRecoveryWipe() {
        val tempDir = Files.createTempDirectory("vipi-custom-sound-audit-test").toFile()
        try {
            val account = UUID.randomUUID()
            val peer = UUID.randomUUID()
            val groupId = UUID.randomUUID()
            val entityId = CustomSoundStore.directEntityId(peer)
            val vault = InMemoryVaultStore(account)
            val nowMs = 1_760_000_000_000L

            // 1. Slot-scoped wipe deletes MESSAGE file without touching CALL_ME file
            val msgFile =
                CustomSoundStore.storeVerifiedSoundFile(
                    cacheDir = tempDir,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    bytes = fakeValidM4aBytes(31, 2048),
                    declaredMime = "audio/mp4",
                    durationMs = 800L,
                )!!
            val callMeFile =
                CustomSoundStore.storeVerifiedSoundFile(
                    cacheDir = tempDir,
                    slot = CustomSoundSlot.CALL_ME,
                    entityId = entityId,
                    bytes = fakeValidM4aBytes(32, 2048),
                    declaredMime = "audio/mp4",
                    durationMs = 800L,
                )!!
            assertEquals(
                1,
                CustomSoundStore.wipeEntityFiles(tempDir, entityId, CustomSoundSlot.MESSAGE),
            )
            assertFalse(msgFile.file.exists())
            assertTrue(callMeFile.file.exists())

            // 2. Spoofed non-M4A file whose SHA-256 matches manifest still fails container magic on
            // read
            val spoofBytes = ByteArray(1024) { 0x41 }
            val spoofSha = CustomSoundStore.sha256Hex(spoofBytes)
            val spoofName =
                CustomSoundsCore.localCacheFilename(
                    CustomSoundSlot.MESSAGE,
                    entityId,
                    spoofSha,
                    "m4a",
                )!!
            val spoofFile = File(tempDir, spoofName).apply { writeBytes(spoofBytes) }
            val spoofManifest =
                CustomSoundManifest(
                    slot = CustomSoundSlot.MESSAGE,
                    mediaId = "snd_spoof_0001",
                    sha256 = spoofSha,
                    durationMs = 800L,
                    byteLength = spoofBytes.size.toLong(),
                    mimeType = "audio/mp4",
                    updatedAtMs = nowMs,
                )
            assertNull(
                CustomSoundStore.resolveVerifiedSoundFile(
                    tempDir,
                    CustomSoundSlot.MESSAGE,
                    entityId,
                    spoofManifest,
                )
            )
            assertFalse("Spoofed container file must be deleted on read", spoofFile.exists())

            // 3. Own GROUP sound mirrors into KIND_PEER_MANIFEST for local alerts
            val groupBytes = fakeValidM4aBytes(33, 2048)
            val groupManifest =
                CustomSoundManifest(
                    slot = CustomSoundSlot.GROUP,
                    mediaId = "preset_wood_group01",
                    sha256 = CustomSoundStore.sha256Hex(groupBytes),
                    durationMs = 600L,
                    byteLength = groupBytes.size.toLong(),
                    mimeType = "audio/mp4",
                    updatedAtMs = nowMs,
                )
            CustomSoundStore.saveOwnDescriptor(
                vault,
                StoredSoundDescriptor(groupManifest, presetId = "wood"),
                groupId = groupId,
            )
            assertEquals(
                groupManifest,
                CustomSoundStore.readPeerDescriptor(
                        vault,
                        CustomSoundSlot.GROUP,
                        CustomSoundStore.groupEntityId(groupId),
                    )
                    ?.manifest,
            )

            // 4. Blocked or identity-changed group sender cannot overwrite group sound
            val blockedGroupManifest = groupManifest.copy(updatedAtMs = nowMs + 5_000L)
            val blockedWire =
                CustomSoundStore.encodeWireDescriptor(StoredSoundDescriptor(blockedGroupManifest))
            vault.transaction {
                assertNull(
                    CustomSoundStore.receiveGroupInTransaction(
                        vault,
                        groupId,
                        blockedWire,
                        nowMs + 5_000L,
                        isBlocked = true,
                    )
                )
                assertNull(
                    CustomSoundStore.receiveGroupInTransaction(
                        vault,
                        groupId,
                        blockedWire,
                        nowMs + 5_000L,
                        hasRecovery = true,
                    )
                )
            }

            // 5. Guest peer & guest self cannot send or receive 1:1 custom sounds; direct rejects
            // GROUP slot
            val peerManifest =
                CustomSoundManifest(
                    slot = CustomSoundSlot.MESSAGE,
                    mediaId = "preset_chime_direct1",
                    sha256 = CustomSoundStore.sha256Hex(fakeValidM4aBytes(34, 2048)),
                    durationMs = 900L,
                    byteLength = 2048L,
                    mimeType = "audio/mp4",
                    updatedAtMs = nowMs,
                )
            val peerWire =
                CustomSoundStore.encodeWireDescriptor(StoredSoundDescriptor(peerManifest))
            vault.transaction {
                assertNull(
                    CustomSoundStore.receiveDirectInTransaction(
                        vault = vault,
                        sender = peer,
                        rawField = peerWire,
                        isTrusted = true,
                        isBlocked = false,
                        hasRecovery = false,
                        nowMs = nowMs,
                        isGuest = true,
                    )
                )
                assertNull(
                    CustomSoundStore.receiveDirectInTransaction(
                        vault = vault,
                        sender = peer,
                        rawField = blockedWire,
                        isTrusted = true,
                        isBlocked = false,
                        hasRecovery = false,
                        nowMs = nowMs,
                    )
                )
            }

            // 6. Block & delete conversation atomically wipe peer custom sound state
            val blockedPeer = UUID.randomUUID()
            val blockedEntityId = CustomSoundStore.directEntityId(blockedPeer)
            vault.transaction {
                MessageRequests.markAcceptedInTransaction(vault, peer)
                MessageRequests.markAcceptedInTransaction(vault, blockedPeer)
                CustomSoundStore.receiveDirectInTransaction(
                    vault = vault,
                    sender = peer,
                    rawField = peerWire,
                    isTrusted = true,
                    isBlocked = false,
                    hasRecovery = false,
                    nowMs = nowMs,
                )
                CustomSoundStore.receiveDirectInTransaction(
                    vault = vault,
                    sender = blockedPeer,
                    rawField = peerWire,
                    isTrusted = true,
                    isBlocked = false,
                    hasRecovery = false,
                    nowMs = nowMs,
                )
                CustomSoundStore.setEntityOverrideInTransaction(
                    vault,
                    CustomSoundStore.directOverrideKey(peer),
                    CustomSoundPeerOverride.ALLOW,
                )
                CustomSoundStore.setEntityOverrideInTransaction(
                    vault,
                    CustomSoundStore.directOverrideKey(blockedPeer),
                    CustomSoundPeerOverride.ALLOW,
                )
                CustomSoundStore.recordCustomPlayAtMsInTransaction(
                    vault,
                    CustomSoundSlot.MESSAGE,
                    entityId,
                    nowMs,
                )
                CustomSoundStore.recordCustomPlayAtMsInTransaction(
                    vault,
                    CustomSoundSlot.MESSAGE,
                    blockedEntityId,
                    nowMs,
                )
            }
            assertNotNull(
                CustomSoundStore.readPeerDescriptor(vault, CustomSoundSlot.MESSAGE, entityId)
            )
            assertNotNull(
                CustomSoundStore.readPeerDescriptor(vault, CustomSoundSlot.MESSAGE, blockedEntityId)
            )
            // Blocking a peer via MessageJournal.setBlockedBatchInTransaction wipes their custom
            // sound
            // state atomically without affecting other trusted peers.
            vault.transaction {
                MessageJournal.setBlockedBatchInTransaction(vault, true, setOf(blockedPeer))
            }
            assertNull(
                CustomSoundStore.readPeerDescriptor(vault, CustomSoundSlot.MESSAGE, blockedEntityId)
            )
            assertEquals(
                CustomSoundPeerOverride.INHERIT,
                CustomSoundStore.readEntityOverride(
                    vault,
                    CustomSoundStore.directOverrideKey(blockedPeer),
                ),
            )
            assertNotNull(
                CustomSoundStore.readPeerDescriptor(vault, CustomSoundSlot.MESSAGE, entityId)
            )
            MessageRequests.deleteConversation(vault, peer)
            assertNull(
                CustomSoundStore.readPeerDescriptor(vault, CustomSoundSlot.MESSAGE, entityId)
            )
            assertEquals(
                CustomSoundPeerOverride.INHERIT,
                CustomSoundStore.readEntityOverride(
                    vault,
                    CustomSoundStore.directOverrideKey(peer),
                ),
            )

            // 7. DeviceRecovery.commit wipes ephemeral custom sound kinds while preserving own
            // policy/sound
            val core = MessagingCore(vault)
            CustomSoundStore.setGlobalPolicy(vault, CustomSoundGlobalPolicy.ASK_PER_FRIEND)
            CustomSoundStore.saveOwnDescriptor(vault, StoredSoundDescriptor(peerManifest))
            vault.transaction {
                CustomSoundStore.receiveDirectInTransaction(
                    vault = vault,
                    sender = peer,
                    rawField = peerWire,
                    isTrusted = true,
                    isBlocked = false,
                    hasRecovery = false,
                    nowMs = nowMs + 10_000L,
                )
                CustomSoundStore.recordCustomPlayAtMsInTransaction(
                    vault,
                    CustomSoundSlot.MESSAGE,
                    entityId,
                    nowMs + 10_000L,
                )
                vault.put(
                    CustomSoundStore.KIND_SENT_LEDGER,
                    "delivered:message:$entityId:d1",
                    "fp".toByteArray(),
                )
            }
            val candidate = DeviceRecovery.candidate(vault, core.device)
            DeviceRecovery.commit(vault, core.device, candidate)
            assertEquals(
                CustomSoundGlobalPolicy.ASK_PER_FRIEND,
                CustomSoundStore.readGlobalPolicy(vault),
            )
            assertNotNull(CustomSoundStore.readOwnDescriptor(vault, CustomSoundSlot.MESSAGE))
            vault.transaction {
                for (kind in CustomSoundsPolicy.DEVICE_RECOVERY_WIPE_VAULT_KINDS) {
                    assertTrue("DeviceRecovery.commit must wipe $kind", vault.ids(kind).isEmpty())
                }
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun dynamicChannelReuseRefreshesSoundUriPermissionAcrossReboot() {
        val tempDir = Files.createTempDirectory("vipi-sound-uri-refresh").toFile()
        try {
            val soundFile =
                File(tempDir, "vipi_message_peer_abc.m4a").apply {
                    writeBytes(fakeValidM4aBytes(seed = 9))
                }
            val entityId = CustomSoundStore.directEntityId(UUID.randomUUID())
            val soundSha = CustomSoundStore.sha256Hex(soundFile.readBytes())
            val nowMs = 1_760_000_000_000L

            // 1. Initial channel creation calls createChannel (not refreshSoundUriPermission).
            val firstResolution =
                CustomSoundsCore.resolveAndroidNotificationChannel(
                    state = AndroidChannelRegistryState(),
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    soundSha256 = soundSha,
                    nowMs = nowMs,
                )
            assertNotNull(firstResolution.createdChannelId)
            var createCalls = 0
            var refreshCalls = 0
            val created =
                CustomSoundChannelManager.applyResolvedDynamicChannel(
                    resolution = firstResolution,
                    slot = CustomSoundSlot.MESSAGE,
                    soundFile = soundFile,
                    deleteChannel = {},
                    createChannel = { _, _ ->
                        createCalls++
                        true
                    },
                    refreshSoundUriPermission = {
                        refreshCalls++
                        true
                    },
                )
            assertEquals(1, createCalls)
            assertEquals(0, refreshCalls)
            assertFalse(created.usedFallbackDefault)

            // 2. Post-reboot channel reuse (createdChannelId == null && !usedFallbackDefault)
            // MUST unconditionally refresh the FileProvider URI read permission.
            val reuseResolution =
                CustomSoundsCore.resolveAndroidNotificationChannel(
                    state = firstResolution.updatedState,
                    slot = CustomSoundSlot.MESSAGE,
                    entityId = entityId,
                    soundSha256 = soundSha,
                    nowMs = nowMs + 60_000L,
                )
            assertNull(reuseResolution.createdChannelId)
            assertFalse(reuseResolution.usedFallbackDefault)
            var refreshedFile: File? = null
            val reused =
                CustomSoundChannelManager.applyResolvedDynamicChannel(
                    resolution = reuseResolution,
                    slot = CustomSoundSlot.MESSAGE,
                    soundFile = soundFile,
                    deleteChannel = {},
                    createChannel = { _, _ ->
                        createCalls++
                        true
                    },
                    refreshSoundUriPermission = { file ->
                        refreshCalls++
                        refreshedFile = file
                        true
                    },
                )
            assertEquals(1, createCalls)
            assertEquals(1, refreshCalls)
            assertEquals(soundFile, refreshedFile)
            assertEquals(reuseResolution.resolvedChannelId, reused.resolvedChannelId)
            assertFalse(reused.usedFallbackDefault)

            // 3. When URI permission refresh fails (e.g. file unreadable), fail safely to default.
            val failedReuse =
                CustomSoundChannelManager.applyResolvedDynamicChannel(
                    resolution = reuseResolution,
                    slot = CustomSoundSlot.MESSAGE,
                    soundFile = soundFile,
                    deleteChannel = {},
                    createChannel = { _, _ -> true },
                    refreshSoundUriPermission = { false },
                )
            assertTrue(failedReuse.usedFallbackDefault)
            assertEquals(
                CustomSoundsCore.defaultAndroidChannelId(CustomSoundSlot.MESSAGE),
                failedReuse.resolvedChannelId,
            )
            assertEquals("channel_sound_uri_unavailable", failedReuse.reason)

            // 4. Failed createChannel MUST NOT delete old active channels.
            val deletedOnCreateFailure = mutableListOf<String>()
            val failedCreate =
                CustomSoundChannelManager.applyResolvedDynamicChannel(
                    resolution =
                        firstResolution.copy(deletedChannelIds = listOf("vipi_peer_old_11111111")),
                    slot = CustomSoundSlot.MESSAGE,
                    soundFile = soundFile,
                    deleteChannel = { deletedOnCreateFailure += it },
                    createChannel = { _, _ -> false },
                    refreshSoundUriPermission = { true },
                )
            assertTrue(failedCreate.usedFallbackDefault)
            assertEquals("channel_sound_uri_unavailable", failedCreate.reason)
            assertTrue(deletedOnCreateFailure.isEmpty())

            // 5. Fallback resolutions do not attempt URI permission refresh.
            var fallbackRefreshCalls = 0
            CustomSoundChannelManager.applyResolvedDynamicChannel(
                resolution = reuseResolution.copy(usedFallbackDefault = true),
                slot = CustomSoundSlot.MESSAGE,
                soundFile = soundFile,
                deleteChannel = {},
                createChannel = { _, _ -> true },
                refreshSoundUriPermission = {
                    fallbackRefreshCalls++
                    true
                },
            )
            assertEquals(0, fallbackRefreshCalls)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
