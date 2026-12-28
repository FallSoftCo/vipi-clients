package co.fallsoft.vipi.media

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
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
import java.io.InputStream
import java.security.GeneralSecurityException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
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
internal class AttachmentRepository
private constructor(
    private val context: Context?,
    val account: UUID,
    private val root: File,
    private val verified: File,
    private val preview: Boolean,
    private val maxDiskCacheBytes: Long,
) {
    constructor(
        context: Context,
        account: UUID,
        preview: Boolean = false,
        maxDiskCacheBytes: Long = DEFAULT_MAX_DISK_CACHE_BYTES,
    ) : this(
        context = context,
        account = account,
        root = resolveRootDir(context.cacheDir, context.noBackupFilesDir, account, preview),
        verified = resolveVerifiedDir(context.cacheDir, account),
        preview = preview,
        maxDiskCacheBytes = maxDiskCacheBytes,
    )

    internal constructor(
        account: UUID,
        cacheDir: File,
        noBackupFilesDir: File,
        preview: Boolean = false,
        maxDiskCacheBytes: Long = DEFAULT_MAX_DISK_CACHE_BYTES,
    ) : this(
        context = null,
        account = account,
        root = resolveRootDir(cacheDir, noBackupFilesDir, account, preview),
        verified = resolveVerifiedDir(cacheDir, account),
        preview = preview,
        maxDiskCacheBytes = maxDiskCacheBytes,
    )

    companion object {
        const val DEFAULT_MAX_DISK_CACHE_BYTES = 512L * 1024L * 1024L
        const val RAW_STAGING_MAX_BYTES = 200L * 1024L * 1024L
        private const val MAX_VERIFIED_TEMP_FILES = 16
        private const val MAX_VERIFIED_TEMP_BYTES = 64L * 1024L * 1024L
        private val process = UUID.randomUUID().toString()
        private val cleaned = mutableSetOf<String>()
        private val quotaLock = Any()
        private val protectedBlobProviders = ConcurrentHashMap<UUID, () -> Set<String>>()

        internal fun registerProtectedBlobsProvider(account: UUID, provider: () -> Set<String>) {
            protectedBlobProviders[account] = provider
        }

        internal fun unregisterProtectedBlobsProvider(account: UUID) {
            protectedBlobProviders.remove(account)
        }

        internal fun protectedFilesForAccount(account: UUID): Set<String> = runCatching {
            protectedBlobProviders[account]?.invoke().orEmpty()
        }
            .getOrDefault(emptySet())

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

        internal fun isPlaintextTempFile(name: String): Boolean =
            name.endsWith(".verified") ||
                (name.startsWith("inspect-") && name.endsWith(".private")) ||
                (name.startsWith("play-") && name.endsWith(".m4a")) ||
                name.startsWith("capture-") ||
                name.startsWith("strip-") ||
                name.startsWith("raw-")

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
                        ?.filter { it.isFile && isPlaintextTempFile(it.name) }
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

        internal fun cleanupAllTransientCaches(context: Context) {
            val cache = context.applicationContext.cacheDir
            synchronized(quotaLock) {
                File(cache, "attachments").listFiles()?.forEach { entry ->
                    if (entry.isDirectory) {
                        pruneVerifiedPlaybackFiles(entry, maxFiles = 0, maxBytes = 0L)
                    } else if (entry.isFile && isPlaintextTempFile(entry.name)) {
                        entry.delete()
                    }
                }
                listOf(
                        File(cache, "attachment-previews"),
                        File(cache, "media-capture"),
                        File(cache, ShareInboxStorage.SAFE_VIEW_DIR_NAME),
                        File(cache, "call-instant-clips"),
                        File(cache, "broadcast-voice"),
                    )
                    .forEach { dir ->
                        if (dir.isDirectory) {
                            dir.listFiles()?.forEach { child -> child.deleteRecursively() }
                        }
                    }
            }
        }

        private fun resolveRootDir(
            cacheDir: File,
            noBackupFilesDir: File,
            account: UUID,
            preview: Boolean,
        ): File =
            if (preview) {
                val parent =
                    File(cacheDir, "attachment-previews/$account").apply {
                        check(isDirectory || mkdirs())
                    }
                parent
                    .listFiles()
                    ?.filter { !it.name.startsWith(process) }
                    ?.forEach { it.deleteRecursively() }
                File(parent, "$process-${UUID.randomUUID()}").apply { check(mkdir()) }
            } else {
                File(noBackupFilesDir, "attachments/$account").apply {
                    check(isDirectory || mkdirs())
                }
            }

        private fun resolveVerifiedDir(cacheDir: File, account: UUID): File =
            File(cacheDir, "attachments/$account").also { directory ->
                check(directory.isDirectory || directory.mkdirs())
                synchronized(cleaned) {
                    if (cleaned.add(directory.canonicalPath)) {
                        directory.listFiles()?.forEach { it.delete() }
                    }
                }
            }
    }

    private fun validateRawContainerBeforeRetriever(
        kind: AttachmentKind,
        rawSource: File,
        checkCancelled: () -> Unit,
    ) {
        // Pre-validate untrusted ISO BMFF containers before native MediaMetadataRetriever touches
        // them. Non-BMFF audio formats (e.g. MP3/OGG) skip BMFF parsing cleanly.
        if (kind == AttachmentKind.VIDEO || MediaContainerBounds.looksLikeIsoBmff(rawSource)) {
            MediaContainerBounds.validateIsoBmffBounds(
                file = rawSource,
                maxBytes = RAW_STAGING_MAX_BYTES,
                checkCancelled = checkCancelled,
            )
        }
    }

    fun ciphertext(part: MediaPart): File = File(root, "${part.blobId}.ciphertext")

    suspend fun prepare(
        uri: Uri,
        kind: AttachmentKind,
        displayFilename: String? = null,
        declaredMime: String? = null,
    ): AttachmentManifest =
        prepareFromStream(
            openStream = {
                val appCtx = requireNotNull(context) { "Context required to resolve Uri" }
                requireNotNull(appCtx.contentResolver.openInputStream(uri))
            },
            fallbackFilename = uri.lastPathSegment.orEmpty(),
            kind = kind,
            displayFilename = displayFilename,
            declaredMime = declaredMime,
        )

    suspend fun prepareFile(
        sourceFile: File,
        kind: AttachmentKind,
        displayFilename: String? = null,
        declaredMime: String? = null,
    ): AttachmentManifest =
        prepareFromStream(
            openStream = { sourceFile.inputStream() },
            fallbackFilename = sourceFile.name,
            kind = kind,
            displayFilename = displayFilename,
            declaredMime = declaredMime,
        )

    internal suspend fun prepareFromStream(
        openStream: () -> InputStream,
        fallbackFilename: String,
        kind: AttachmentKind,
        displayFilename: String? = null,
        declaredMime: String? = null,
    ): AttachmentManifest =
        withContext(Dispatchers.IO) {
            if (kind == AttachmentKind.FILE) {
                return@withContext prepareGenericFileFromStream(
                    openStream = openStream,
                    fallbackFilename = fallbackFilename,
                    displayFilename = displayFilename,
                    declaredMime = declaredMime,
                )
            }
            val execution = currentCoroutineContext()
            val id = UUID.randomUUID()
            val key = MediaCryptography.freshKey()
            val created = mutableListOf<File>()
            val rawSource = File.createTempFile("raw-", ".private", verified)
            val stripped = File.createTempFile("strip-", ".private", verified)
            try {
                openStream().use { input ->
                    MediaMetadataStripper.copyBoundedToTempFile(
                        input = input,
                        output = rawSource,
                        maxBytes = RAW_STAGING_MAX_BYTES,
                        checkCancelled = { execution.ensureActive() },
                    )
                }
                var width: Int? = null
                var height: Int? = null
                var duration: Long? = null
                var contentType = ""
                var image: Bitmap? = null
                val payloadToSeal: File
                if (kind == AttachmentKind.PHOTO) {
                    val photo =
                        MediaMetadataStripper.stripPhotoToCleanJpeg(
                            sourceFile = rawSource,
                            outputFile = stripped,
                            checkCancelled = { execution.ensureActive() },
                        )
                    width = photo.width
                    height = photo.height
                    contentType = photo.contentType
                    image = photo.thumbnail
                    payloadToSeal = stripped
                } else {
                    val av =
                        prepareAudioOrVideoPayload(kind, rawSource, stripped) {
                            execution.ensureActive()
                        }
                    width = av.width
                    height = av.height
                    duration = av.duration
                    contentType = av.contentType
                    image = av.thumbnail
                    payloadToSeal = av.payloadToSeal
                }
                require(payloadToSeal.length() in 1..MediaCryptography.MAX_BYTES) {
                    "Attachment exceeds maximum allowed size"
                }
                val (original, originalFile) =
                    payloadToSeal.inputStream().use { cleanInput ->
                        MediaCryptography.seal(
                            cleanInput,
                            root,
                            key,
                            id,
                            "original",
                            checkCancelled = { execution.ensureActive() },
                        )
                    }
                created += originalFile
                val thumbnail =
                    sealPhotoThumbnailIfPresent(
                        image = image,
                        key = key,
                        id = id,
                        created = created,
                        checkCancelled = { execution.ensureActive() },
                    )
                execution.ensureActive()
                enforceAccountQuotaIfNeeded(created.mapTo(HashSet()) { it.name })
                AttachmentManifest(
                        id,
                        kind,
                        key,
                        original,
                        thumbnail,
                        MediaMetadataStripper.sanitizedFilename(kind),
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
                rawSource.delete()
                stripped.delete()
            }
        }

    private fun sealPhotoThumbnailIfPresent(
        image: Bitmap?,
        key: ByteArray,
        id: UUID,
        created: MutableList<File>,
        checkCancelled: () -> Unit,
    ): MediaPart? = image?.let { bitmap ->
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
                    checkCancelled,
                )
                .also { created += it.second }
                .first
        } finally {
            bitmap.recycle()
        }
    }

    private data class PreparedAvPayload(
        val width: Int?,
        val height: Int?,
        val duration: Long,
        val contentType: String,
        val thumbnail: Bitmap?,
        val payloadToSeal: File,
    )

    private fun prepareAudioOrVideoPayload(
        kind: AttachmentKind,
        rawSource: File,
        stripped: File,
        checkCancelled: () -> Unit,
    ): PreparedAvPayload {
        validateRawContainerBeforeRetriever(kind, rawSource, checkCancelled)
        val reader = MediaMetadataRetriever()
        var rotationDegrees = 0
        var width: Int? = null
        var height: Int? = null
        var image: Bitmap? = null
        val duration: Long
        var contentType: String
        try {
            reader.setDataSource(rawSource.path)
            val parsedDuration =
                reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            require(parsedDuration != null && parsedDuration in 1..180000) {
                "Choose media shorter than three minutes"
            }
            duration = parsedDuration
            contentType =
                reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
            if (kind == AttachmentKind.VIDEO) {
                require(
                    reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) ==
                        "yes" && contentType.startsWith("video/")
                ) {
                    "Choose a supported video"
                }
                val videoMeta = extractVideoPreviewMetadata(reader)
                rotationDegrees = videoMeta.rotationDegrees
                width = videoMeta.displayWidth
                height = videoMeta.displayHeight
                image = videoMeta.previewFrame
            } else {
                require(
                    reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) ==
                        "yes" &&
                        reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) !=
                            "yes" &&
                        (contentType.startsWith("audio/") || contentType == "video/mp4")
                ) {
                    "Choose a supported voice recording"
                }
            }
        } finally {
            reader.release()
        }
        val payloadToSeal =
            if (kind == AttachmentKind.VIDEO) {
                MediaMetadataStripper.remuxVideoStripMetadata(
                    rawSource,
                    stripped,
                    rotationDegrees,
                    checkCancelled,
                )
                contentType = "video/mp4"
                stripped
            } else if (contentType in setOf("audio/mp4", "audio/mp4a-latm", "video/mp4")) {
                MediaMetadataStripper.remuxAudioStripMetadata(rawSource, stripped, checkCancelled)
                contentType = "audio/mp4"
                stripped
            } else {
                rawSource
            }
        return PreparedAvPayload(width, height, duration, contentType, image, payloadToSeal)
    }

    internal suspend fun prepareGenericFileFromStream(
        openStream: () -> InputStream,
        fallbackFilename: String,
        displayFilename: String?,
        declaredMime: String?,
    ): AttachmentManifest {
        val execution = currentCoroutineContext()
        val id = UUID.randomUUID()
        val key = MediaCryptography.freshKey()
        val rawSource = File.createTempFile("raw-", ".private", verified)
        val strippedImage = File.createTempFile("strip-", ".private", verified)
        var createdFile: File? = null
        try {
            openStream().use { input ->
                MediaMetadataStripper.copyBoundedToTempFile(
                    input = input,
                    output = rawSource,
                    maxBytes = MediaCryptography.MAX_BYTES,
                    checkCancelled = { execution.ensureActive() },
                )
            }
            var sanitizedName =
                ShareTargetCore.sanitizeFilename(
                    displayFilename ?: fallbackFilename,
                    fallback = MediaMetadataStripper.sanitizedFilename(AttachmentKind.FILE),
                )
            val header = ShareInboxStorage.readHeaderBytes(rawSource)
            val inspection = ShareTargetCore.inspectMagicBytes(header, sanitizedName, declaredMime)
            require(!inspection.rejected) { "Unsupported or unsafe file type" }
            var effectiveContentType = inspection.effectiveMime
            val payloadToSeal: File =
                if (effectiveContentType.startsWith("image/")) {
                    val stripped =
                        MediaMetadataStripper.stripImageMetadataForGenericFile(
                            sourceFile = rawSource,
                            outputFile = strippedImage,
                            effectiveMime = effectiveContentType,
                            checkCancelled = { execution.ensureActive() },
                        )
                    effectiveContentType = stripped.contentType
                    if (
                        stripped.reencodedToJpeg &&
                            !sanitizedName.lowercase(Locale.ROOT).endsWith(".jpg") &&
                            !sanitizedName.lowercase(Locale.ROOT).endsWith(".jpeg")
                    ) {
                        val dot = sanitizedName.lastIndexOf('.')
                        val stem = if (dot > 0) sanitizedName.substring(0, dot) else sanitizedName
                        sanitizedName = ShareTargetCore.sanitizeFilename("$stem.jpg")
                    }
                    strippedImage
                } else {
                    rawSource
                }
            val (original, originalFile) =
                payloadToSeal.inputStream().use { cleanInput ->
                    MediaCryptography.seal(
                        cleanInput,
                        root,
                        key,
                        id,
                        "original",
                        checkCancelled = { execution.ensureActive() },
                    )
                }
            createdFile = originalFile
            execution.ensureActive()
            enforceAccountQuotaIfNeeded(setOf(originalFile.name))
            return AttachmentManifest(
                    id = id,
                    kind = AttachmentKind.FILE,
                    key = key,
                    original = original,
                    thumbnail = null,
                    filename = sanitizedName,
                    contentType = effectiveContentType,
                    width = null,
                    height = null,
                    durationMillis = null,
                )
                .also { it.validate() }
        } catch (error: Exception) {
            createdFile?.delete()
            throw error
        } finally {
            rawSource.delete()
            strippedImage.delete()
        }
    }

    private fun enforceAccountQuotaIfNeeded(extraProtected: Set<String>) {
        if (!preview) {
            enforceDirectoryQuota(
                root,
                maxDiskCacheBytes,
                protectedFiles = extraProtected + protectedFilesForAccount(account),
            )
        }
    }

    fun newPreview(): AttachmentRepository {
        val baseCacheDir = requireNotNull(verified.parentFile?.parentFile)
        val baseNoBackup =
            if (preview) baseCacheDir else requireNotNull(root.parentFile?.parentFile)
        return if (context != null) {
            AttachmentRepository(context, account, preview = true, maxDiskCacheBytes)
        } else {
            AttachmentRepository(
                account = account,
                cacheDir = baseCacheDir,
                noBackupFilesDir = baseNoBackup,
                preview = true,
                maxDiskCacheBytes = maxDiskCacheBytes,
            )
        }
    }

    fun closePreview() {
        val baseCacheDir = requireNotNull(verified.parentFile?.parentFile)
        val parent = File(baseCacheDir, "attachment-previews/$account")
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
                        protectedFiles =
                            created.mapTo(HashSet()) { it.name } +
                                protectedFilesForAccount(account),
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
                        if (attempt == 0) {
                            delay(400)
                            continue
                        }
                        throw error
                    }
                    if (pollUploadComplete(part, api, device)) return
                    if (attempt == 0) {
                        delay(400)
                        continue
                    }
                    throw ServiceFailure(409, "media_upload_incomplete")
                }
                else -> throw ServiceFailure(404, "media_unavailable")
            }
        }
    }

    private suspend fun pollUploadComplete(
        part: MediaPart,
        api: ChatTransport,
        device: DeviceCredential,
    ): Boolean {
        val retryDelaysMs = longArrayOf(300L, 600L, 1_200L, 2_000L)
        for (pollAttempt in 0..retryDelaysMs.size) {
            try {
                val completed =
                    api.request("POST", "/v1/media/uploads/${part.blobId}/complete", null, device)
                require(
                    completed.getString("id") == part.blobId.toString() &&
                        completed.getString("state") == "ready" &&
                        completed.getLong("ciphertext_bytes") == part.ciphertextBytes &&
                        completed.getString("ciphertext_sha256") == part.ciphertextSHA256
                )
                return true
            } catch (error: ServiceFailure) {
                if (
                    pollAttempt < retryDelaysMs.size &&
                        error.status == 409 &&
                        error.code == "media_upload_incomplete"
                ) {
                    delay(retryDelaysMs[pollAttempt])
                    continue
                }
                if (error.status == 409 && error.code == "media_upload_incomplete") {
                    return false
                }
                throw error
            }
        }
        return false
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
                pruneVerifiedPlaybackFiles(verified)
                val target = File(verified, "${manifest.id}.${part.role}.verified")
                MediaCryptography.open(
                        source,
                        target,
                        manifest.key,
                        manifest.id,
                        part,
                    ) {
                        execution.ensureActive()
                    }
                    .also {
                        pruneVerifiedPlaybackFiles(verified, protectedName = it.name)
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
            suspendRunCatching { source.setLastModified(System.currentTimeMillis()) }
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
                    protectedFiles = setOf(downloaded.name) + protectedFilesForAccount(account),
                )
            }
        }
        return consume(downloaded)
    }

    private data class VideoPreviewMetadata(
        val rotationDegrees: Int,
        val displayWidth: Int,
        val displayHeight: Int,
        val previewFrame: Bitmap,
    )

    private fun extractVideoPreviewMetadata(reader: MediaMetadataRetriever): VideoPreviewMetadata {
        val parsedWidth =
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
        val parsedHeight =
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
        require(
            parsedWidth != null &&
                parsedHeight != null &&
                parsedWidth in 1..16384 &&
                parsedHeight in 1..16384
        )
        val rotationDegrees =
            reader
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
        val (displayW, displayH) =
            MediaMetadataStripper.displayDimensions(parsedWidth, parsedHeight, rotationDegrees)
        val ratio = minOf(1.0, 256.0 / displayW, 256.0 / displayH)
        val frame =
            reader.getScaledFrameAtTime(
                0,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                maxOf(1, (displayW * ratio).toInt()),
                maxOf(1, (displayH * ratio).toInt()),
            )
        require(frame != null) { "Video preview is unavailable" }
        return VideoPreviewMetadata(
            rotationDegrees = rotationDegrees,
            displayWidth = displayW,
            displayHeight = displayH,
            previewFrame = frame,
        )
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
