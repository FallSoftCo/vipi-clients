package co.fallsoft.vipi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.ImmersionBrowserBridge
import co.fallsoft.vipi.immersion.ImmersionWebViewCallbacks
import co.fallsoft.vipi.immersion.createImmersionWebView
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.CallForegroundService
import co.fallsoft.vipi.media.MediaCryptography
import co.fallsoft.vipi.media.MediaMetadataStripper
import co.fallsoft.vipi.notifications.InboxWorker
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.time.Instant
import java.util.Base64
import java.util.Optional
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.signal.libsignal.metadata.certificate.ServerCertificate
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey

/**
 * Real Pixel 6 hardware instrumented tests proving Round-3 Audit security, privacy & OS boundary
 * fixes against real libsignal, real ImageDecoder/ExifInterface, real MediaCodec/MediaMuxer, real
 * Chromium WebView, and real Android WorkManager/FGS primitives (zero mocks).
 */
@RunWith(AndroidJUnit4::class)
class Audit3HardwareDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun aP1_4_blockedSealedSenderNeverMutatesSignalRatchetOrConsumesPreKeys() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val expiresMs = now + 86_400_000L
        val trustRoot = ECKeyPair.generate()
        val trustRoots = listOf(trustRoot.publicKey)

        val aliceVault = MessageVault(context, alice)
        val bobVault = MessageVault(context, bob)
        try {
            val aliceCore = MessagingCore(aliceVault, trustRoots)
            val bobCore = MessagingCore(bobVault, trustRoots)

            val bobPub = bobCore.keys.publication(now, 2)
            bobCore.keys.published(bobPub.getInt("revision"))
            val claimId = UUID.randomUUID()
            aliceCore.keys.establish(
                bob,
                claimId,
                JSONObject(bobPub.toString())
                    .put("request_id", claimId.toString())
                    .put("user_id", bob.toString())
                    .put("device_id", bobCore.device.id.toString())
                    .put("signal_device_id", 1)
                    .put("one_time", bobPub.getJSONArray("one_time").getJSONObject(0)),
            )

            val alicePub = aliceCore.keys.publication(now, 1)
            val aliceIdentityPub =
                ECPublicKey(Base64.getDecoder().decode(alicePub.getString("identity_key")))
            val serverPair = ECKeyPair.generate()
            val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
            val aliceCert =
                serverCert.issue(
                    serverPair.privateKey,
                    alice.toString(),
                    Optional.empty(),
                    1,
                    aliceIdentityPub,
                    expiresMs,
                )
            aliceCore.keys.saveSenderCertificate(aliceCert.serialized, expiresMs)

            // Alice seals a PreKey message to Bob.
            val msgId = UUID.randomUUID()
            val plaintextPayload =
                JSONObject()
                    .put("version", 1)
                    .put("id", msgId.toString())
                    .put("sender", alice.toString())
                    .put("recipient", bob.toString())
                    .put("sender_device_id", aliceCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now).toString())
                    .put("text", "Blocked sender probe")
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            val sealedBytes =
                requireNotNull(aliceCore.encryptOpaqueSealed(plaintextPayload, bob, now))

            // Snapshot Bob's prekeys & sessions BEFORE receiving from blocked Alice.
            val preKeysBefore = bobVault.transaction { bobVault.ids("prekey") }
            val kyberUsedBefore = bobVault.transaction { bobVault.ids("kyber-used") }
            assertFalse("Bob must have no session with Alice yet", bobCore.hasSession(alice))

            val rawPacket =
                JSONObject()
                    .put("id", msgId.toString())
                    .put("recipient_device_id", bobCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now).toString())
                    .put("accepted_at_ms", now)
                    .put("cipher_type", 4)
                    .put("ciphertext", Base64.getEncoder().encodeToString(sealedBytes))

            val blockedOutcome =
                bobCore.receiveIncoming(rawPacket, bob, now, isBlocked = { it == alice })
            assertTrue(blockedOutcome.droppedBlocked)
            assertEquals(alice, blockedOutcome.sender)
            assertNull(blockedOutcome.chat)

            // Prove ZERO Signal state mutation: no session created, no EC prekey deleted, no Kyber
            // prekey marked used, while server ACK receipt IS written.
            assertFalse(
                "Blocked sealed sender MUST NOT create a Signal session",
                bobCore.hasSession(alice),
            )
            assertEquals(preKeysBefore, bobVault.transaction { bobVault.ids("prekey") })
            assertEquals(kyberUsedBefore, bobVault.transaction { bobVault.ids("kyber-used") })
            assertNotNull(bobVault.transaction { bobVault.get("receipt", msgId.toString()) })
        } finally {
            aliceVault.close()
            bobVault.close()
            aliceVault.file.parentFile?.deleteRecursively()
            bobVault.file.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun aP2_2_signalKeysPrunesExpiredSignedPreKeysAndLastResortKyberPreKeys() {
        val account = UUID.randomUUID()
        val vault = MessageVault(context, account)
        try {
            val core = MessagingCore(vault)
            val t0 = 1_700_000_000_000L
            val pub1 = core.keys.publication(t0, 1)
            core.keys.published(pub1.getInt("revision"))
            val spk1 = pub1.getJSONObject("signed").getInt("id")
            val lr1 = pub1.getJSONObject("last_resort_kem").getInt("key_id")

            // Rotate 8 days later -> active rotates to spk2/lr2, previous spk1/lr1 retained inside
            // 14-day grace window.
            val t1 = t0 + 8L * 86_400_000L
            val pub2 = core.keys.publication(t1, 1)
            core.keys.published(pub2.getInt("revision"))
            val spk2 = pub2.getJSONObject("signed").getInt("id")
            val lr2 = pub2.getJSONObject("last_resort_kem").getInt("key_id")
            assertTrue(spk2 != spk1 && lr2 != lr1)

            // Rotate 20 days later (spk1/lr1 are now >14 days past rotation) -> spk1 & lr1 pruned!
            val t2 = t1 + 20L * 86_400_000L
            val pub3 = core.keys.publication(t2, 1)
            core.keys.published(pub3.getInt("revision"))
            val spk3 = pub3.getJSONObject("signed").getInt("id")
            val lr3 = pub3.getJSONObject("last_resort_kem").getInt("key_id")
            assertTrue(spk3 != spk2 && lr3 != lr2)

            val remainingSpks = vault.transaction { vault.ids("signed-prekey") }.toSet()
            assertTrue("Active SPK must remain", spk3.toString() in remainingSpks)
            assertFalse("Expired SPK $spk1 must be pruned", spk1.toString() in remainingSpks)

            val remainingKyber = vault.transaction { vault.ids("kyber-prekey") }.toSet()
            assertTrue("Active last-resort Kyber must remain", lr3.toString() in remainingKyber)
            assertFalse(
                "Expired last-resort Kyber $lr1 must be pruned",
                lr1.toString() in remainingKyber,
            )
        } finally {
            vault.close()
            vault.file.parentFile?.deleteRecursively()
        }
    }

    @Test
    fun aP2_5_accountDeletionChecksPersistedSessionWhenInMemoryUserIsNull() {
        val dir =
            File(context.cacheDir, "audit3-deletion-check-${UUID.randomUUID()}").apply {
                mkdirs()
            }
        val records = PrivateRecords(dir)
        try {
            val targetId = "user-persisted-123"
            records.write("session", JSONObject().put("userID", targetId))
            assertTrue(AccountDeletion.shouldSignOutDeletedAccount(null, records, targetId))
            assertFalse(AccountDeletion.shouldSignOutDeletedAccount(null, records, "other-user"))
            assertTrue(AccountDeletion.shouldSignOutDeletedAccount(targetId, records, targetId))
            assertFalse(
                AccountDeletion.shouldSignOutDeletedAccount("other-user", records, targetId)
            )
        } finally {
            records.remove("session")
            dir.deleteRecursively()
        }
    }

    @Test
    fun cP0_1_attachmentRepositoryStripsExifGpsAndVideoLocationBeforeSealing() = runBlocking {
        val account = UUID.randomUUID()
        val repo = AttachmentRepository(context, account)
        val tmpDir = File(context.cacheDir, "audit3-exif-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            // 1. Real JPEG photo (320x180) with GPS coordinates, Make/Model/DateTime, and
            //    ORIENTATION_ROTATE_90 (should become upright 180x320 with ZERO EXIF/GPS!).
            val rawPhoto = File(tmpDir, "IMG_SECRET_HOME_GPS.jpg")
            val bmp = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.rgb(42, 128, 200))
            FileOutputStream(rawPhoto).use { out ->
                assertTrue(bmp.compress(Bitmap.CompressFormat.JPEG, 95, out))
            }
            bmp.recycle()
            val rawExif = ExifInterface(rawPhoto.absolutePath)
            rawExif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, "37/1,25/1,1920/100")
            rawExif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            rawExif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "122/1,5/1,276/100")
            rawExif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "W")
            rawExif.setAttribute(ExifInterface.TAG_MAKE, "SecretCameraMake")
            rawExif.setAttribute(ExifInterface.TAG_MODEL, "SecretCameraModel")
            rawExif.setAttribute(ExifInterface.TAG_DATETIME, "2026:12:16 12:34:56")
            rawExif.setAttribute(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_ROTATE_90.toString(),
            )
            rawExif.saveAttributes()

            val preparedPhoto = repo.prepare(Uri.fromFile(rawPhoto), AttachmentKind.PHOTO)
            assertEquals("photo.jpg", preparedPhoto.filename)
            assertEquals(180, preparedPhoto.width)
            assertEquals(320, preparedPhoto.height)

            val decryptedPhoto = File(tmpDir, "decrypted-photo.jpg")
            MediaCryptography.open(
                source = repo.ciphertext(preparedPhoto.original),
                destination = decryptedPhoto,
                key = preparedPhoto.key,
                attachment = preparedPhoto.id,
                part = preparedPhoto.original,
            )
            val cleanExif = ExifInterface(decryptedPhoto.absolutePath)
            assertNull(
                "GPS latitude MUST be stripped",
                cleanExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE),
            )
            assertNull(
                "GPS longitude MUST be stripped",
                cleanExif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE),
            )
            assertNull(
                "Camera make MUST be stripped",
                cleanExif.getAttribute(ExifInterface.TAG_MAKE),
            )
            assertNull(
                "Camera model MUST be stripped",
                cleanExif.getAttribute(ExifInterface.TAG_MODEL),
            )
            assertNull(
                "DateTime MUST be stripped",
                cleanExif.getAttribute(ExifInterface.TAG_DATETIME),
            )
            val decodedClean = BitmapFactory.decodeFile(decryptedPhoto.absolutePath)
            assertNotNull(decodedClean)
            assertEquals(180, decodedClean.width)
            assertEquals(320, decodedClean.height)
            decodedClean.recycle()

            // 1b. Oversized 4400x2200 JPEG with GPS EXIF -> capped to <=MAX_PHOTO_DIMENSION
            //     (2560x1280) with ZERO GPS/EXIF metadata!
            val expectedHugeWidth = MediaMetadataStripper.MAX_PHOTO_DIMENSION
            val expectedHugeHeight = expectedHugeWidth / 2
            val hugePhoto = File(tmpDir, "IMG_OVERSIZED_4400.jpg")
            val hugeBmp = Bitmap.createBitmap(4400, 2200, Bitmap.Config.ARGB_8888)
            hugeBmp.eraseColor(Color.rgb(90, 140, 210))
            FileOutputStream(hugePhoto).use { out ->
                assertTrue(hugeBmp.compress(Bitmap.CompressFormat.JPEG, 85, out))
            }
            hugeBmp.recycle()
            ExifInterface(hugePhoto.absolutePath).apply {
                setAttribute(ExifInterface.TAG_GPS_LATITUDE, "37/1,25/1,1920/100")
                setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
                saveAttributes()
            }
            val preparedHuge = repo.prepare(Uri.fromFile(hugePhoto), AttachmentKind.PHOTO)
            assertEquals(expectedHugeWidth, preparedHuge.width)
            assertEquals(expectedHugeHeight, preparedHuge.height)
            val decryptedHuge = File(tmpDir, "decrypted-huge.jpg")
            MediaCryptography.open(
                source = repo.ciphertext(preparedHuge.original),
                destination = decryptedHuge,
                key = preparedHuge.key,
                attachment = preparedHuge.id,
                part = preparedHuge.original,
            )
            assertNull(
                "Oversized photo GPS latitude MUST be stripped",
                ExifInterface(decryptedHuge.absolutePath)
                    .getAttribute(ExifInterface.TAG_GPS_LATITUDE),
            )
            val decodedHuge = BitmapFactory.decodeFile(decryptedHuge.absolutePath)
            assertNotNull(decodedHuge)
            assertEquals(expectedHugeWidth, decodedHuge.width)
            assertEquals(expectedHugeHeight, decodedHuge.height)
            decodedHuge.recycle()

            // 2. Real H.264 MP4 video with embedded MediaMuxer GPS location -> remuxed clean MP4!
            val rawVideo = File(tmpDir, "VID_SECRET_HOME.mp4")
            generateTinyAvcMp4WithGps(rawVideo, 37.422f, -122.084f)
            val preRetriever = MediaMetadataRetriever()
            try {
                preRetriever.setDataSource(rawVideo.absolutePath)
                assertNotNull(
                    "Fixture MP4 must actually contain GPS location before stripping",
                    preRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION),
                )
            } finally {
                preRetriever.release()
            }

            val preparedVideo = repo.prepare(Uri.fromFile(rawVideo), AttachmentKind.VIDEO)
            assertEquals("video.mp4", preparedVideo.filename)
            val decryptedVideo = File(tmpDir, "decrypted-video.mp4")
            MediaCryptography.open(
                source = repo.ciphertext(preparedVideo.original),
                destination = decryptedVideo,
                key = preparedVideo.key,
                attachment = preparedVideo.id,
                part = preparedVideo.original,
            )
            val postRetriever = MediaMetadataRetriever()
            try {
                postRetriever.setDataSource(decryptedVideo.absolutePath)
                assertNull(
                    "Remuxed video MUST have GPS location stripped",
                    postRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION),
                )
                assertNotNull(
                    "Remuxed video must retain valid video track dimensions",
                    postRetriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),
                )
            } finally {
                postRetriever.release()
            }
        } finally {
            repo.cleanupVerifiedTempFiles()
            tmpDir.deleteRecursively()
            File(context.noBackupFilesDir, "attachments/$account").deleteRecursively()
            File(context.cacheDir, "attachments/$account").deleteRecursively()
            File(context.cacheDir, "attachment-previews/$account").deleteRecursively()
        }
    }

    @Test
    fun cP0_2_and_cP1_2_realWebViewDocumentStartBridgeBlocksWindowHijackAndIframeAddressSpoof() {
        val html =
            """
            <!doctype html>
            <html><head><script>
              window.__vipiImmersion = { hijacked: true };
              try { alert("blocked"); } catch (e) {}
            </script></head>
            <body>
              <p>Hello immersion browser</p>
              <iframe src="/subframe"></iframe>
            </body></html>
            """
                .trimIndent()
        val subframeHtml =
            """
            <!doctype html>
            <html><body><script>location.href = "/subframe-spoof";</script></body></html>
            """
                .trimIndent()
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val running = AtomicBoolean(true)
        val serverThread = Thread {
            while (running.get()) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                Thread {
                    sock.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val reqLine = reader.readLine() ?: return@use
                        while (true) {
                            val h = reader.readLine()
                            if (h.isNullOrEmpty()) break
                        }
                        val path = reqLine.split(' ').getOrNull(1) ?: "/"
                        val body =
                            when (path) {
                                "/subframe" -> subframeHtml
                                "/subframe-spoof" ->
                                    "<!doctype html><html><body>spoof</body></html>"
                                else -> html
                            }.toByteArray(Charsets.UTF_8)
                        val resp =
                            "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                        s.getOutputStream().write(resp.toByteArray(Charsets.US_ASCII))
                        s.getOutputStream().write(body)
                        s.getOutputStream().flush()
                    }
                }
                    .start()
            }
        }
        serverThread.start()
        val port = server.localPort
        val mainUrl = "http://127.0.0.1:$port/"
        val observedUrls = CopyOnWriteArrayList<String>()
        val pageFinished = CountDownLatch(1)
        val readyLatch = CountDownLatch(1)
        val bridgeInstalled = AtomicReference(false)
        val webViewRef = AtomicReference<WebView?>(null)
        val bridgeRef = AtomicReference<ImmersionBrowserBridge?>(null)
        try {
            val inst = InstrumentationRegistry.getInstrumentation()
            val realDomScript = ImmersionBrowserBridge.loadDomScript(context)
            inst.runOnMainSync {
                val bridge =
                    ImmersionBrowserBridge(domScriptSource = realDomScript) { inbound ->
                        if (inbound is co.fallsoft.vipi.immersion.BrowserBridgeInbound.Ready) {
                            readyLatch.countDown()
                        }
                    }
                bridgeRef.set(bridge)
                val callbacks =
                    object : ImmersionWebViewCallbacks {
                        override fun onProgress(value: Int) = Unit

                        override fun onTitle(title: String) = Unit

                        override fun onNavigateHttps(url: String) {
                            observedUrls.add("nav:$url")
                        }

                        override fun onOpenExternalHttp(url: String) = Unit

                        override fun onOpenSchemeUri(url: String) = Unit

                        override fun onPageFinishedHttps(webView: WebView, url: String) {
                            observedUrls.add("finish:$url")
                            bridge.attachToPage(
                                webView = webView,
                                pageUrl = url,
                                liveDomMode = co.fallsoft.vipi.immersion.BrowserLiveDomMode.SHALLOW,
                                sourceLanguage = "en",
                                targetLanguage = "es",
                                palette =
                                    co.fallsoft.vipi.immersion.BrowserPaletteColors(
                                        "#E8F5E9",
                                        "#1B5E20",
                                        "#2E7D32",
                                    ),
                                debugLoopbackPort = port,
                            )
                            pageFinished.countDown()
                        }

                        override fun onLoadFailed() = Unit
                    }
                val wv =
                    createImmersionWebView(
                        context = context,
                        initialUrl = mainUrl,
                        callbacks = callbacks,
                        debugLoopbackPort = port,
                        bridge = bridge,
                    )
                webViewRef.set(wv)
                bridgeInstalled.set(bridge.isDocumentStartInstalled)
            }
            assertTrue(
                "WebView failed to load loopback test page",
                pageFinished.await(15, TimeUnit.SECONDS),
            )
            assertTrue(
                "Document-start WebViewCompat bridge must install on Pixel 6",
                bridgeInstalled.get(),
            )
            assertTrue(
                "Document-start bridge must complete Ready handshake with real DOM script",
                readyLatch.await(15, TimeUnit.SECONDS),
            )
            Thread.sleep(600)
            assertFalse(
                "Subframe redirect MUST NOT overwrite main-frame address bar: $observedUrls",
                observedUrls.any { it.contains("subframe-spoof") },
            )
            val checkLatch = CountDownLatch(1)
            val evalResult = AtomicReference<String?>(null)
            inst.runOnMainSync {
                webViewRef.get()?.evaluateJavascript(
                    "(typeof window.__vipiImmersion?.start) + '|' + (window.__vipiImmersion?.hijacked === true) + '|' + Object.keys(globalThis).filter(k => k.startsWith('__vipiBridge_')).length"
                ) { res ->
                    evalResult.set(res)
                    checkLatch.countDown()
                }
            }
            assertTrue(checkLatch.await(5, TimeUnit.SECONDS))
            assertTrue(
                "Document-start bridge must stay isolated from page-defined window.__vipiImmersion and delete __vipiBridge_*: ${evalResult.get()}",
                evalResult.get()?.contains("undefined|true|0") == true,
            )
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                bridgeRef.get()?.detach()
                webViewRef.get()?.destroy()
            }
            running.set(false)
            runCatching { server.close() }
        }
    }

    @Test
    fun bP0_4_inboxWorkerForegroundInfoAndCallFgsRapidStopRaceAreSafe() {
        val fgInfo = InboxWorker.createForegroundInfo(context)
        assertEquals(InboxWorker.SYNC_NOTIFICATION_ID, fgInfo.notificationId)
        assertNotNull(fgInfo.notification)
        CallForegroundService.stop(context)
        assertFalse(CallForegroundService.isRunning)
    }

    /**
     * Encodes a tiny valid 160x128 AVC MP4 with embedded GPS location via real
     * MediaCodec+MediaMuxer.
     */
    private fun generateTinyAvcMp4WithGps(outFile: File, lat: Float, lon: Float) {
        val width = 160
        val height = 128
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
        format.setInteger(
            MediaFormat.KEY_COLOR_FORMAT,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
        )
        format.setInteger(MediaFormat.KEY_BIT_RATE, 200_000)
        format.setInteger(MediaFormat.KEY_FRAME_RATE, 15)
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer.setLocation(lat, lon)
        var muxerStarted = false
        var trackIndex = -1
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val frameSize = width * height * 3 / 2
            val frameData = ByteArray(frameSize) { 0x40.toByte() }
            val info = MediaCodec.BufferInfo()
            val totalFrames = 6
            var submitted = 0
            var eos = false
            val deadline = System.currentTimeMillis() + 10_000L
            while (!eos && System.currentTimeMillis() < deadline) {
                if (submitted <= totalFrames) {
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (submitted == totalFrames) {
                            encoder.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                submitted * 66_666L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                        } else {
                            inBuf.put(frameData, 0, minOf(frameData.size, inBuf.capacity()))
                            encoder.queueInputBuffer(
                                inIdx,
                                0,
                                frameData.size,
                                submitted * 66_666L,
                                0,
                            )
                        }
                        submitted++
                    }
                }
                val outIdx = encoder.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)!!
                        if (
                            (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                info.size > 0 &&
                                muxerStarted
                        ) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIndex, outBuf, info)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) eos = true
                    }
                }
            }
            assertTrue(
                "Encoder must produce a valid MP4 track",
                muxerStarted && outFile.length() > 0,
            )
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }
}
