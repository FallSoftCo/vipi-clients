package co.fallsoft.vipi.notifications

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Typeface
import android.system.Os
import androidx.core.app.Person
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.text.BreakIterator
import java.util.Locale
import java.util.UUID

/**
 * Circular avatar icon loader, deterministic warm Vipi monogram renderer, no-backup offline avatar
 * thumbnail cache, and Android 11+ conversation shortcut publisher.
 *
 * Strictly zero dependencies on `app/` or `chat/` so notification delivery stays cleanly layered
 * and offline-capable during background FCM / WorkManager wakes.
 */
internal object NotificationAvatarIcons {
    const val AVATAR_SIZE_PX = 96
    const val SHORTCUT_CATEGORY_SHARE = "co.fallsoft.vipi.category.SHARE_TARGET"
    const val SHORTCUT_ID_PREFIX = "share-target-"
    const val EXTRA_DIRECT_SHARE_TARGET_ID = "co.fallsoft.vipi.extra.DIRECT_SHARE_TARGET_ID"
    private const val AVATAR_CACHE_DIR = "notification-avatars"
    private const val MAX_AVATAR_FILE_BYTES = 16 * 1024
    private const val MAX_AVATAR_DIMENSION_PX = 4096
    private const val MAX_AVATAR_PIXELS = 16_777_216L
    private const val MAX_AVATAR_CACHE_FILES = 128
    private const val MAX_MEMORY_CACHE_BYTES = 1_572_864 // 1.5 MiB (~42 circular 96x96 bitmaps)
    private const val NOTIFICATION_SHORTCUT_RANK = 100
    private val SAFE_KEY_PATTERN = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val BIDI_AND_CONTROL_PATTERN =
        Regex("[\\p{Cc}\\u061C\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]+")

    /** Warm terracotta, indigo, sage, and ochre palette seeded deterministically per peer/group. */
    internal val WARM_MONOGRAM_PALETTE_ARGB: IntArray =
        intArrayOf(
            0xFFC46A4A.toInt(),
            0xFF4F5D8A.toInt(),
            0xFF5D7B65.toInt(),
            0xFFB8863B.toInt(),
        )

    private val memoryCacheLock = Any()
    private val bitmapCache = LinkedHashMap<String, Bitmap>(32, 0.75f, true)
    private var bitmapCacheBytes = 0L
    private var clearEpoch = 0L
    private val shortcutIconHasPhoto = HashMap<String, Boolean>()
    private val diskCacheLock = Any()

    fun shortcutIdFor(targetId: String): String = "$SHORTCUT_ID_PREFIX$targetId"

    fun targetIdFromShortcutId(shortcutId: String?): String? {
        val raw = shortcutId?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return if (raw.startsWith(SHORTCUT_ID_PREFIX)) {
            raw.removePrefix(SHORTCUT_ID_PREFIX).takeIf { it.isNotBlank() }
        } else {
            raw
        }
    }

    internal fun isSafeAvatarKey(key: String): Boolean = SAFE_KEY_PATTERN.matches(key)

    internal fun monogramPaletteSlot(seed: String): Int {
        val bytes = seed.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8)
        var hash = 0x811C9DC5.toInt()
        for (b in bytes) {
            hash = hash xor (b.toInt() and 0xFF)
            hash *= 0x01000193
        }
        return (hash and 0x7FFF_FFFF) % WARM_MONOGRAM_PALETTE_ARGB.size
    }

    internal fun monogramColorArgb(seed: String): Int =
        WARM_MONOGRAM_PALETTE_ARGB[monogramPaletteSlot(seed)]

    internal fun monogramInitials(name: String): String {
        val cleaned = name.replace(BIDI_AND_CONTROL_PATTERN, " ").trim()
        if (cleaned.isEmpty()) return "V"
        val words = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return "V"
        val first = firstGrapheme(words.first())
        val raw =
            if (words.size == 1) {
                first
            } else {
                first + firstGrapheme(words.last())
            }
        return raw.uppercase(Locale.ROOT).ifBlank { "V" }
    }

    private fun firstGrapheme(value: String): String {
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(value)
        iterator.first()
        val end = iterator.next()
        return if (end == BreakIterator.DONE) "" else value.substring(0, end)
    }

    /**
     * Central privacy gate controlling whether sender avatar, sender key, and conversation
     * `shortcutId` may be attached to a notification. Strictly false for message requests, hidden
     * previews, locked states (`allowReply = false`), and missing conversation keys.
     */
    internal fun shouldAttachConversationIdentity(
        allowReply: Boolean,
        isMessageRequest: Boolean = false,
        previewsVisible: Boolean = true,
        conversationKey: String? = null,
    ): Boolean =
        allowReply && !isMessageRequest && previewsVisible && !conversationKey.isNullOrBlank()

    internal fun resolveShortcutTargetId(
        peer: UUID?,
        groupId: UUID?,
        allowReply: Boolean,
        isMessageRequest: Boolean = false,
        previewsVisible: Boolean = true,
    ): String? {
        val candidate = (peer ?: groupId)?.toString()
        return if (
            shouldAttachConversationIdentity(
                allowReply = allowReply,
                isMessageRequest = isMessageRequest,
                previewsVisible = previewsVisible,
                conversationKey = candidate,
            )
        ) {
            candidate
        } else {
            null
        }
    }

    internal fun cacheDir(noBackupFilesDir: File): File = File(noBackupFilesDir, AVATAR_CACHE_DIR)

    internal fun resolveSafeCacheFile(noBackupFilesDir: File, key: String): File? {
        if (!isSafeAvatarKey(key)) return null
        val canonicalBase =
            runCatching { noBackupFilesDir.canonicalFile }.getOrNull() ?: return null
        val dir = cacheDir(noBackupFilesDir)
        if (Files.isSymbolicLink(dir.toPath())) return null
        val canonicalDir = runCatching { dir.canonicalFile }.getOrNull() ?: return null
        if (canonicalDir.parentFile != canonicalBase) return null
        val candidate = File(canonicalDir, "$key.jpg")
        if (Files.isSymbolicLink(candidate.toPath())) return null
        val canonicalCandidate = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        if (canonicalCandidate.parentFile != canonicalDir) return null
        return candidate
    }

    internal fun persistAvatarBytesInDir(
        noBackupFilesDir: File,
        key: String,
        jpegBytes: ByteArray?,
    ) {
        if (!isSafeAvatarKey(key)) return
        synchronized(diskCacheLock) {
            val dir = cacheDir(noBackupFilesDir)
            if (
                jpegBytes == null || jpegBytes.isEmpty() || jpegBytes.size > MAX_AVATAR_FILE_BYTES
            ) {
                resolveSafeCacheFile(noBackupFilesDir, key)?.let { existing ->
                    if (existing.exists()) existing.delete()
                }
                evictMemoryKey(key)
                return
            }
            if (!dir.exists()) {
                dir.mkdirs()
                runCatching { Os.chmod(dir.absolutePath, 0b111_000_000) }
            }
            val target = resolveSafeCacheFile(noBackupFilesDir, key) ?: return
            val existingBytes =
                if (target.isFile && target.length() == jpegBytes.size.toLong()) {
                    runCatching { target.readBytes() }.getOrNull()
                } else {
                    null
                }
            if (existingBytes != null && existingBytes.contentEquals(jpegBytes)) return
            val temp = File(target.parentFile, "${target.name}.tmp")
            val wrote = runCatching {
                FileOutputStream(temp).use { out ->
                    out.write(jpegBytes)
                    out.fd.sync()
                }
                runCatching { Os.chmod(temp.absolutePath, 0b110_000_000) }
                if (!temp.renameTo(target)) {
                    temp.delete()
                    return@runCatching false
                }
                true
            }
                .getOrDefault(false)
            if (wrote) {
                evictMemoryKey(key)
                pruneExcessFilesLocked(dir)
            } else {
                temp.delete()
            }
        }
    }

    internal fun readAvatarBytesInDir(noBackupFilesDir: File, key: String): ByteArray? =
        synchronized(diskCacheLock) {
            val file = resolveSafeCacheFile(noBackupFilesDir, key) ?: return@synchronized null
            if (!file.isFile) return@synchronized null
            val len = file.length()
            if (len <= 0L || len > MAX_AVATAR_FILE_BYTES.toLong()) return@synchronized null
            runCatching { file.readBytes() }.getOrNull()
        }

    internal fun syncAvatarCacheInDir(
        noBackupFilesDir: File,
        avatarsByKey: Map<String, ByteArray?>,
        retainKeys: Set<String>,
    ) {
        synchronized(diskCacheLock) {
            val safeRetain = retainKeys.filterTo(HashSet(), ::isSafeAvatarKey)
            for ((key, bytes) in avatarsByKey) {
                if (key in safeRetain) {
                    persistAvatarBytesInDir(noBackupFilesDir, key, bytes)
                }
            }
            val dir = cacheDir(noBackupFilesDir)
            if (!dir.isDirectory) return
            val files = dir.listFiles().orEmpty()
            for (file in files) {
                val baseName = file.name.removeSuffix(".jpg")
                val keep = file.name.endsWith(".jpg") && baseName in safeRetain
                if (!keep) {
                    file.delete()
                    evictMemoryKey(baseName)
                }
            }
        }
    }

    internal fun clearCacheInDir(noBackupFilesDir: File) {
        clearMemoryCache()
        synchronized(diskCacheLock) {
            val dir = cacheDir(noBackupFilesDir)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
        clearMemoryCache()
    }

    private fun pruneExcessFilesLocked(dir: File) {
        val entries = dir.listFiles { file -> file.isFile && file.name.endsWith(".jpg") }.orEmpty()
        if (entries.size <= MAX_AVATAR_CACHE_FILES) return
        entries
            .sortedBy { it.lastModified() }
            .take(entries.size - MAX_AVATAR_CACHE_FILES)
            .forEach { stale ->
                stale.delete()
                evictMemoryKey(stale.name.removeSuffix(".jpg"))
            }
    }

    internal fun currentClearEpoch(): Long = synchronized(memoryCacheLock) { clearEpoch }

    internal fun putMemoryBitmap(
        key: String,
        bitmap: Bitmap,
        expectedEpoch: Long = currentClearEpoch(),
    ): Boolean {
        synchronized(memoryCacheLock) {
            if (clearEpoch != expectedEpoch) return false
            bitmapCache.remove(key)?.let { old ->
                bitmapCacheBytes =
                    (bitmapCacheBytes - old.byteCount.coerceAtLeast(1)).coerceAtLeast(0L)
            }
            val added = bitmap.byteCount.coerceAtLeast(1).toLong()
            bitmapCache[key] = bitmap
            bitmapCacheBytes += added
            val iter = bitmapCache.entries.iterator()
            while (bitmapCacheBytes > MAX_MEMORY_CACHE_BYTES && iter.hasNext()) {
                val eldest = iter.next()
                bitmapCacheBytes =
                    (bitmapCacheBytes - eldest.value.byteCount.coerceAtLeast(1)).coerceAtLeast(0L)
                iter.remove()
            }
            return true
        }
    }

    internal fun getMemoryBitmap(key: String): Bitmap? =
        synchronized(memoryCacheLock) {
            val hit = bitmapCache[key] ?: return@synchronized null
            if (hit.isRecycled) {
                bitmapCache.remove(key)
                bitmapCacheBytes =
                    (bitmapCacheBytes - hit.byteCount.coerceAtLeast(1)).coerceAtLeast(0L)
                return@synchronized null
            }
            hit
        }

    private fun clearMemoryCache() {
        synchronized(memoryCacheLock) {
            clearEpoch++
            bitmapCache.clear()
            bitmapCacheBytes = 0L
            shortcutIconHasPhoto.clear()
        }
    }

    private fun evictMemoryKey(key: String) {
        synchronized(memoryCacheLock) {
            shortcutIconHasPhoto.remove(shortcutIdFor(key))
            bitmapCache.remove("photo|$key")?.let { old ->
                bitmapCacheBytes =
                    (bitmapCacheBytes - old.byteCount.coerceAtLeast(1)).coerceAtLeast(0L)
            }
            val monoPrefix = "mono|$key|"
            val iter = bitmapCache.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                if (entry.key.startsWith(monoPrefix)) {
                    bitmapCacheBytes =
                        (bitmapCacheBytes - entry.value.byteCount.coerceAtLeast(1)).coerceAtLeast(
                            0L
                        )
                    iter.remove()
                }
            }
        }
    }

    fun persistAvatarBytes(context: Context, key: String, jpegBytes: ByteArray?) {
        val dir = runCatching { context.noBackupFilesDir }.getOrNull() ?: return
        persistAvatarBytesInDir(dir, key, jpegBytes)
    }

    fun syncAvatarCache(
        context: Context,
        avatarsByKey: Map<String, ByteArray?>,
        retainKeys: Set<String>,
    ) {
        val dir = runCatching { context.noBackupFilesDir }.getOrNull() ?: return
        syncAvatarCacheInDir(dir, avatarsByKey, retainKeys)
    }

    fun clearCache(context: Context) {
        clearMemoryCache()
        val dir = runCatching { context.noBackupFilesDir }.getOrNull() ?: return
        clearCacheInDir(dir)
    }

    fun loadCircularAvatarBitmap(
        context: Context,
        key: String,
        displayName: String,
        rawAvatarBytes: ByteArray? = null,
    ): Bitmap? {
        if (rawAvatarBytes != null && rawAvatarBytes.isNotEmpty()) {
            decodeCircularPhoto(rawAvatarBytes)?.let {
                return it
            }
        }
        val safeKey = key.trim().ifEmpty { "vipi" }
        val epoch = currentClearEpoch()
        val photoCacheKey = "photo|$safeKey"
        getMemoryBitmap(photoCacheKey)?.let {
            return it
        }
        val cachedBytes = runCatching {
            context.noBackupFilesDir
        }
            .getOrNull()
            ?.let { dir ->
                readAvatarBytesInDir(dir, safeKey)
            }
        if (cachedBytes != null) {
            decodeCircularPhoto(cachedBytes)?.let { circular ->
                putMemoryBitmap(photoCacheKey, circular, expectedEpoch = epoch)
                return circular
            }
        }
        val initials = monogramInitials(displayName)
        val monoCacheKey = "mono|$safeKey|$initials"
        getMemoryBitmap(monoCacheKey)?.let {
            return it
        }
        return renderMonogramBitmap(safeKey, initials)?.also { monogram ->
            putMemoryBitmap(monoCacheKey, monogram, expectedEpoch = epoch)
        }
    }

    fun loadPersonIcon(
        context: Context,
        key: String,
        displayName: String,
        rawAvatarBytes: ByteArray? = null,
    ): IconCompat? {
        val bitmap =
            loadCircularAvatarBitmap(context, key, displayName, rawAvatarBytes) ?: return null
        return runCatching { IconCompat.createWithBitmap(bitmap) }.getOrNull()
    }

    internal fun decodeCircularPhoto(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty() || bytes.size > MAX_AVATAR_FILE_BYTES) return null
        val decoded =
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (
                    bounds.outWidth !in 1..MAX_AVATAR_DIMENSION_PX ||
                        bounds.outHeight !in 1..MAX_AVATAR_DIMENSION_PX ||
                        bounds.outWidth.toLong() * bounds.outHeight.toLong() > MAX_AVATAR_PIXELS
                ) {
                    return@runCatching null
                }
                var sampleSize = 1
                while (
                    (bounds.outWidth / (sampleSize * 2) >= AVATAR_SIZE_PX ||
                        bounds.outHeight / (sampleSize * 2) >= AVATAR_SIZE_PX) &&
                        bounds.outWidth / (sampleSize * 2) >= 1 &&
                        bounds.outHeight / (sampleSize * 2) >= 1
                ) {
                    sampleSize *= 2
                }
                BitmapFactory.decodeByteArray(
                    bytes,
                    0,
                    bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sampleSize },
                )
            }
                .getOrNull() ?: return null
        return try {
            cropToCircle(decoded, AVATAR_SIZE_PX)
        } finally {
            decoded.recycle()
        }
    }

    private fun cropToCircle(source: Bitmap, sizePx: Int): Bitmap? {
        val output =
            runCatching { Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888) }.getOrNull()
                ?: return null
        val canvas = Canvas(output)
        val radius = sizePx / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawCircle(radius, radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val side = minOf(source.width, source.height)
        val left = (source.width - side) / 2
        val top = (source.height - side) / 2
        canvas.drawBitmap(
            source,
            Rect(left, top, left + side, top + side),
            Rect(0, 0, sizePx, sizePx),
            paint,
        )
        return output
    }

    private fun renderMonogramBitmap(seed: String, initials: String): Bitmap? {
        val sizePx = AVATAR_SIZE_PX
        val output =
            runCatching { Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888) }.getOrNull()
                ?: return null
        val canvas = Canvas(output)
        val radius = sizePx / 2f
        val bgPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = monogramColorArgb(seed)
                style = Paint.Style.FILL
            }
        canvas.drawCircle(radius, radius, radius, bgPaint)
        val textSizePx =
            if (initials.codePointCount(0, initials.length) >= 2) sizePx * 0.40f else sizePx * 0.46f
        val textPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = textSizePx
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        val metrics = textPaint.fontMetrics
        val baseline = radius - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(initials, radius, baseline, textPaint)
        return output
    }

    fun hasCachedPhoto(context: Context, key: String): Boolean {
        val dir = runCatching { context.noBackupFilesDir }.getOrNull() ?: return false
        return readAvatarBytesInDir(dir, key.trim()) != null
    }

    fun buildConversationShortcut(
        context: Context,
        targetId: String,
        displayName: String,
        isGroup: Boolean,
        isMe: Boolean,
        rank: Int,
        icon: IconCompat?,
        includeShareCategory: Boolean = true,
    ): ShortcutInfoCompat {
        val safeLabel = displayName.trim().ifEmpty { "Vipi" }
        val person =
            Person.Builder()
                .setName(safeLabel)
                .setKey(targetId)
                .setImportant(isMe)
                .apply { if (icon != null) setIcon(icon) }
                .build()
        val intent =
            Intent()
                .setClassName(context, "co.fallsoft.vipi.MainActivity")
                .setAction(Intent.ACTION_VIEW)
                .putExtra(EXTRA_DIRECT_SHARE_TARGET_ID, targetId)
        val shortcutId = shortcutIdFor(targetId)
        return ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(safeLabel.take(24))
            .setLongLabel(safeLabel)
            .setRank(rank)
            .apply {
                if (includeShareCategory) setCategories(setOf(SHORTCUT_CATEGORY_SHARE))
            }
            .setPerson(person)
            .setLongLived(true)
            .setLocusId(LocusIdCompat(shortcutId))
            .apply { if (icon != null) setIcon(icon) }
            .setIntent(intent)
            .build()
    }

    /**
     * Ensures a dynamic conversation shortcut exists when posting a known-sender notification (e.g.
     * from a cold background `InboxWorker` wake) so Android 11+ promotes the notification into the
     * dedicated Conversations shade with the sender's circular avatar and Vipi badge. Uses low rank
     * and omits [SHORTCUT_CATEGORY_SHARE] so background notifications never displace `"Me"` or
     * hijack Direct Share ranking, and refreshes the icon when a real photo replaces a monogram.
     */
    fun ensureConversationShortcut(
        context: Context,
        targetId: String,
        displayName: String,
        isGroup: Boolean,
        icon: IconCompat?,
        hasPhoto: Boolean = hasCachedPhoto(context, targetId),
    ) {
        if (targetId.isBlank()) return
        val id = shortcutIdFor(targetId)
        val existing = runCatching {
            ShortcutManagerCompat.getDynamicShortcuts(context).firstOrNull { it.id == id }
        }
            .getOrNull()
        if (existing != null) {
            if (existing.categories?.contains(SHORTCUT_CATEGORY_SHARE) == true) return
            val hadPhoto = synchronized(memoryCacheLock) { shortcutIconHasPhoto[id] == true }
            if (!(hasPhoto && !hadPhoto)) return
        }
        val shortcut =
            buildConversationShortcut(
                context = context,
                targetId = targetId,
                displayName = displayName,
                isGroup = isGroup,
                isMe = false,
                rank = NOTIFICATION_SHORTCUT_RANK,
                icon = icon,
                includeShareCategory = false,
            )
        val pushed = runCatching {
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
            true
        }
            .getOrDefault(false)
        if (pushed) {
            synchronized(memoryCacheLock) { shortcutIconHasPhoto[id] = hasPhoto }
        }
    }
}
