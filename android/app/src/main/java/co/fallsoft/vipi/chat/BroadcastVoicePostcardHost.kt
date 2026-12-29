package co.fallsoft.vipi.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.broadcasts.BroadcastDeckCard
import co.fallsoft.vipi.broadcasts.BroadcastDeckResult
import co.fallsoft.vipi.broadcasts.BroadcastGraphemes
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastsLocalStore
import co.fallsoft.vipi.broadcasts.ParticipantBroadcastHooks
import co.fallsoft.vipi.broadcasts.VoicePostcardRecorderHooks
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.MediaCryptography
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.MicCapture
import co.fallsoft.vipi.transport.CallAudioArbitration
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared real-media host for recording, SHA-256 encrypting, uploading, and playing voice postcards.
 */
internal class BroadcastVoiceMediaHost(
    val playingBroadcastId: String?,
    val hooks: VoicePostcardRecorderHooks,
    val togglePlayback: (String, BroadcastDeckResult) -> Unit,
)

/**
 * Cohesive controller backing Voice Postcard recording, E2EE upload, remote download+decrypt, and
 * AudioFocus-aware playback across Floor `+1` and Chat Horizon dialogs.
 */
internal class BroadcastVoicePostcardController(
    private val appContext: Context,
    private val scope: CoroutineScope,
) {
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val cacheDir = File(appContext.cacheDir, "broadcast-voice")
    private val playbackRequestGen = AtomicLong(0L)

    var micCapture: MicCapture? = null
    var meterJob: Job? = null
    var downloadJob: Job? = null
    var recordedFile by mutableStateOf<File?>(null)
    var elapsedMs by mutableLongStateOf(0L)
    var waveform by mutableStateOf<List<Int>>(emptyList())
    var isRecording by mutableStateOf(false)
    var isPublishing by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    var mediaPlayer: MediaPlayer? = null
    var focusRequest: AudioFocusRequest? = null
    var playingId by mutableStateOf<String?>(null)
    var publishSuccessCount by mutableIntStateOf(0)

    fun dispose() {
        releasePlayer()
        discardClip()
    }

    fun releasePlayer() {
        playbackRequestGen.incrementAndGet()
        downloadJob?.cancel()
        downloadJob = null
        mediaPlayer?.let { player ->
            runCatching { player.stop() }
            runCatching { player.release() }
        }
        mediaPlayer = null
        focusRequest?.let { req -> runCatching { audioManager?.abandonAudioFocusRequest(req) } }
        focusRequest = null
        playingId = null
    }

    fun discardClip() {
        meterJob?.cancel()
        meterJob = null
        micCapture?.finish(keep = false)
        micCapture = null
        recordedFile?.delete()
        recordedFile = null
        isRecording = false
        elapsedMs = 0L
        waveform = emptyList()
        errorMessage = null
    }

    fun stopRecording() {
        meterJob?.cancel()
        meterJob = null
        val mic = micCapture
        micCapture = null
        isRecording = false
        val file = mic?.finish(keep = true)
        if (file != null && file.isFile && file.length() > 0L) {
            recordedFile?.delete()
            recordedFile = file
            val peaks = mic.consumeRecordedWaveform()
            if (peaks.isNotEmpty()) {
                waveform = peaks.take(32).map { (it * 90f + 10f).toInt().coerceIn(10, 100) }
            }
        } else {
            file?.delete()
            errorMessage = "Recording too short — try again"
        }
    }

    fun beginMicCapture(chat: ChatSession?) {
        val mic = MicCapture(appContext, chat?.profile?.id ?: UUID(0L, 0L))
        try {
            val startMono = SystemClock.elapsedRealtime()
            mic.start(
                onLimit = { scope.launch { stopRecording() } },
                onFailure = {
                    scope.launch {
                        discardClip()
                        errorMessage = "Microphone interrupted"
                    }
                },
            )
            micCapture = mic
            isRecording = true
            errorMessage = null
            startMeteringLoop(mic, startMono)
        } catch (err: Exception) {
            mic.finish(keep = false)
            errorMessage = err.message ?: "Unable to start mic"
        }
    }

    private fun startMeteringLoop(mic: MicCapture, startMono: Long) {
        val bins = ArrayList<Int>(32)
        meterJob = scope.launch {
            while (true) {
                val bar = (mic.amplitude() * 90f + 10f).toInt().coerceIn(10, 100)
                if (bins.size >= 32) bins.removeAt(0)
                bins += bar
                waveform = bins.toList()
                elapsedMs = (SystemClock.elapsedRealtime() - startMono).coerceAtLeast(0L)
                if (elapsedMs >= 60_000L) {
                    stopRecording()
                    break
                }
                delay(60L)
            }
        }
    }

    fun publishRecording(
        chat: ChatSession?,
        store: BroadcastsLocalStore?,
        selfId: String,
        selfName: String,
        onPublishedSuccess: () -> Unit,
    ) {
        val file = recordedFile
        if (store == null) {
            errorMessage = "Broadcasts unavailable"
            return
        }
        if (file == null || !file.isFile || isPublishing) return
        val remotePeersExist = hasRemoteCirclePeers(chat)
        val api = chat?.sessionApi
        val device = chat?.eventDevice()
        val transport = chat?.sessionMediaTransport
        if (remotePeersExist && (api == null || device == null || transport == null)) {
            errorMessage = "Connect before publishing a voice postcard"
            return
        }
        isPublishing = true
        errorMessage = null
        val durMs = elapsedMs.coerceIn(1_000L, 60_000L)
        val samples = waveform.ifEmpty { listOf(24, 48, 64, 42) }
        scope.launch {
            try {
                val content =
                    encryptUploadAndBuildContent(
                        chat = chat,
                        file = file,
                        durMs = durMs,
                        samples = samples,
                        api = api,
                        device = device,
                        transport = transport,
                        requireRemoteUpload = remotePeersExist,
                    )
                val receipt =
                    CircleBroadcastPublisher.publish(chat, store, selfId, selfName, content)
                if ((remotePeersExist && receipt == null) || !store.lastSyncError.isNullOrBlank()) {
                    errorMessage = store.lastSyncError ?: "Couldn't publish voice postcard"
                } else {
                    discardClip()
                    publishSuccessCount += 1
                    onPublishedSuccess()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                errorMessage = err.message ?: "Upload failed"
            } finally {
                isPublishing = false
            }
        }
    }

    internal suspend fun encryptUploadAndBuildContent(
        chat: ChatSession?,
        file: File,
        durMs: Long,
        samples: List<Int>,
        api: co.fallsoft.vipi.transport.ChatTransport?,
        device: co.fallsoft.vipi.transport.DeviceCredential?,
        transport: co.fallsoft.vipi.transport.CiphertextTransport?,
        requireRemoteUpload: Boolean = hasRemoteCirclePeers(chat),
    ): BroadcastInnerContent.VoicePostcard {
        val mustUpload = requireRemoteUpload || hasRemoteCirclePeers(chat)
        if (mustUpload && (api == null || device == null || transport == null)) {
            throw IllegalStateException("Connect before publishing a voice postcard")
        }
        val accountId = chat?.profile?.id ?: UUID(0L, 0L)
        val prepared =
            withContext(Dispatchers.IO) {
                val repo = AttachmentRepository(appContext, accountId)
                cacheDir.mkdirs()
                val manifest = repo.prepareFile(file, AttachmentKind.VOICE)
                try {
                    if (api != null && device != null && transport != null) {
                        repo.ensureUploaded(manifest, api, transport, device)
                    } else if (mustUpload) {
                        throw IllegalStateException("Connect before publishing a voice postcard")
                    }
                    file.copyTo(File(cacheDir, "${manifest.original.blobId}.m4a"), overwrite = true)
                    manifest
                } finally {
                    repo.discard(manifest)
                }
            }
        return BroadcastInnerContent.VoicePostcard(
            mediaBlobId = prepared.original.blobId.toString(),
            mediaSha256 = prepared.original.ciphertextSHA256,
            mimeType = "audio/mp4",
            durationMs = durMs,
            waveformSamples = samples,
            transcriptHint = null,
            mediaKeyB64 = Base64.getEncoder().encodeToString(prepared.key),
            mediaAttachmentId = prepared.id.toString(),
            mediaPlaintextBytes = prepared.original.plaintextBytes,
        )
    }

    fun togglePlayback(cardId: String, deck: BroadcastDeckResult, chat: ChatSession?) {
        if (playingId == cardId) {
            releasePlayer()
            return
        }
        releasePlayer()
        val reqGen = playbackRequestGen.get()
        val postcard =
            deck.cards
                .filterIsInstance<BroadcastDeckCard.VoicePostcardCard>()
                .firstOrNull { it.cardId == cardId }
                ?.postcard ?: return
        val localFile = File(cacheDir, "${postcard.mediaBlobId}.m4a")
        if (localFile.isFile) {
            startLocalPlayback(cardId, localFile, reqGen)
        } else {
            downloadDecryptAndPlay(cardId, postcard, localFile, chat, reqGen)
        }
    }

    private fun downloadDecryptAndPlay(
        cardId: String,
        postcard: BroadcastInnerContent.VoicePostcard,
        localFile: File,
        chat: ChatSession?,
        reqGen: Long,
    ) {
        val keyB64 = postcard.mediaKeyB64
        val attachmentId = postcard.mediaAttachmentId
        val plaintextBytes = postcard.mediaPlaintextBytes
        if (keyB64.isNullOrBlank() || attachmentId.isNullOrBlank() || plaintextBytes == null) {
            errorMessage = "Voice postcard audio isn't available yet"
            return
        }
        val device = chat?.eventDevice()
        val transport = chat?.sessionMediaTransport
        if (device == null || transport == null) {
            errorMessage = "Connect to play this voice postcard"
            return
        }
        playingId = cardId
        downloadJob = scope.launch {
            val tempCipher = File(cacheDir, "${postcard.mediaBlobId}.ciphertext.tmp")
            try {
                withContext(Dispatchers.IO) {
                    cacheDir.mkdirs()
                    val part =
                        MediaPart(
                            blobId = UUID.fromString(postcard.mediaBlobId),
                            role = "original",
                            plaintextBytes = plaintextBytes,
                            ciphertextBytes = plaintextBytes + 28L,
                            ciphertextSHA256 = postcard.mediaSha256,
                        )
                    transport.download(part, tempCipher, device)
                    MediaCryptography.open(
                        source = tempCipher,
                        destination = localFile,
                        key = Base64.getDecoder().decode(keyB64),
                        attachment = UUID.fromString(attachmentId),
                        part = part,
                    )
                }
                startLocalPlayback(cardId, localFile, reqGen)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                if (playbackRequestGen.get() == reqGen) {
                    errorMessage = err.message ?: "Unable to play voice postcard"
                    releasePlayer()
                }
            } finally {
                tempCipher.delete()
            }
        }
    }

    private fun startLocalPlayback(cardId: String, localFile: File, expectedGen: Long) {
        if (playbackRequestGen.get() != expectedGen) return
        if (!localFile.isFile) {
            errorMessage = "Voice postcard audio unavailable"
            releasePlayer()
            return
        }
        CallAudioArbitration.stopAllTts()
        val attrs =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        val req =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { change ->
                    if (
                        change == AudioManager.AUDIOFOCUS_LOSS ||
                            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    ) {
                        releasePlayer()
                    }
                }
                .build()
        val granted =
            audioManager?.requestAudioFocus(req) ?: AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (granted != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            errorMessage = "Audio focus unavailable"
            releasePlayer()
            return
        }
        focusRequest = req
        try {
            mediaPlayer =
                MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(localFile.absolutePath)
                    setOnPreparedListener { player ->
                        if (playbackRequestGen.get() == expectedGen) {
                            runCatching { player.start() }
                                .onFailure { err ->
                                    errorMessage = err.message ?: "Unable to play voice postcard"
                                    releasePlayer()
                                }
                        } else {
                            releasePlayer()
                        }
                    }
                    setOnCompletionListener { releasePlayer() }
                    setOnErrorListener { _, _, _ ->
                        errorMessage = "Unable to play voice postcard"
                        releasePlayer()
                        true
                    }
                    prepareAsync()
                }
            playingId = cardId
        } catch (err: Exception) {
            errorMessage = err.message ?: "Unable to play voice postcard"
            releasePlayer()
        }
    }

    private fun hasRemoteCirclePeers(chat: ChatSession?): Boolean =
        chat != null &&
            chat.acceptedPeers.any { peer ->
                peer != chat.profile?.id &&
                    peer !in chat.blockedPeers &&
                    peer !in chat.peersNeedingRecovery
            }
}

/**
 * Shared composable controller backing Voice Postcard recording/playback across both Floor `+1`
 * ([co.fallsoft.vipi.broadcasts.Floor1BroadcastsScreen]) and participant-scoped Broadcast dialogs
 * inside 1:1 / Group Chat Horizon headers.
 */
@Composable
internal fun rememberBroadcastVoicePostcardController(
    context: Context,
    chat: ChatSession?,
    store: BroadcastsLocalStore?,
    selfId: String,
    selfName: String,
    scope: CoroutineScope,
    onPublishedSuccess: () -> Unit = {},
): BroadcastVoiceMediaHost {
    val appContext = remember(context) { context.applicationContext }
    val controller =
        remember(appContext, scope) { BroadcastVoicePostcardController(appContext, scope) }
    val latestChat by rememberUpdatedState(chat)
    val latestOnPublishedSuccess by rememberUpdatedState(onPublishedSuccess)
    DisposableEffect(controller) { onDispose { controller.dispose() } }

    val micPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) controller.beginMicCapture(latestChat)
            else controller.errorMessage = "Microphone permission required"
        }

    return BroadcastVoiceMediaHost(
        playingBroadcastId = controller.playingId,
        hooks =
            VoicePostcardRecorderHooks(
                isRecording = controller.isRecording,
                isPublishing = controller.isPublishing,
                elapsedMs = controller.elapsedMs,
                waveformSamples = controller.waveform,
                hasRecordedClip = controller.recordedFile != null,
                errorMessage = controller.errorMessage,
                publishSuccessCount = controller.publishSuccessCount,
                onStartRecording = {
                    controller.releasePlayer()
                    controller.discardClip()
                    val granted =
                        ContextCompat.checkSelfPermission(
                            appContext,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                    if (granted) controller.beginMicCapture(latestChat)
                    else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onStopRecording = controller::stopRecording,
                onDiscardRecording = controller::discardClip,
                onPublishRecording = {
                    controller.publishRecording(
                        chat = chat,
                        store = store,
                        selfId = selfId,
                        selfName = selfName,
                        onPublishedSuccess = latestOnPublishedSuccess,
                    )
                },
                onClearError = { controller.errorMessage = null },
            ),
        togglePlayback = { cardId, deck -> controller.togglePlayback(cardId, deck, chat) },
    )
}

@Composable
internal fun rememberParticipantBroadcastHooks(
    context: Context,
    chat: ChatSession,
    selfId: String,
    selfName: String,
    scope: CoroutineScope,
): ParticipantBroadcastHooks {
    val store = BroadcastsLocalStore.activeInstanceOrNull()
    val voiceMedia =
        rememberBroadcastVoicePostcardController(
            context = context,
            chat = chat,
            store = store,
            selfId = selfId,
            selfName = selfName,
            scope = scope,
        )
    return ParticipantBroadcastHooks(
        store = store,
        onSyncIncoming = {
            store?.let { CircleBroadcastPublisher.syncIncoming(chat, it, force = true) }
        },
        onPublish = { content ->
            store?.let {
                CircleBroadcastPublisher.publish(
                    chat = chat,
                    store = it,
                    selfId = selfId,
                    selfName = selfName,
                    content = content,
                )
            }
        },
        onSendPrivateDmReply = { broadcastId, replyText ->
            dispatchBroadcastPrivateDmReply(
                chat = chat,
                store = store,
                broadcastId = broadcastId,
                replyText = replyText,
            )
        },
        voiceRecorderHooks = voiceMedia.hooks,
        playingVoiceBroadcastId = voiceMedia.playingBroadcastId,
        onToggleVoicePlayback = voiceMedia.togglePlayback,
    )
}

internal fun dispatchBroadcastPrivateDmReply(
    chat: ChatSession?,
    store: BroadcastsLocalStore?,
    broadcastId: String,
    replyText: String,
    onOpenDirectReply: ((UUID) -> Unit)? = null,
) {
    if (store == null) return
    store.routePrivateDmReply(broadcastId, replyText) { peerId, stub ->
        val peerUuid = resolveBroadcastReplyPeerUuid(peerId, chat) ?: return@routePrivateDmReply
        val cleanReply = stub.replyText.trim()
        if (cleanReply.isNotEmpty() && chat != null) {
            val features = buildBroadcastReplyFeatures(stub, peerUuid)
            if (features != null) {
                chat.sendWithFeatures(cleanReply, peerUuid, features)
            } else {
                chat.send(cleanReply, peerUuid)
            }
            chat.requestSynchronize()
            store.markDmReplyStubDispatched(stub.broadcastId)
        }
        onOpenDirectReply?.invoke(peerUuid)
    }
}

/**
 * Builds cross-platform structured quote metadata matching iOS
 * `CircleBroadcastPublisher.dispatchPrivateDmReply` (`ChatFeatures.Reply` with `kind = "text"`).
 */
internal fun buildBroadcastReplyFeatures(
    stub: co.fallsoft.vipi.broadcasts.BroadcastDmReplyStub,
    peerUuid: UUID,
): ChatFeatures? {
    val rawExcerpt = stub.previewSnippet.trim().replace('\n', ' ')
    val excerpt =
        ChatFeatures.snippet(BroadcastGraphemes.truncate(rawExcerpt.ifEmpty { "Broadcast" }, 120))
    if (excerpt.isBlank()) return null
    val broadcastUuid = runCatching {
        UUID.fromString(stub.broadcastId)
    }
        .getOrElse { UUID.randomUUID() }
    return ChatFeatures(
        reply =
            MessageQuote(
                message = broadcastUuid,
                sender = peerUuid,
                kind = "text",
                excerpt = excerpt,
            )
    )
}

internal fun resolveBroadcastReplyPeerUuid(rawPeer: String, chat: ChatSession?): UUID? {
    val trimmed = rawPeer.trim().removePrefix("@")
    val directUuid =
        try {
            UUID.fromString(trimmed)
        } catch (_: IllegalArgumentException) {
            null
        }
    if (directUuid != null) return directUuid
    return chat
        ?.contacts
        ?.values
        ?.firstOrNull {
            it.username.equals(trimmed, ignoreCase = true) ||
                it.displayName.equals(trimmed, ignoreCase = true)
        }
        ?.id
}
