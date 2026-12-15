package co.fallsoft.vipi.media

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.CiphertextTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/*
 * AttachmentRepository — account-scoped encrypted media staging, upload, download, and playback cache.
 *
 * Ownership: Prepares photo/video/voice attachments into AES-GCM encrypted blobs under app-private
 * storage, uploads/downloads ciphertext via CiphertextTransport, and verifies digests before open.
 * Threading/persistence: Performs file/crypto/network I/O on Dispatchers.IO; callers commit
 * prepared manifests into the encrypted draft journal before any network upload begins.
 * Security/failure invariants: Plaintext media is never written to shared storage; downloaded
 * blobs verify authenticated ciphertext and SHA-256 digests before producing short-lived playback files.
 */
internal class AttachmentRepository(
    private val context: Context,
    val account: UUID,
    private val preview: Boolean = false,
    private val maxDiskCacheBytes: Long = DEFAULT_MAX_DISK_CACHE_BYTES,
) {
    companion object {
        const val DEFAULT_MAX_DISK_CACHE_BYTES = 512L * 1024L * 1024L
        private const val MAX_VERIFIED_TEMP_FILES = 16
        private const val MAX_VERIFIED_TEMP_BYTES = 64L * 1024L * 1024L
        private val process = UUID.randomUUID().toString()
        private val cleaned = mutableSetOf<String>()
        private val quotaLock = Any()

        internal fun enforceDirectoryQuota(
            directory: File,
            maxBytes: Long,
            protectedFiles: Set<String> = emptySet(),
            nameFilter: (String) -> Boolean = { it.endsWith(".ciphertext") },
        ) {
            if (maxBytes <= 0L || !directory.isDirectory) return
            synchronized(quotaLock) {
                val files =
                    directory
                        .listFiles()
                        ?.filter { it.isFile && nameFilter(it.name) }
                        ?.sortedBy { it.lastModified() } ?: return
                var total = files.sumOf { it.length() }
                if (total <= maxBytes) return
                for (candidate in files) {
                    if (total <= maxBytes) break
                    if (candidate.name in protectedFiles) continue
                    val len = candidate.length()
                    if (candidate.delete()) {
                        total -= len
                    }
                }
            }
        }

        internal fun pruneVerifiedPlaybackFiles(
            directory: File,
            protectedName: String? = null,
            maxFiles: Int = MAX_VERIFIED_TEMP_FILES,
            maxBytes: Long = MAX_VERIFIED_TEMP_BYTES,
        ) {
            if (!directory.isDirectory) return
            synchronized(quotaLock) {
                val tempFiles =
                    directory
                        .listFiles()
                        ?.filter {
                            it.isFile &&
                                it.name.startsWith("play-") &&
                                it.name.endsWith(".verified")
                        }
                        ?.sortedBy { it.lastModified() } ?: return
                var count = tempFiles.size
                var totalBytes = tempFiles.sumOf { it.length() }
                for (candidate in tempFiles) {
                    if (count <= maxFiles && totalBytes <= maxBytes) break
                    if (candidate.name == protectedName) continue
                    val len = candidate.length()
                    if (candidate.delete()) {
                        count--
                        totalBytes -= len
                    }
                }
            }
        }
    }

    private val root =
        if (preview) {
            val parent =
                File(context.cacheDir, "attachment-previews/$account").apply {
                    check(isDirectory || mkdirs())
                }
            parent
                .listFiles()
                ?.filter { !it.name.startsWith(process) }
                ?.forEach { it.deleteRecursively() }
            File(parent, "$process-${UUID.randomUUID()}").apply { check(mkdir()) }
        } else
            File(context.noBackupFilesDir, "attachments/$account").apply {
                check(isDirectory || mkdirs())
            }
    private val verified =
        File(context.cacheDir, "attachments/$account").also { directory ->
            check(directory.isDirectory || directory.mkdirs())
            synchronized(cleaned) {
                if (cleaned.add(directory.canonicalPath))
                    directory.listFiles()?.forEach { it.delete() }
            }
        }

    fun ciphertext(part: MediaPart): File = File(root, "${part.blobId}.ciphertext")

    private fun filename(uri: Uri, fallback: String): String =
        runCatching {
                context.contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
            }
            .getOrNull()
            ?.filter { it.code >= 32 && it !in "/\\" }
            ?.trim()
            ?.take(255)
            ?.takeIf { it.isNotBlank() } ?: fallback

    suspend fun prepare(uri: Uri, kind: AttachmentKind): AttachmentManifest =
        withContext(Dispatchers.IO) {
            require(kind in setOf(AttachmentKind.PHOTO, AttachmentKind.VIDEO, AttachmentKind.VOICE))
            val execution = currentCoroutineContext()
            val id = UUID.randomUUID()
            val key = MediaCryptography.freshKey()
            val created = mutableListOf<File>()
            val clear = File.createTempFile("inspect-", ".private", verified)
            try {
                val (original, originalFile) =
                    requireNotNull(context.contentResolver.openInputStream(uri)).use {
                        MediaCryptography.seal(
                            it,
                            root,
                            key,
                            id,
                            "original",
                            checkCancelled = { execution.ensureActive() },
                        )
                    }
                created += originalFile
                // Inspect the exact authenticated original, not a second provider read.
                MediaCryptography.open(originalFile, clear, key, id, original) {
                    execution.ensureActive()
                }
                var width: Int? = null
                var height: Int? = null
                var duration: Long? = null
                var contentType = ""
                var image: Bitmap? = null
                if (kind == AttachmentKind.PHOTO) {
                    image =
                        ImageDecoder.decodeBitmap(ImageDecoder.createSource(clear)) {
                            decoder,
                            info,
                            _ ->
                            checkPhotoDimensions(info.size.width, info.size.height)
                            width = info.size.width
                            height = info.size.height
                            contentType = info.mimeType
                            require(contentType.startsWith("image/")) { "Choose a supported photo" }
                            val ratio =
                                minOf(1.0, 256.0 / info.size.width, 256.0 / info.size.height)
                            decoder.setTargetSize(
                                maxOf(1, (info.size.width * ratio).toInt()),
                                maxOf(1, (info.size.height * ratio).toInt()),
                            )
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                } else {
                    val reader = MediaMetadataRetriever()
                    try {
                        reader.setDataSource(clear.path)
                        val parsedDuration =
                            reader
                                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                ?.toLongOrNull()
                        require(parsedDuration != null && parsedDuration in 1..180000) {
                            "Choose media shorter than three minutes"
                        }
                        duration = parsedDuration
                        contentType =
                            reader
                                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                                .orEmpty()
                        if (kind == AttachmentKind.VIDEO) {
                            require(
                                reader.extractMetadata(
                                    MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
                                ) == "yes" && contentType.startsWith("video/")
                            ) {
                                "Choose a supported video"
                            }
                            val parsedWidth =
                                reader
                                    .extractMetadata(
                                        MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
                                    )
                                    ?.toIntOrNull()
                            val parsedHeight =
                                reader
                                    .extractMetadata(
                                        MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
                                    )
                                    ?.toIntOrNull()
                            require(
                                parsedWidth != null &&
                                    parsedHeight != null &&
                                    parsedWidth in 1..16384 &&
                                    parsedHeight in 1..16384
                            )
                            width = parsedWidth
                            height = parsedHeight
                            val ratio = minOf(1.0, 256.0 / parsedWidth, 256.0 / parsedHeight)
                            image =
                                reader.getScaledFrameAtTime(
                                    0,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    maxOf(1, (parsedWidth * ratio).toInt()),
                                    maxOf(1, (parsedHeight * ratio).toInt()),
                                )
                            require(image != null) { "Video preview is unavailable" }
                        } else {
                            require(
                                reader.extractMetadata(
                                    MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
                                ) == "yes" &&
                                    reader.extractMetadata(
                                        MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
                                    ) != "yes" &&
                                    (contentType.startsWith("audio/") || contentType == "video/mp4")
                            ) {
                                "Choose a supported voice recording"
                            }
                        }
                    } finally {
                        reader.release()
                    }
                }
                val thumbnail = image?.let { bitmap ->
                    try {
                        val bytes =
                            ByteArrayOutputStream().use { output ->
                                require(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output))
                                output.toByteArray()
                            }
                        MediaCryptography.seal(
                                ByteArrayInputStream(bytes),
                                root,
                                key,
                                id,
                                "thumbnail",
                                512 * 1024,
                            ) {
                                execution.ensureActive()
                            }
                            .also { created += it.second }
                            .first
                    } finally {
                        bitmap.recycle()
                    }
                }
                execution.ensureActive()
                if (!preview) {
                    enforceDirectoryQuota(
                        root,
                        maxDiskCacheBytes,
                        protectedFiles = created.mapTo(HashSet()) { it.name },
                    )
                }
                AttachmentManifest(
                        id,
                        kind,
                        key,
                        original,
                        thumbnail,
                        filename(
                            uri,
                            if (kind == AttachmentKind.PHOTO) "Photo"
                            else if (kind == AttachmentKind.VIDEO) "Video" else "Voice message.m4a",
                        ),
                        contentType,
                        width,
                        height,
                        duration,
                    )
                    .also { it.validate() }
            } catch (error: Exception) {
                created.forEach(File::delete)
                throw error
            } finally {
                clear.delete()
            }
        }

    fun newPreview() = AttachmentRepository(context, account, preview = true)

    fun closePreview() {
        val parent = File(context.cacheDir, "attachment-previews/$account")
        check(root.parentFile == parent && root.name.startsWith("$process-"))
        root.deleteRecursively()
    }

    /** Copies only sealed preview bytes. The durable journal commit transfers ownership. */
    suspend fun adopt(
        preview: AttachmentRepository,
        manifest: AttachmentManifest,
        enqueue: suspend (() -> Unit) -> Unit,
    ) {
        require(account == preview.account)
        val created = mutableListOf<File>()
        var committed = false
        try {
            withContext(Dispatchers.IO) {
                for (part in listOfNotNull(manifest.original, manifest.thumbnail)) {
                    val target = ciphertext(part)
                    check(!target.exists())
                    val temporary = File.createTempFile("adopt-", ".partial", root)
                    try {
                        preview.ciphertext(part).inputStream().use { input ->
                            java.io.FileOutputStream(temporary).use { output ->
                                input.copyTo(output)
                                output.fd.sync()
                            }
                        }
                        check(temporary.length() == part.ciphertextBytes)
                        MediaCryptography.publish(temporary, target)
                        created += target
                    } finally {
                        temporary.delete()
                    }
                }
            }
            enqueue { committed = true }
            if (committed && !this.preview) {
                withContext(Dispatchers.IO) {
                    enforceDirectoryQuota(
                        root,
                        maxDiskCacheBytes,
                        protectedFiles = created.mapTo(HashSet()) { it.name },
                    )
                }
            }
        } finally {
            if (!committed) created.forEach(File::delete)
        }
    }

    fun discard(manifest: AttachmentManifest) {
        listOfNotNull(manifest.original, manifest.thumbnail).forEach { ciphertext(it).delete() }
    }

    fun discardCached(manifest: AttachmentManifest) {
        discard(manifest)
        val prefix = "${manifest.id}."
        verified.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }
    }

    fun cleanupVerifiedTempFiles() {
        pruneVerifiedPlaybackFiles(verified, protectedName = null, maxFiles = 0, maxBytes = 0L)
    }

    suspend fun openLocal(manifest: AttachmentManifest): File =
        withContext(Dispatchers.IO) {
            val execution = currentCoroutineContext()
            pruneVerifiedPlaybackFiles(verified)
            val output = File.createTempFile("play-", ".verified", verified)
            try {
                MediaCryptography.open(
                        ciphertext(manifest.original),
                        output,
                        manifest.key,
                        manifest.id,
                        manifest.original,
                    ) {
                        execution.ensureActive()
                    }
                    .also {
                        pruneVerifiedPlaybackFiles(verified, protectedName = it.name)
                    }
            } catch (failure: Exception) {
                output.delete()
                throw failure
            }
        }

    suspend fun localPhotoThumbnail(manifest: AttachmentManifest): Bitmap? =
        withContext(Dispatchers.IO) {
            val part = manifest.thumbnail ?: return@withContext null
            val file = ciphertext(part)
            if (!file.isFile) return@withContext null
            decodeThumbnailFile(file, manifest)
        }

    suspend fun localPhotoPreview(
        manifest: AttachmentManifest,
        maxDimension: Int = 1536,
    ): Bitmap? =
        withContext(Dispatchers.IO) {
            if (manifest.kind != AttachmentKind.PHOTO) return@withContext null
            val file = ciphertext(manifest.original)
            if (!file.isFile || file.length() != manifest.original.ciphertextBytes) {
                return@withContext null
            }
            val execution = currentCoroutineContext()
            MediaCryptography.readOriginal(
                file,
                verified,
                manifest,
                { execution.ensureActive() },
            ) { fd ->
                decodePhotoDescriptor(fd, manifest.original.plaintextBytes, maxDimension)
            }
        }

    private fun decodePhotoDescriptor(
        fd: ParcelFileDescriptor,
        length: Long,
        maxDimension: Int,
    ): Bitmap {
        val source = ImageDecoder.createSource {
            Os.lseek(fd.fileDescriptor, 0L, OsConstants.SEEK_SET)
            AssetFileDescriptor(fd.dup(), 0L, length)
        }
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val size = info.size
            require(info.mimeType.startsWith("image/"))
            checkPhotoDimensions(size.width, size.height)
            val scale = minOf(1.0, maxDimension.toDouble() / maxOf(size.width, size.height))
            decoder.setTargetSize(
                maxOf(1, (size.width * scale).toInt()),
                maxOf(1, (size.height * scale).toInt()),
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    suspend fun fetchPhotoThumbnail(
        manifest: AttachmentManifest,
        bytes: CiphertextTransport,
        device: DeviceCredential,
    ): Bitmap? {
        manifest.validate()
        val part = manifest.thumbnail ?: return null
        return withObtainedCiphertext(part, bytes, device) { source ->
            withContext(Dispatchers.IO) { decodeThumbnailFile(source, manifest) }
        }
    }

    /**
     * Enforces thumbnail-first lazy media download in large rooms (`> 25` members): fetches only
     * the compact encrypted thumbnail when [requireThumbnailFirst] is true, deferring full-size
     * ciphertext downloads until an explicit user tap.
     */
    suspend fun prefetchForConversation(
        manifest: AttachmentManifest,
        requireThumbnailFirst: Boolean,
        bytes: CiphertextTransport,
        device: DeviceCredential,
    ): Bitmap? {
        manifest.validate()
        if (requireThumbnailFirst) {
            return if (manifest.thumbnail != null) fetchPhotoThumbnail(manifest, bytes, device)
            else null
        }
        return if (manifest.kind == AttachmentKind.PHOTO && manifest.thumbnail != null) {
            fetchPhotoThumbnail(manifest, bytes, device)
        } else {
            open(manifest, thumbnail = false, bytes = bytes, device = device)
            null
        }
    }

    private suspend fun decodeThumbnailFile(
        file: File,
        manifest: AttachmentManifest,
    ): Bitmap {
        val execution = currentCoroutineContext()
        val jpeg = MediaCryptography.thumbnailBytes(file, manifest) { execution.ensureActive() }
        return try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(jpeg))) {
                decoder,
                info,
                _ ->
                require(info.size.width in 1..256 && info.size.height in 1..256)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } finally {
            jpeg.fill(0)
        }
    }

    suspend fun ensureUploaded(
        manifest: AttachmentManifest,
        api: ChatTransport,
        bytes: CiphertextTransport,
        device: DeviceCredential,
    ) {
        manifest.validate()
        for (part in listOfNotNull(manifest.original, manifest.thumbnail)) {
            ensurePartUploaded(part, api, bytes, device)
        }
    }

    private suspend fun ensurePartUploaded(
        part: MediaPart,
        api: ChatTransport,
        bytes: CiphertextTransport,
        device: DeviceCredential,
    ) {
        val body =
            JSONObject()
                .put("id", part.blobId)
                .put("ciphertext_bytes", part.ciphertextBytes)
                .put("ciphertext_sha256", part.ciphertextSHA256)
        for (attempt in 0..1) {
            val response = api.request("POST", "/v1/media/uploads", body, device)
            require(
                response.getString("id") == part.blobId.toString() &&
                    response.getLong("ciphertext_bytes") == part.ciphertextBytes &&
                    response.getString("ciphertext_sha256") == part.ciphertextSHA256
            )
            when (response.getString("state")) {
                "ready" -> return
                "uploading" -> {
                    val uploadUrl = response.optString("upload_url", "")
                    if (uploadUrl.isEmpty()) {
                        bytes.upload(part, ciphertext(part), device)
                        return
                    }
                    try {
                        bytes.uploadDirect(
                            part,
                            ciphertext(part),
                            uploadUrl,
                            response.optString("upload_method", "PUT"),
                        )
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: ServiceFailure) {
                        if (
                            attempt == 0 &&
                                (error.status == 403 || error.status == 429 || error.status >= 500)
                        ) {
                            val waitMs =
                                error.retryAfterMs?.let {
                                    (it + Random.nextLong(0L, 500L)).coerceAtMost(30_000L)
                                }
                            if (waitMs != null && waitMs > 0L) delay(waitMs)
                            continue
                        }
                        throw error
                    } catch (error: IOException) {
                        if (attempt == 0) continue
                        throw error
                    }
                    try {
                        val completed =
                            api.request(
                                "POST",
                                "/v1/media/uploads/${part.blobId}/complete",
                                null,
                                device,
                            )
                        require(
                            completed.getString("id") == part.blobId.toString() &&
                                completed.getString("state") == "ready" &&
                                completed.getLong("ciphertext_bytes") == part.ciphertextBytes &&
                                completed.getString("ciphertext_sha256") == part.ciphertextSHA256
                        )
                        return
                    } catch (error: ServiceFailure) {
                        if (
                            attempt == 0 &&
                                error.status == 409 &&
                                error.code == "media_upload_incomplete"
                        ) {
                            delay(250)
                            continue
                        }
                        throw error
                    }
                }
                else -> throw ServiceFailure(404, "media_unavailable")
            }
        }
    }

    suspend fun open(
        manifest: AttachmentManifest,
        thumbnail: Boolean,
        bytes: CiphertextTransport,
        device: DeviceCredential,
    ): File {
        manifest.validate()
        val part = if (thumbnail) requireNotNull(manifest.thumbnail) else manifest.original
        return withObtainedCiphertext(part, bytes, device) { source ->
            withContext(Dispatchers.IO) {
                val execution = currentCoroutineContext()
                MediaCryptography.open(
                    source,
                    File(verified, "${manifest.id}.${part.role}.verified"),
                    manifest.key,
                    manifest.id,
                    part,
                ) {
                    execution.ensureActive()
                }
            }
        }
    }

    suspend fun viewPhoto(
        manifest: AttachmentManifest,
        bytes: CiphertextTransport,
        device: DeviceCredential,
    ): Bitmap {
        manifest.validate()
        require(manifest.kind == AttachmentKind.PHOTO)
        return withObtainedCiphertext(manifest.original, bytes, device) { source ->
            withContext(Dispatchers.IO) {
                val execution = currentCoroutineContext()
                MediaCryptography.readOriginal(
                    source,
                    verified,
                    manifest,
                    { execution.ensureActive() },
                ) { fd ->
                    decodePhotoDescriptor(fd, manifest.original.plaintextBytes, maxDimension = 2048)
                }
            }
        }
    }

    private suspend fun <T> withObtainedCiphertext(
        part: MediaPart,
        bytes: CiphertextTransport,
        device: DeviceCredential,
        consume: suspend (File) -> T,
    ): T {
        val source = ciphertext(part)
        val cachedHit =
            withContext(Dispatchers.IO) {
                source.isFile && source.length() == part.ciphertextBytes
            }
        if (cachedHit) {
            runCatching { source.setLastModified(System.currentTimeMillis()) }
            try {
                // MediaCryptography verifies GCM tag + SHA-256 in one streaming pass — avoiding a
                // redundant full-blob SHA-256 pre-read before decryption.
                return consume(source)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (
                    error !is IllegalArgumentException &&
                        error !is GeneralSecurityException &&
                        error !is IOException
                ) {
                    throw error
                }
                withContext(Dispatchers.IO) { source.delete() }
            }
        }
        val downloaded = bytes.download(part, source, device)
        if (!preview) {
            withContext(Dispatchers.IO) {
                enforceDirectoryQuota(
                    root,
                    maxDiskCacheBytes,
                    protectedFiles = setOf(downloaded.name),
                )
            }
        }
        return consume(downloaded)
    }

    suspend fun cancelUnsent(
        manifest: AttachmentManifest,
        api: ChatTransport,
        device: DeviceCredential,
    ) {
        manifest.validate()
        for (part in listOfNotNull(manifest.original, manifest.thumbnail)) {
            require(
                api.request("DELETE", "/v1/media/uploads/${part.blobId}", device = device)
                    .getBoolean("cancelled")
            )
        }
    }
}
