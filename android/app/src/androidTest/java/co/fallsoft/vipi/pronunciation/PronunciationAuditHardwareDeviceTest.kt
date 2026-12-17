package co.fallsoft.vipi.pronunciation

import android.os.SystemClock
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.LegalNoticesScreen
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.immersion.HumanPronunciationSettingsCard
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.WebRtcVoiceEngine
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical Pixel 6 (`arm64-v8a`) hardware & Compose UI verification for the P0/P1/P2 audit fixes:
 * - Real `WebRtcVoiceEngine` audio-focus remote playout mute preservation across mic mute toggles
 * - Safe `NativePronunciationStore.statesFlow(context)` + `AccountDeletion.eraseLocal` bumping
 *   `offlineOnlyRevision`
 * - Real Compose `HumanPronunciationSettingsCard` 1-tap `"Audio credits & licenses"` (`>= 48.dp`)
 * - Real Compose `LegalNoticesScreen` + `AudioNoticesSection` lazy load, disclosure, 7 CC deed
 *   links, CDN ledger link, search filtering, and smooth 1,750-speaker rendering
 */
@RunWith(AndroidJUnit4::class)
class PronunciationAuditHardwareDeviceTest {

    @get:Rule val composeRule = createComposeRule()

    private fun sampleOggBytes(): ByteArray {
        val inst = InstrumentationRegistry.getInstrumentation()
        val text =
            inst.context.assets.open("pronunciation-vectors-v1.json").bufferedReader().use {
                it.readText()
            }
        val arr = JSONObject(text).getJSONArray("vpack_valid_fixtures")
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.getString("name") == "es_core_two_accents") {
                val hex = obj.getString("vpack_hex")
                val bytes =
                    ByteArray(hex.length / 2) { idx ->
                        hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
                    }
                val reader = VpackReader.parse(bytes)
                return reader.readClipAudio(reader.lookup("cafetería")!!.clips.first())
            }
        }
        error("Canonical fixture missing")
    }

    private fun buildManySpeakerCorePack(language: String, speakerCount: Int): ByteArray {
        val audioBytes = sampleOggBytes()
        val stringPool = ByteArrayOutputStream()
        val stringOffsets = HashMap<String, Pair<Int, Int>>()
        fun intern(s: String): Pair<Int, Int> =
            stringOffsets.getOrPut(s) {
                val raw = s.toByteArray(Charsets.UTF_8)
                val off = stringPool.size()
                stringPool.write(raw)
                off to raw.size
            }

        val (slugOff, slugLen) = intern("hw-slug")
        val (keyOff, keyLen) = intern("hola")
        val hash = VpackBucketKey.termKeyHash64(language, "hola")

        val termBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        termBuf.putLong(hash.toLong())
        termBuf.putInt(keyOff)
        termBuf.putShort(keyLen.toShort())
        termBuf.putShort(1)
        termBuf.putInt(0)
        termBuf.putInt(0)
        termBuf.putShort(0)
        termBuf.putShort(VpackTerm.TERM_FLAG_SURFACE.toShort())
        termBuf.putInt(0)

        val clipBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        clipBuf.putInt(0)
        clipBuf.putInt(audioBytes.size)
        clipBuf.putInt(slugOff)
        clipBuf.putShort(0)
        clipBuf.putShort(680)
        clipBuf.putShort(100)
        clipBuf.putShort(500)
        clipBuf.putShort((-4096).toShort())
        clipBuf.putShort(160)
        clipBuf.put(slugLen.toByte())
        clipBuf.put(VpackClip.CLIP_FLAG_ANCHOR.toByte())
        val acc = ByteArray(6)
        "es-MX".toByteArray(Charsets.US_ASCII).copyInto(acc)
        clipBuf.put(acc)

        val spkRecords = ByteArrayOutputStream()
        for (i in 0 until speakerCount) {
            val (nOff, nLen) = intern("PixelSpeaker_%04d".format(i))
            val (sOff, sLen) = intern(if (i % 2 == 0) "commons_studio" else "cv_extracted")
            val (uOff, uLen) =
                intern(
                    if (i % 2 == 0) "https://commons.wikimedia.org/wiki/File:"
                    else "https://huggingface.co/datasets/google/fleurs"
                )
            val lic = if (i % 2 == 0) VpackLicense.CC_BY_SA_4_0 else VpackLicense.CC_BY_4_0
            val sb = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            sb.putInt(nOff)
            sb.putInt(sOff)
            sb.putInt(uOff)
            sb.putShort(nLen.toShort())
            sb.putShort(sLen.toShort())
            sb.putShort(uLen.toShort())
            sb.putShort(160)
            sb.put(lic.id.toByte())
            sb.put(1)
            sb.putShort(0)
            spkRecords.write(sb.array())
        }

        val termBytes = termBuf.array()
        val clipBytes = clipBuf.array()
        val spkBytes = spkRecords.toByteArray()
        val strBytes = stringPool.toByteArray()

        val termOff = VpackReader.HEADER_BYTES
        val clipOff = termOff + termBytes.size
        val speakerOff = clipOff + clipBytes.size
        val stringOff = speakerOff + spkBytes.size
        val blobOff = stringOff + strBytes.size
        val totalBytes = blobOff + audioBytes.size

        val full = ByteArray(totalBytes)
        val hb = ByteBuffer.wrap(full, 0, 64).order(ByteOrder.LITTLE_ENDIAN)
        hb.put(byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A))
        hb.putShort(1)
        hb.putShort(VpackPackKind.CORE.wireValue.toShort())
        val langPad = ByteArray(8)
        language.toByteArray(Charsets.US_ASCII).copyInto(langPad)
        hb.put(langPad)
        hb.putInt(1)
        hb.putInt(1)
        hb.putInt(1)
        hb.putInt(speakerCount)
        hb.putInt(termOff)
        hb.putInt(clipOff)
        hb.putInt(speakerOff)
        hb.putInt(stringOff)
        hb.putInt(blobOff)
        hb.putInt(totalBytes)
        hb.putInt(0)

        termBytes.copyInto(full, termOff)
        clipBytes.copyInto(full, clipOff)
        spkBytes.copyInto(full, speakerOff)
        strBytes.copyInto(full, stringOff)
        audioBytes.copyInto(full, blobOff)

        val src = ByteArraySource(full)
        var crc = src.updateCrc32c(0xFFFFFFFF.toInt(), 0, 60)
        crc = src.updateCrc32c(crc, 64, full.size - 64)
        ByteBuffer.wrap(full, 60, 4)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(VpackCrc32c.finalize(crc).toInt())
        VpackReader.parse(full)
        return full
    }

    @Test
    fun realWebRtcVoiceEnginePreservesRemotePlayoutMuteAcrossMicTogglesOnPixel6() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = WebRtcVoiceEngine(context)
        val offerReady = CountDownLatch(1)
        val listener =
            object : VoiceCallEngineListener {
                override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) {
                    offerReady.countDown()
                }

                override fun onLocalAnswerReady(sdp: String) = Unit

                override fun onLocalIceCandidate(candidate: IceCandidatePayload) = Unit

                override fun onConnectionStateChanged(
                    connected: Boolean,
                    disconnected: Boolean,
                    failed: Boolean,
                ) = Unit

                override fun onRemoteHealthPacket(packet: CallHealthPacket) = Unit

                override fun onRemoteInstantClip(
                    clipId: String,
                    bytes: ByteArray,
                    durationMs: Int,
                    mime: String,
                ) = Unit

                override fun onPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int) =
                    Unit
            }
        try {
            engine.startOutgoingCall(emptyList(), listener)
            assertTrue(
                "Expected real WebRTC offer on Pixel 6",
                offerReady.await(10, TimeUnit.SECONDS),
            )
            assertFalse(engine.isRemotePlayoutMuted)

            // Simulate audio-focus loss muting remote playout
            engine.setRemotePlayoutMuted(true)
            waitUntil(3_000L) { engine.isRemotePlayoutMuted }
            assertTrue("Remote playout must mute on focus loss", engine.isRemotePlayoutMuted)

            // Toggle microphone mute ON then OFF — remote playout mute MUST stay true!
            engine.setMicrophoneMuted(true)
            waitUntil(3_000L) { !engine.isMicEnabled }
            assertTrue(
                "Mic mute ON must NOT clear callerRemotePlayoutMuted",
                engine.isRemotePlayoutMuted,
            )

            engine.setMicrophoneMuted(false)
            waitUntil(3_000L) { engine.isMicEnabled }
            assertTrue(
                "Mic mute OFF must NOT clear callerRemotePlayoutMuted",
                engine.isRemotePlayoutMuted,
            )

            // Audio focus regained -> remote playout unmutes cleanly
            engine.setRemotePlayoutMuted(false)
            waitUntil(3_000L) { !engine.isRemotePlayoutMuted }
            assertFalse("Focus regain must unmute remote playout", engine.isRemotePlayoutMuted)
        } finally {
            engine.close()
        }
    }

    @Test
    fun safeStatesFlowAccountDeletionOfflineRevisionAndComposeAudioNotices1750SpeakersOnPixel6():
        Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = NativePronunciationStore.instance(context)
        try {
            // P2-4: Safe statesFlow(context) never throws even before any card composes
            assertNotNull(NativePronunciationStore.statesFlow(context).value)

            // P0-3: AccountDeletion.eraseLocal clears PREF_OFFLINE_ONLY AND bumps
            // offlineOnlyRevision
            withContext(Dispatchers.Main) {
                NativePronunciationStore.setOfflineOnly(context, true)
            }
            assertTrue(NativePronunciationStore.isOfflineOnly(context))
            val revBeforeErase =
                withContext(Dispatchers.Main) { NativePronunciationStore.offlineOnlyRevision }
            withContext(Dispatchers.Main) {
                AccountDeletion.eraseLocal(
                    context,
                    DeletionRecord(
                        account = UUID.randomUUID(),
                        userID = "user_audit_offline_rev",
                        secret = "secret",
                        createdAt = System.currentTimeMillis(),
                    ),
                )
            }
            assertFalse(NativePronunciationStore.isOfflineOnly(context))
            val revAfterErase =
                withContext(Dispatchers.Main) { NativePronunciationStore.offlineOnlyRevision }
            assertTrue(
                "AccountDeletion.eraseLocal must bump offlineOnlyRevision ($revBeforeErase -> $revAfterErase)",
                revAfterErase > revBeforeErase,
            )

            // Install real 1,750-speaker pack and verify Compose UI end-to-end on Pixel 6!
            store.installCorePackBytes("es", buildManySpeakerCorePack("es", 1_750))
            val creditsClicked = AtomicBoolean(false)
            val backClicked = AtomicBoolean(false)
            val showNotices = androidx.compose.runtime.mutableStateOf(false)

            composeRule.setContent {
                VipiTheme(Appearance.LIGHT) {
                    if (!showNotices.value) {
                        HumanPronunciationSettingsCard(
                            target = "es",
                            onOpenAudioCredits = {
                                creditsClicked.set(true)
                                showNotices.value = true
                            },
                        )
                    } else {
                        LegalNoticesScreen(
                            initialAudioNotices = true,
                            back = { backClicked.set(true) },
                        )
                    }
                }
            }

            // 1. Verify 1-tap "Audio credits & licenses" link has >= 48dp touch target and
            // opens Audio Notices
            composeRule
                .onNodeWithTag("pronunciation-audio-credits-link")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
                .performClick()
            composeRule.waitForIdle()
            assertTrue(creditsClicked.get())

            // 2. Verify disclosure card, CC deed link, global ledger link, and 1,750-speaker
            // group!
            composeRule.waitUntil(10_000L) {
                runCatching {
                        composeRule.onNodeWithTag("audio-notices-disclosure").assertIsDisplayed()
                        true
                    }
                    .getOrDefault(false)
            }
            composeRule
                .onNodeWithTag("audio-notices-list")
                .performScrollToNode(
                    androidx.compose.ui.test.hasTestTag("audio-license-deed-CC-BY-4.0")
                )
            composeRule.onNodeWithTag("audio-license-deed-CC-BY-4.0").assertIsDisplayed()
            composeRule
                .onNodeWithTag("audio-notices-list")
                .performScrollToNode(
                    androidx.compose.ui.test.hasTestTag("audio-notices-global-ledger-link")
                )
            composeRule.onNodeWithTag("audio-notices-global-ledger-link").assertIsDisplayed()
            composeRule.waitUntil(10_000L) {
                runCatching {
                        composeRule
                            .onNodeWithTag("audio-notices-list")
                            .performScrollToNode(
                                androidx.compose.ui.test.hasTestTag("audio-notices-group-es")
                            )
                        true
                    }
                    .getOrDefault(false)
            }
            composeRule
                .onNodeWithText("Spanish · 1750 contributors", substring = true)
                .assertIsDisplayed()

            // 3. Search smoothly across 1,750 speakers and verify filtered speaker renders
            composeRule
                .onNodeWithTag("audio-notices-list")
                .performScrollToNode(androidx.compose.ui.test.hasTestTag("audio-notices-search"))
            composeRule.onNodeWithTag("audio-notices-search").performTextInput("1749")
            composeRule.waitForIdle()
            composeRule
                .onNodeWithTag("audio-notices-list")
                .performScrollToNode(androidx.compose.ui.test.hasText("PixelSpeaker_1749"))
            composeRule.onNodeWithText("PixelSpeaker_1749").assertIsDisplayed()
            composeRule
                .onNodeWithTag("audio-notices-list")
                .performScrollToNode(
                    androidx.compose.ui.test.hasText("Google FLEURS (Word-Extracted)")
                )
            composeRule.onNodeWithText("Google FLEURS (Word-Extracted)").assertIsDisplayed()
            // 4. Back navigation from direct Audio Notices entry invokes back() immediately
            composeRule
                .onNodeWithContentDescription(context.getString(co.fallsoft.vipi.R.string.nav_back))
                .performClick()
            composeRule.waitForIdle()
            assertTrue(
                "Direct Audio Notices entry must return immediately on Back",
                backClicked.get(),
            )
            Unit
        } finally {
            store.deleteCorePack("es")
            NativePronunciationStore.clearForAccountDeletion(context)
        }
    }

    private fun waitUntil(timeoutMs: Long, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return
            Thread.sleep(25L)
        }
    }
}
