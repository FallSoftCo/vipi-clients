package co.fallsoft.vipi.media

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.system.Os
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class StagedShareItem(
    val relativePath: String?,
    val descriptor: ShareItemDescriptor,
    val spoofedExtension: Boolean,
    val rejectedReason: String?,
)

internal data class StagedShareRecord(
    val id: String,
    val createdAtMs: Long,
    val items: List<StagedShareItem>,
    val truncatedCount: Int,
    val rejectedCount: Int,
    val shortcutTargetId: String? = null,
) {
    fun acceptedDescriptors(): List<ShareItemDescriptor> =
        items.filter { it.rejectedReason == null }.map { it.descriptor }

    fun toJson(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("created_at_ms", createdAtMs)
            .put("truncated_count", truncatedCount)
            .put("rejected_count", rejectedCount)
            .put("shortcut_target_id", shortcutTargetId)
            .put(
                "items",
                JSONArray().also { arr ->
                    items.forEach { item ->
                        arr.put(
                            JSONObject()
                                .put("relative_path", item.relativePath)
                                .put("kind", item.descriptor.kind.wireName)
                                .put("mime_type", item.descriptor.mimeType)
                                .put("filename", item.descriptor.filename)
                                .put("size_bytes", item.descriptor.sizeBytes)
                                .put("duration_ms", item.descriptor.durationMs)
                                .put("text_or_url", item.descriptor.textOrUrl)
                                .put("spoofed_extension", item.spoofedExtension)
                                .put("rejected_reason", item.rejectedReason)
                        )
                    }
                },
            )

    companion object {
        fun fromJson(obj: JSONObject): StagedShareRecord {
            val arr = obj.getJSONArray("items")
            val parsedItems =
                (0 until arr.length()).map { idx ->
                    val entry = arr.getJSONObject(idx)
                    val kind =
                        SharePayloadKind.fromWireName(entry.getString("kind"))
                            ?: SharePayloadKind.FILE
                    StagedShareItem(
                        relativePath = entry.optString("relative_path").takeIf { it.isNotEmpty() },
                        descriptor =
                            ShareItemDescriptor(
                                kind = kind,
                                mimeType = entry.optString("mime_type", "application/octet-stream"),
                                filename = entry.optString("filename", "attachment.bin"),
                                sizeBytes = entry.optLong("size_bytes", 0L),
                                durationMs =
                                    if (entry.has("duration_ms") && !entry.isNull("duration_ms"))
                                        entry.getLong("duration_ms")
                                    else null,
                                textOrUrl =
                                    entry.optString("text_or_url").takeIf { it.isNotEmpty() },
                            ),
                        spoofedExtension = entry.optBoolean("spoofed_extension", false),
                        rejectedReason =
                            entry.optString("rejected_reason").takeIf { it.isNotEmpty() },
                    )
                }
            return StagedShareRecord(
                id = obj.getString("id"),
                createdAtMs = obj.getLong("created_at_ms"),
                items = parsedItems,
                truncatedCount = obj.optInt("truncated_count", 0),
                rejectedCount = obj.optInt("rejected_count", 0),
                shortcutTargetId = obj.optString("shortcut_target_id").takeIf { it.isNotEmpty() },
            )
        }
    }
}

/**
 * Private staged-share inbox under `noBackupFilesDir/share-inbox/<share-id>/`. Copies incoming
 * `content://` streams immediately while temporary read grants are live, enforcing streaming byte
 * caps, magic-byte inspection, filename sanitization, 24h TTL sweeps, and atomic erasure.
 */
internal object ShareInboxStorage {
    private const val INBOX_DIR_NAME = "share-inbox"
    private const val MANIFEST_NAME = "manifest.json"
    private const val TARGETS_NAME = "share-targets.json"
    internal const val SAFE_VIEW_DIR_NAME = "shared-file-view"
    private const val MAX_SAFE_VIEW_SLOTS = 8
    private const val EXTRA_DIRECT_SHARE_TARGET_ID = "co.fallsoft.vipi.extra.DIRECT_SHARE_TARGET_ID"
    private val SHARE_ID_PATTERN = Regex("^[a-f0-9-]{36}$")
    private val targetsWriteLock = Any()

    fun hasStreamUris(intent: Intent): Boolean = extractStreamUris(intent).isNotEmpty()

    fun inboxDir(noBackupFilesDir: File): File = File(noBackupFilesDir, INBOX_DIR_NAME)

    fun exportTrustedTargets(noBackupFilesDir: File, targets: List<ShareTargetEntry>) {
        if (targets.isEmpty()) {
            clearTrustedTargets(noBackupFilesDir)
            return
        }
        val deduplicated =
            targets
                .filter { it.id.isNotBlank() && it.displayName.isNotBlank() }
                .distinctBy { it.id }
                .sortedWith(compareByDescending<ShareTargetEntry> { it.isMe })
        if (deduplicated.isEmpty()) {
            clearTrustedTargets(noBackupFilesDir)
            return
        }
        saveTrustedTargets(noBackupFilesDir, deduplicated)
    }

    fun clearTrustedTargets(noBackupFilesDir: File) {
        synchronized(targetsWriteLock) {
            val base = inboxDir(noBackupFilesDir)
            val file = File(base, TARGETS_NAME)
            if (file.exists()) file.delete()
            val legacyTemp = File(base, "$TARGETS_NAME.tmp")
            if (legacyTemp.exists()) legacyTemp.delete()
            base.listFiles()?.forEach { child ->
                if (
                    child.isFile &&
                        child.name.startsWith("$TARGETS_NAME.") &&
                        child.name.endsWith(".tmp")
                ) {
                    child.delete()
                }
            }
        }
    }

    fun saveTrustedTargets(noBackupFilesDir: File, targets: List<ShareTargetEntry>) {
        val arr = JSONArray()
        targets.forEach { target ->
            arr.put(
                JSONObject()
                    .put("id", target.id)
                    .put("display_name", target.displayName)
                    .put("handle", target.handle)
                    .put("is_group", target.isGroup)
                    .put("is_me", target.isMe)
            )
        }
        val payloadBytes =
            JSONObject()
                .put("version", 1)
                .put("targets", arr)
                .toString()
                .toByteArray(Charsets.UTF_8)
        synchronized(targetsWriteLock) {
            val base = inboxDir(noBackupFilesDir)
            ensurePrivateDir(base)
            val temp = File(base, "$TARGETS_NAME.${UUID.randomUUID()}.tmp")
            val outFile = File(base, TARGETS_NAME)
            var renamed = false
            try {
                FileOutputStream(temp).use { out ->
                    out.write(payloadBytes)
                    out.fd.sync()
                }
                chmodPrivate(temp)
                renamed = temp.renameTo(outFile)
                check(renamed) { "Failed to persist share targets" }
            } finally {
                if (!renamed && temp.exists()) {
                    temp.delete()
                }
            }
        }
    }

    fun loadTrustedTargets(noBackupFilesDir: File): List<ShareTargetEntry> =
        synchronized(targetsWriteLock) {
            val file = File(inboxDir(noBackupFilesDir), TARGETS_NAME)
            if (!file.isFile) return emptyList()
            try {
                val arr =
                    JSONObject(file.readText(Charsets.UTF_8)).optJSONArray("targets")
                        ?: return emptyList()
                (0 until arr.length()).mapNotNull { idx ->
                    val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val id =
                        obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val name =
                        obj.optString("display_name").takeIf { it.isNotBlank() }
                            ?: return@mapNotNull null
                    ShareTargetEntry(
                        id = id,
                        displayName = name,
                        handle = obj.optString("handle").takeIf { it.isNotBlank() },
                        isGroup = obj.optBoolean("is_group", false),
                        isMe = obj.optBoolean("is_me", false),
                    )
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

    fun readHeaderBytes(
        file: File,
        maxBytes: Int = ShareTargetPolicy.MAX_MAGIC_HEADER_BYTES,
    ): ByteArray {
        val out = ByteArray(maxBytes)
        var readTotal = 0
        FileInputStream(file).use { input ->
            while (readTotal < maxBytes) {
                val n = input.read(out, readTotal, maxBytes - readTotal)
                if (n <= 0) break
                readTotal += n
            }
        }
        return out.copyOf(readTotal)
    }

    fun stageIntentStreams(
        context: Context,
        intent: Intent,
        nowMs: Long = System.currentTimeMillis(),
    ): StagedShareRecord {
        sweepExpired(context.noBackupFilesDir, nowMs)
        val shortcutId =
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID)
                } else {
                    null
                })
                ?.takeIf { it.isNotBlank() }
                ?: intent.getStringExtra(EXTRA_DIRECT_SHARE_TARGET_ID)?.takeIf { it.isNotBlank() }
        val uris = extractStreamUris(intent)
        val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        val declaredMime = intent.type
        val shareId = UUID.randomUUID().toString().lowercase(Locale.ROOT)
        val rootDir = File(inboxDir(context.noBackupFilesDir), shareId)
        ensurePrivateDir(rootDir)

        val staged = mutableListOf<StagedShareItem>()
        var truncatedCount = 0
        var rejectedCount = 0

        if (!sharedText.isNullOrBlank() && uris.isEmpty()) {
            val kind = ShareTargetCore.classifyTextOrUrl(sharedText)
            staged +=
                StagedShareItem(
                    relativePath = null,
                    descriptor =
                        ShareItemDescriptor(
                            kind = kind,
                            mimeType =
                                if (kind == SharePayloadKind.TEXT) "text/plain"
                                else "text/uri-list",
                            filename =
                                if (kind == SharePayloadKind.TEXT) "shared.txt" else "link.url",
                            sizeBytes = sharedText.toByteArray(Charsets.UTF_8).size.toLong(),
                            textOrUrl = sharedText.trim(),
                        ),
                    spoofedExtension = false,
                    rejectedReason = null,
                )
        } else {
            val captionHint = sharedText?.trim()?.takeIf { it.isNotEmpty() }
            var captionAttached = false
            val capped = uris.take(ShareTargetPolicy.MAX_ITEMS)
            truncatedCount = (uris.size - capped.size).coerceAtLeast(0)
            capped.forEachIndexed { index, uri ->
                val rawResult =
                    stageSingleStream(
                        resolver = context.contentResolver,
                        shareDir = rootDir,
                        index = index,
                        uri = uri,
                        fallbackMime = declaredMime,
                    )
                val result =
                    if (
                        !captionAttached &&
                            captionHint != null &&
                            rawResult.rejectedReason == null &&
                            rawResult.descriptor.textOrUrl == null
                    ) {
                        captionAttached = true
                        rawResult.copy(
                            descriptor = rawResult.descriptor.copy(textOrUrl = captionHint)
                        )
                    } else {
                        rawResult
                    }
                if (result.rejectedReason != null) rejectedCount++
                staged += result
            }
        }

        val record =
            StagedShareRecord(
                id = shareId,
                createdAtMs = nowMs,
                items = staged,
                truncatedCount = truncatedCount,
                rejectedCount = rejectedCount,
                shortcutTargetId = shortcutId,
            )
        writeManifestAtomic(rootDir, record)
        return record
    }

    internal fun stageRawStreamForTest(
        noBackupFilesDir: File,
        input: InputStream,
        declaredFilename: String,
        declaredMime: String? = null,
        durationMs: Long? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): StagedShareRecord {
        sweepExpired(noBackupFilesDir, nowMs)
        val shareId = UUID.randomUUID().toString().lowercase(Locale.ROOT)
        val rootDir = File(inboxDir(noBackupFilesDir), shareId)
        ensurePrivateDir(rootDir)
        val item =
            stageStreamBytes(
                shareDir = rootDir,
                index = 0,
                input = input,
                declaredFilename = declaredFilename,
                declaredMime = declaredMime,
                durationMs = durationMs,
            )
        val record =
            StagedShareRecord(
                id = shareId,
                createdAtMs = nowMs,
                items = listOf(item),
                truncatedCount = 0,
                rejectedCount = if (item.rejectedReason != null) 1 else 0,
            )
        writeManifestAtomic(rootDir, record)
        return record
    }

    private fun stageSingleStream(
        resolver: ContentResolver,
        shareDir: File,
        index: Int,
        uri: Uri,
        fallbackMime: String?,
    ): StagedShareItem {
        val rawName = queryDisplayName(resolver, uri) ?: uri.lastPathSegment.orEmpty()
        val mime = resolver.getType(uri) ?: fallbackMime
        val input =
            try {
                resolver.openInputStream(uri)
            } catch (_: SecurityException) {
                return rejectedItem(rawName, "unreadable_stream")
            }
        if (input == null) return rejectedItem(rawName, "unreadable_stream")
        return input.use { stream ->
            stageStreamBytes(
                shareDir = shareDir,
                index = index,
                input = stream,
                declaredFilename = rawName,
                declaredMime = mime,
                durationMs = null,
            )
        }
    }

    internal fun stageStreamBytes(
        shareDir: File,
        index: Int,
        input: InputStream,
        declaredFilename: String,
        declaredMime: String?,
        durationMs: Long?,
    ): StagedShareItem {
        val sanitized = ShareTargetCore.sanitizeFilename(declaredFilename)
        val relative = "item-$index.bin"
        val target = File(shareDir, relative)
        val total =
            try {
                copyStreamBounded(input, target, ShareTargetPolicy.MAX_FILE_BYTES)
            } catch (_: IllegalArgumentException) {
                target.delete()
                return rejectedItem(sanitized, "file_too_large")
            }
        val header = readHeaderBytes(target)
        val inspection = ShareTargetCore.inspectMagicBytes(header, sanitized, declaredMime)
        if (inspection.rejected) {
            target.delete()
            return StagedShareItem(
                relativePath = null,
                descriptor =
                    ShareItemDescriptor(
                        kind = SharePayloadKind.FILE,
                        mimeType = inspection.effectiveMime,
                        filename = sanitized,
                        sizeBytes = total,
                    ),
                spoofedExtension = inspection.spoofedExtension,
                rejectedReason = "unsafe_file_type",
            )
        }
        val kind = classifyPayloadKind(sanitized, inspection.effectiveMime)
        val resolvedDurationMs =
            durationMs
                ?: if (kind == SharePayloadKind.AUDIO) extractAudioDurationMs(target) else null
        return StagedShareItem(
            relativePath = relative,
            descriptor =
                ShareItemDescriptor(
                    kind = kind,
                    mimeType = inspection.effectiveMime,
                    filename = sanitized,
                    sizeBytes = total,
                    durationMs = resolvedDurationMs,
                ),
            spoofedExtension = inspection.spoofedExtension,
            rejectedReason = null,
        )
    }

    private const val MAX_ZERO_READ_STREAK = 64

    private fun copyStreamBounded(input: InputStream, target: File, maxBytes: Long): Long {
        var total = 0L
        var zeroReadStreak = 0
        val buffer = ByteArray(ShareTargetPolicy.CHUNK_BYTES)
        target.createNewFile()
        chmodPrivate(target)
        FileOutputStream(target).use { output ->
            var n = input.read(buffer)
            while (n >= 0) {
                if (n == 0) {
                    zeroReadStreak++
                    require(zeroReadStreak <= MAX_ZERO_READ_STREAK) { "stalled_stream" }
                } else {
                    zeroReadStreak = 0
                    require(n.toLong() <= maxBytes - total) { "file_too_large" }
                    output.write(buffer, 0, n)
                    total += n
                }
                n = input.read(buffer)
            }
            output.fd.sync()
        }
        require(total > 0L) { "empty_file" }
        return total
    }

    private fun classifyPayloadKind(filename: String, mime: String): SharePayloadKind {
        val lowerName = filename.lowercase(Locale.ROOT)
        return when {
            lowerName.endsWith(".vipihistory") -> SharePayloadKind.HISTORY_BACKUP
            lowerName.endsWith(".vipiavatarpack") -> SharePayloadKind.AVATAR_PACK
            mime.startsWith("image/") -> SharePayloadKind.IMAGE
            mime.startsWith("video/") -> SharePayloadKind.VIDEO
            mime.startsWith("audio/") -> SharePayloadKind.AUDIO
            else -> SharePayloadKind.FILE
        }
    }

    private fun extractStreamUris(intent: Intent): List<Uri> {
        val uris = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> extractSingleStreamUri(intent)?.let(uris::add)
            Intent.ACTION_SEND_MULTIPLE -> extractMultipleStreamUris(intent).forEach(uris::add)
        }
        val clip: ClipData? = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let(uris::add)
            }
        }
        return uris.toList()
    }

    @Suppress("DEPRECATION")
    private fun extractSingleStreamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    @Suppress("DEPRECATION")
    private fun extractMultipleStreamUris(intent: Intent): List<Uri> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return uri.lastPathSegment
        return try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: SecurityException) {
            null
        }
    }

    private fun rejectedItem(filename: String, reason: String): StagedShareItem =
        StagedShareItem(
            relativePath = null,
            descriptor =
                ShareItemDescriptor(
                    kind = SharePayloadKind.FILE,
                    mimeType = "application/octet-stream",
                    filename = ShareTargetCore.sanitizeFilename(filename),
                    sizeBytes = 0L,
                ),
            spoofedExtension = false,
            rejectedReason = reason,
        )

    private fun writeManifestAtomic(shareDir: File, record: StagedShareRecord) {
        val temp = File(shareDir, "$MANIFEST_NAME.tmp")
        val target = File(shareDir, MANIFEST_NAME)
        FileOutputStream(temp).use { out ->
            out.write(record.toJson().toString().toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        chmodPrivate(temp)
        check(temp.renameTo(target)) { "Failed to persist share manifest" }
    }

    private fun extractAudioDurationMs(file: File): Long? {
        if (MediaContainerBounds.looksLikeIsoBmff(file)) {
            try {
                MediaContainerBounds.validateIsoBmffBounds(
                    file = file,
                    maxBytes = ShareTargetPolicy.MAX_FILE_BYTES,
                )
            } catch (_: Exception) {
                return null
            }
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun resolveStagedFile(noBackupFilesDir: File, shareId: String, relativePath: String?): File? {
        if (!SHARE_ID_PATTERN.matches(shareId) || relativePath.isNullOrBlank()) return null
        val shareDir = File(inboxDir(noBackupFilesDir), shareId)
        val candidate = File(shareDir, relativePath)
        return try {
            val baseCanonical = shareDir.canonicalFile
            val candidateCanonical = candidate.canonicalFile
            if (candidateCanonical.parentFile == baseCanonical && candidateCanonical.isFile) {
                candidateCanonical
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun loadStagedShare(noBackupFilesDir: File, shareId: String): StagedShareRecord? {
        if (!SHARE_ID_PATTERN.matches(shareId)) return null
        val manifestFile = File(File(inboxDir(noBackupFilesDir), shareId), MANIFEST_NAME)
        if (!manifestFile.isFile) return null
        return try {
            StagedShareRecord.fromJson(JSONObject(manifestFile.readText(Charsets.UTF_8)))
        } catch (_: Exception) {
            null
        }
    }

    fun deleteStagedShare(noBackupFilesDir: File, shareId: String) {
        if (!SHARE_ID_PATTERN.matches(shareId)) return
        val dir = File(inboxDir(noBackupFilesDir), shareId)
        if (dir.exists()) dir.deleteRecursively()
    }

    fun sweepExpired(
        noBackupFilesDir: File,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val base = inboxDir(noBackupFilesDir)
        if (!base.isDirectory) return 0
        var removed = 0
        base.listFiles()?.forEach { child ->
            if (!child.isDirectory) {
                synchronized(targetsWriteLock) {
                    if (child.name != TARGETS_NAME && child.exists()) {
                        child.delete()
                    }
                }
                return@forEach
            }
            val manifest = File(child, MANIFEST_NAME)
            val createdMs =
                if (manifest.isFile) {
                    try {
                        JSONObject(manifest.readText(Charsets.UTF_8)).optLong("created_at_ms", 0L)
                    } catch (_: Exception) {
                        0L
                    }
                } else {
                    child.lastModified()
                }
            if (createdMs <= 0L || ShareTargetCore.isStagedShareExpired(createdMs, nowMs)) {
                if (child.deleteRecursively()) removed++
            }
        }
        return removed
    }

    fun wipeAll(context: Context) {
        wipeAll(context.noBackupFilesDir)
    }

    fun wipeAll(noBackupFilesDir: File) {
        synchronized(targetsWriteLock) {
            val base = inboxDir(noBackupFilesDir)
            if (base.exists()) base.deleteRecursively()
        }
    }

    /**
     * Copies a verified decrypted file into `cacheDir/shared-file-view/<manifest-id>/<sanitized>`
     * (covered by `@xml/media_capture_paths`, never exposing `noBackupFilesDir`), re-verifying
     * magic bytes and executable extensions before external viewer handoff.
     */
    fun stageDecryptedFileForView(
        cacheDir: File,
        decryptedFile: File,
        manifest: AttachmentManifest,
    ): File {
        require(decryptedFile.isFile) { "Missing decrypted attachment" }
        val sanitizedName = ShareTargetCore.sanitizeFilename(manifest.filename)
        require(!ShareTargetCore.isExecutableExtension(sanitizedName)) {
            "Refusing to open executable attachment"
        }
        val header = readHeaderBytes(decryptedFile)
        val inspection =
            ShareTargetCore.inspectMagicBytes(header, sanitizedName, manifest.contentType)
        require(!inspection.rejected) { "Refusing to open unsafe attachment" }

        val viewRoot = File(cacheDir, SAFE_VIEW_DIR_NAME)
        ensurePrivateDir(viewRoot)
        pruneSafeViewSlots(viewRoot, keepSlotName = manifest.id.toString())

        val slotDir = File(viewRoot, manifest.id.toString())
        ensurePrivateDir(slotDir)
        val target = File(slotDir, sanitizedName)
        if (decryptedFile.canonicalPath != target.canonicalPath) {
            target.setWritable(true, true)
            decryptedFile.inputStream().use { input ->
                copyStreamBounded(input, target, ShareTargetPolicy.MAX_FILE_BYTES)
            }
        }
        target.setWritable(false, true)
        return target
    }

    private fun pruneSafeViewSlots(viewRoot: File, keepSlotName: String) {
        val slots =
            viewRoot
                .listFiles()
                ?.filter { it.name != keepSlotName }
                ?.sortedBy { it.lastModified() }
                .orEmpty()
        val excess = (slots.size - (MAX_SAFE_VIEW_SLOTS - 1)).coerceAtLeast(0)
        for (i in 0 until excess) {
            slots[i].deleteRecursively()
        }
    }

    /** Hands a decrypted generic file strictly to an external OS viewer (never auto-executed). */
    fun buildSafeViewIntent(
        context: Context,
        decryptedFile: File,
        manifest: AttachmentManifest,
    ): Intent {
        val safeFile = stageDecryptedFileForView(context.cacheDir, decryptedFile, manifest)
        val inspection =
            ShareTargetCore.inspectMagicBytes(
                readHeaderBytes(safeFile),
                safeFile.name,
                manifest.contentType,
            )
        require(!inspection.rejected) { "Refusing to open unsafe attachment" }
        val uri =
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.captures",
                safeFile,
            )
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, inspection.effectiveMime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun ensurePrivateDir(dir: File) {
        check(dir.isDirectory || dir.mkdirs()) { "Unable to create share staging directory" }
        applyPosixMode(dir.path, 448)
    }

    private fun chmodPrivate(file: File) {
        applyPosixMode(file.path, 384)
    }

    private fun applyPosixMode(path: String, mode: Int): Boolean =
        try {
            Os.chmod(path, mode)
            true
        } catch (_: Exception) {
            false
        }
}
