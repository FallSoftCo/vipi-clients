package co.fallsoft.vipi.media

import co.fallsoft.vipi.immersion.ImmersionBrowserUrlPolicy
import java.net.URI
import java.util.Locale

/**
 * Canonical constants shared with Swift `VipiCore` via `qa/protocol/share-target-vectors-v1.json`.
 */
object ShareTargetPolicy {
    const val MAX_FILE_BYTES: Long = 32L * 1024L * 1024L
    const val MAX_ITEMS: Int = 10
    const val MAX_CUSTOM_SOUND_DURATION_MS: Long = 5_000L
    const val STAGED_SHARE_TTL_MS: Long = 24L * 60L * 60L * 1000L
    const val MAX_FILENAME_LENGTH: Int = 120
    const val MAX_MAGIC_HEADER_BYTES: Int = 512
    const val CHUNK_BYTES: Int = 64 * 1024
    const val SHARE_APP_GROUP_ID: String = "group.co.fallsoft.vipi.share"
    const val SHARE_URL_SCHEME: String = "co.fallsoft.vipi"
}

enum class SharePayloadKind(val wireName: String) {
    URL("url"),
    TEXT("text"),
    IMAGE("image"),
    VIDEO("video"),
    AUDIO("audio"),
    LOCATION("location"),
    FILE("file"),
    HISTORY_BACKUP("history_backup"),
    AVATAR_PACK("avatar_pack");

    val isGuestRestricted: Boolean
        get() =
            this == IMAGE ||
                this == VIDEO ||
                this == AUDIO ||
                this == FILE ||
                this == HISTORY_BACKUP ||
                this == AVATAR_PACK

    companion object {
        fun fromWireName(raw: String): SharePayloadKind? = entries.firstOrNull {
            it.wireName == raw.lowercase(Locale.ROOT)
        }
    }
}

enum class ShareRouteDestination(val wireName: String) {
    IMMERSION_BROWSER("immersion_browser"),
    TRANSLATE_GRAMMAR("translate_grammar"),
    OCR_PHOTO("ocr_photo"),
    CHAT_MEDIA("chat_media"),
    VOICE_MESSAGE("voice_message"),
    CUSTOM_SOUND_CANDIDATE("custom_sound_candidate"),
    WAYFIND("wayfind"),
    ENCRYPTED_FILE("encrypted_file"),
    IMPORT_HISTORY("import_history"),
    IMPORT_AVATAR_PACK("import_avatar_pack");

    companion object {
        fun fromWireName(raw: String?): ShareRouteDestination? {
            if (raw.isNullOrBlank()) return null
            val normalized = raw.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.wireName == normalized }
        }
    }
}

enum class ShareEtiquetteMode(val wireName: String) {
    SEND_NOW("send_now"),
    SEND_QUIETLY("send_quietly"),
    NEXT_OPEN_WINDOW("next_open_window");

    companion object {
        fun fromWireName(raw: String?): ShareEtiquetteMode {
            if (raw.isNullOrBlank()) return SEND_NOW
            val normalized = raw.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.wireName == normalized } ?: SEND_NOW
        }
    }
}

data class MagicByteInspection(
    val sniffedMime: String?,
    val effectiveMime: String,
    val spoofedExtension: Boolean,
    val rejected: Boolean,
    val isExecutableOrActiveScript: Boolean,
)

data class ShareItemDescriptor(
    val kind: SharePayloadKind,
    val mimeType: String = "application/octet-stream",
    val filename: String = "attachment.bin",
    val sizeBytes: Long = 0L,
    val durationMs: Long? = null,
    val textOrUrl: String? = null,
)

data class ShareRoutingResult(
    val primaryDestination: ShareRouteDestination?,
    val availableDestinations: List<ShareRouteDestination>,
    val acceptedItems: List<ShareItemDescriptor>,
    val truncatedCount: Int,
    val rejectedReason: String?,
    val guestAllowed: Boolean,
)

/**
 * Sanitized Direct Share target descriptor (trusted contacts & Groups v2 only; zero history or
 * keys).
 */
data class ShareTargetEntry(
    val id: String,
    val displayName: String,
    val handle: String?,
    val isGroup: Boolean,
    val isMe: Boolean = false,
)

/** Pure JVM filename sanitization, magic-byte validation, and Smart Destination routing. */
object ShareTargetCore {
    private val WINDOWS_RESERVED_NAMES =
        setOf(
            "CON",
            "PRN",
            "AUX",
            "NUL",
            "COM1",
            "COM2",
            "COM3",
            "COM4",
            "COM5",
            "COM6",
            "COM7",
            "COM8",
            "COM9",
            "LPT1",
            "LPT2",
            "LPT3",
            "LPT4",
            "LPT5",
            "LPT6",
            "LPT7",
            "LPT8",
            "LPT9",
        )

    private val EXECUTABLE_EXTENSIONS =
        setOf(
            "exe",
            "dll",
            "bat",
            "cmd",
            "com",
            "msi",
            "ps1",
            "sh",
            "bash",
            "zsh",
            "apk",
            "dex",
            "so",
            "dylib",
            "app",
            "dmg",
            "pkg",
            "deb",
            "rpm",
            "jar",
            "class",
            "js",
            "mjs",
            "cjs",
            "vbs",
            "wsf",
            "hta",
            "scr",
            "pif",
            "cpl",
            "lnk",
            "html",
            "htm",
            "xhtml",
            "shtml",
            "svg",
            "svgz",
            "mht",
            "mhtml",
        )

    private val EXTENSION_TO_MIME =
        mapOf(
            "pdf" to "application/pdf",
            "png" to "image/png",
            "jpg" to "image/jpeg",
            "jpeg" to "image/jpeg",
            "webp" to "image/webp",
            "gif" to "image/gif",
            "heic" to "image/heic",
            "heif" to "image/heif",
            "avif" to "image/avif",
            "mp4" to "video/mp4",
            "m4v" to "video/mp4",
            "mov" to "video/quicktime",
            "3gp" to "video/3gpp",
            "3g2" to "video/3gpp2",
            "3ga" to "audio/3gpp",
            "ogg" to "audio/ogg",
            "opus" to "audio/ogg",
            "m4a" to "audio/mp4",
            "mp3" to "audio/mpeg",
            "wav" to "audio/wav",
            "zip" to "application/zip",
            "txt" to "text/plain",
            "md" to "text/plain",
            "csv" to "text/plain",
            "vipihistory" to "application/x-vipi-history",
            "vipiavatarpack" to "application/x-vipi-avatar-pack",
        )

    private val ZIP_CONTAINER_EXTENSIONS =
        setOf("zip", "docx", "xlsx", "pptx", "odt", "ods", "odp", "epub", "vipiavatarpack")

    private val ILLEGAL_FILENAME_CHARS = setOf('<', '>', ':', '"', '|', '?', '*', '/', '\\')

    fun validateFileSize(sizeBytes: Long): Boolean =
        sizeBytes in 1..ShareTargetPolicy.MAX_FILE_BYTES

    fun isStagedShareExpired(
        createdAtMs: Long,
        nowMs: Long,
        ttlMs: Long = ShareTargetPolicy.STAGED_SHARE_TTL_MS,
    ): Boolean {
        if (ttlMs <= 0L || nowMs <= createdAtMs) return false
        return (nowMs - createdAtMs) > ttlMs
    }

    fun isExecutableExtension(filename: String): Boolean {
        val ext = extractExtension(filename) ?: return false
        return ext.lowercase(Locale.ROOT) in EXECUTABLE_EXTENSIONS
    }

    fun sanitizeFilename(raw: String, fallback: String = "attachment.bin"): String {
        val normalized = stripControlAndBidi(raw.replace('\\', '/'))
        val lastSegment =
            normalized
                .split('/')
                .map { it.trim() }
                .lastOrNull { it.isNotEmpty() && it != "." && it != ".." } ?: return fallback
        val lower = lastSegment.lowercase(Locale.ROOT)
        if (lower == ".vipihistory") return "backup.vipihistory"
        if (lower == ".vipiavatarpack") return "pack.vipiavatarpack"
        val cleaned =
            lastSegment
                .map { ch -> if (ch in ILLEGAL_FILENAME_CHARS) '_' else ch }
                .joinToString("")
                .trimStart('.', ' ')
                .trimEnd('.', ' ')
        if (cleaned.isEmpty()) return fallback
        val (stemRaw, extRaw) = splitStemAndExtension(cleaned)
        val stem =
            if (stemRaw.uppercase(Locale.ROOT) in WINDOWS_RESERVED_NAMES) "_$stemRaw" else stemRaw
        val extSuffix = if (extRaw != null) ".$extRaw" else ""
        val maxStem = (ShareTargetPolicy.MAX_FILENAME_LENGTH - extSuffix.length).coerceAtLeast(1)
        val truncatedStem = stem.take(maxStem).trimEnd('.', ' ')
        if (truncatedStem.isEmpty()) return fallback
        return "$truncatedStem$extSuffix"
    }

    fun inspectMagicBytes(
        header: ByteArray,
        declaredFilename: String,
        declaredMime: String? = null,
    ): MagicByteInspection {
        val ext = extractExtension(declaredFilename)?.lowercase(Locale.ROOT)
        val sniffed = sniffContainerMime(header, ext)
        val activeMarkup = sniffed == "text/html" || sniffed == "image/svg+xml"
        val executableMagic =
            sniffed == "application/x-dosexec" ||
                sniffed == "application/x-elf" ||
                sniffed == "application/x-mach-binary" ||
                sniffed == "application/x-shellscript" ||
                sniffed == "application/vnd.android.dex" ||
                sniffed == "application/wasm"
        val executableExt = isExecutableExtension(declaredFilename)
        val isDangerous = executableMagic || activeMarkup || executableExt
        val expectedMime = ext?.let { EXTENSION_TO_MIME[it] }
        val isZipContainerMatch = sniffed == "application/zip" && ext in ZIP_CONTAINER_EXTENSIONS
        val isHeifContainerMatch =
            (sniffed == "image/heic" || sniffed == "image/heif") && (ext == "heic" || ext == "heif")
        val spoofed =
            expectedMime != null &&
                sniffed != null &&
                expectedMime != sniffed &&
                !isZipContainerMatch &&
                !isHeifContainerMatch
        val effectiveMime =
            resolveEffectiveMime(sniffed, expectedMime, declaredMime, ext, isDangerous)
        return MagicByteInspection(
            sniffedMime = sniffed,
            effectiveMime = effectiveMime,
            spoofedExtension = spoofed,
            rejected = isDangerous,
            isExecutableOrActiveScript = isDangerous,
        )
    }

    private fun resolveEffectiveMime(
        sniffed: String?,
        expectedMime: String?,
        declaredMime: String?,
        ext: String?,
        isDangerous: Boolean,
    ): String {
        if (isDangerous) return "application/octet-stream"
        if (sniffed == "application/zip" && ext in ZIP_CONTAINER_EXTENSIONS && ext != "zip") {
            return if (ext == "vipiavatarpack") "application/x-vipi-avatar-pack"
            else declaredMime?.takeIf { it.isNotBlank() } ?: "application/zip"
        }
        if (sniffed != null) return sniffed
        if (expectedMime != null) return expectedMime
        return "application/octet-stream"
    }

    fun classifyTextOrUrl(raw: String): SharePayloadKind {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return SharePayloadKind.TEXT
        if (trimmed.any { it.isWhitespace() }) return SharePayloadKind.TEXT
        if (trimmed.lowercase(Locale.ROOT).startsWith("geo:")) {
            return if (isGeoCoordinateUri(trimmed)) SharePayloadKind.LOCATION
            else SharePayloadKind.TEXT
        }
        val uri = parseHttpUri(trimmed) ?: return SharePayloadKind.TEXT
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val path = uri.path?.lowercase(Locale.ROOT).orEmpty()
        return if (isMapHostOrPath(host, path)) SharePayloadKind.LOCATION else SharePayloadKind.URL
    }

    fun routeShare(
        items: List<ShareItemDescriptor>,
        isGuest: Boolean,
        isSignedIn: Boolean,
    ): ShareRoutingResult {
        if (!isSignedIn) {
            return ShareRoutingResult(null, emptyList(), emptyList(), 0, "signed_out", false)
        }
        if (items.isEmpty()) {
            return ShareRoutingResult(null, emptyList(), emptyList(), 0, "empty", true)
        }
        val accepted = items.take(ShareTargetPolicy.MAX_ITEMS)
        val truncated = (items.size - accepted.size).coerceAtLeast(0)
        if (isGuest && accepted.any { it.kind.isGuestRestricted }) {
            return ShareRoutingResult(
                null,
                emptyList(),
                emptyList(),
                truncated,
                "guest_media_not_allowed",
                false,
            )
        }
        if (accepted.any { it.kind.isGuestRestricted && !validateFileSize(it.sizeBytes) }) {
            return ShareRoutingResult(
                null,
                emptyList(),
                emptyList(),
                truncated,
                "file_too_large",
                true,
            )
        }
        val destinations = resolveDestinations(accepted)
        return ShareRoutingResult(
            primaryDestination = destinations.firstOrNull(),
            availableDestinations = destinations,
            acceptedItems = accepted,
            truncatedCount = truncated,
            rejectedReason = null,
            guestAllowed = true,
        )
    }

    private fun resolveDestinations(items: List<ShareItemDescriptor>): List<ShareRouteDestination> {
        val kinds = items.map { it.kind }.toSet()
        return when {
            kinds == setOf(SharePayloadKind.HISTORY_BACKUP) && items.size == 1 ->
                listOf(ShareRouteDestination.IMPORT_HISTORY)
            kinds == setOf(SharePayloadKind.AVATAR_PACK) && items.size == 1 ->
                listOf(ShareRouteDestination.IMPORT_AVATAR_PACK)
            kinds == setOf(SharePayloadKind.LOCATION) -> listOf(ShareRouteDestination.WAYFIND)
            kinds == setOf(SharePayloadKind.URL) && items.size == 1 ->
                listOf(
                    ShareRouteDestination.IMMERSION_BROWSER,
                    ShareRouteDestination.TRANSLATE_GRAMMAR,
                )
            kinds == setOf(SharePayloadKind.TEXT) -> listOf(ShareRouteDestination.TRANSLATE_GRAMMAR)
            kinds == setOf(SharePayloadKind.IMAGE) ->
                listOf(ShareRouteDestination.OCR_PHOTO, ShareRouteDestination.CHAT_MEDIA)
            kinds == setOf(SharePayloadKind.AUDIO) && items.size == 1 -> {
                val dur = items[0].durationMs
                if (dur != null && dur in 1..ShareTargetPolicy.MAX_CUSTOM_SOUND_DURATION_MS) {
                    listOf(
                        ShareRouteDestination.CUSTOM_SOUND_CANDIDATE,
                        ShareRouteDestination.VOICE_MESSAGE,
                    )
                } else {
                    listOf(ShareRouteDestination.VOICE_MESSAGE)
                }
            }
            kinds == setOf(SharePayloadKind.AUDIO) -> listOf(ShareRouteDestination.VOICE_MESSAGE)
            kinds == setOf(SharePayloadKind.VIDEO) -> listOf(ShareRouteDestination.CHAT_MEDIA)
            else -> listOf(ShareRouteDestination.ENCRYPTED_FILE)
        }
    }

    private fun stripControlAndBidi(input: String): String = buildString {
        for (ch in input) {
            val code = ch.code
            val isControl = code in 0x00..0x1F || code in 0x7F..0x9F
            val isBidi =
                code == 0x200E ||
                    code == 0x200F ||
                    code in 0x202A..0x202E ||
                    code in 0x2066..0x2069 ||
                    code == 0xFEFF
            if (!isControl && !isBidi) append(ch)
        }
    }

    private fun splitStemAndExtension(name: String): Pair<String, String?> {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot >= name.length - 1) return name to null
        val ext = name.substring(dot + 1)
        val validExt = ext.length in 1..16 && ext.all { it.isLetterOrDigit() }
        return if (validExt) name.substring(0, dot) to ext else name to null
    }

    private fun extractExtension(name: String): String? = splitStemAndExtension(name).second

    private fun isGeoCoordinateUri(raw: String): Boolean {
        val body = raw.substring(4).substringBefore('?').substringBefore(';')
        val parts = body.split(',')
        if (parts.size < 2) return false
        val lat = parts[0].toDoubleOrNull() ?: return false
        val lon = parts[1].toDoubleOrNull() ?: return false
        return lat in -90.0..90.0 && lon in -180.0..180.0
    }

    private val GOOGLE_MAP_TLDS =
        setOf(
            "com",
            "co.jp",
            "co.uk",
            "co.kr",
            "co.in",
            "com.au",
            "com.br",
            "com.mx",
            "com.tw",
            "com.hk",
            "com.sg",
            "ca",
            "de",
            "fr",
            "es",
            "it",
            "nl",
            "se",
            "ch",
            "at",
            "be",
            "pl",
            "pt",
            "ie",
        )

    private fun parseHttpUri(raw: String): URI? {
        if (!ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(raw)) return null
        return try {
            URI(raw).takeIf { !it.host.isNullOrBlank() }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun isGoogleMapDomain(host: String, prefix: String): Boolean {
        if (!host.startsWith(prefix)) return false
        return host.removePrefix(prefix) in GOOGLE_MAP_TLDS
    }

    private fun hasPathSegmentPrefix(path: String, segment: String): Boolean =
        path == "/$segment" || path.startsWith("/$segment/")

    private fun isMapHostOrPath(host: String, path: String): Boolean {
        val cleanGoogleHost = host.removePrefix("www.")
        return host == "maps.apple.com" ||
            host == "maps.app.goo.gl" ||
            isGoogleMapDomain(host, "maps.google.") ||
            (isGoogleMapDomain(cleanGoogleHost, "google.") && hasPathSegmentPrefix(path, "maps")) ||
            ((host == "goo.gl" || host == "www.goo.gl") && hasPathSegmentPrefix(path, "maps")) ||
            host == "openstreetmap.org" ||
            host == "www.openstreetmap.org" ||
            host == "osm.org" ||
            host == "www.osm.org" ||
            ((host == "waze.com" || host == "www.waze.com" || host == "ul.waze.com") &&
                hasPathSegmentPrefix(path, "ul"))
    }

    private fun sniffContainerMime(header: ByteArray, ext: String?): String? {
        if (header.isEmpty()) return null
        sniffExecutableOrActive(header)?.let {
            return it
        }
        sniffBinaryMedia(header)?.let {
            return it
        }
        return if (ext == "vipihistory") "application/x-vipi-history" else null
    }

    private fun sniffExecutableOrActive(header: ByteArray): String? =
        sniffBinaryExecutable(header) ?: sniffActiveMarkup(header)

    private fun sniffBinaryExecutable(header: ByteArray): String? {
        if (startsWith(header, 0x4D, 0x5A)) return "application/x-dosexec"
        if (startsWith(header, 0x7F, 0x45, 0x4C, 0x46)) return "application/x-elf"
        if (isMachO(header)) return "application/x-mach-binary"
        if (startsWith(header, 0x23, 0x21)) return "application/x-shellscript"
        if (startsWith(header, 0x64, 0x65, 0x78, 0x0A)) return "application/vnd.android.dex"
        if (startsWith(header, 0x00, 0x61, 0x73, 0x6D)) return "application/wasm"
        return null
    }

    private fun sniffActiveMarkup(header: ByteArray): String? {
        val window =
            if (header.size <= ShareTargetPolicy.MAX_MAGIC_HEADER_BYTES) header
            else header.copyOf(ShareTargetPolicy.MAX_MAGIC_HEADER_BYTES)
        val ascii = stripLeadingBomAndComments(decodeMarkupWindow(window))
        return when {
            ascii.startsWith("<!doctype svg") || ascii.startsWith("<svg") -> "image/svg+xml"
            isDirectHtmlTagPrefix(ascii) -> "text/html"
            ascii.startsWith("<?xml") -> sniffXmlPrologMarkup(ascii)
            else -> null
        }
    }

    private fun isDirectHtmlTagPrefix(ascii: String): Boolean =
        ascii.startsWith("<!doctype html") ||
            ascii.startsWith("<html") ||
            ascii.startsWith("<head") ||
            ascii.startsWith("<body") ||
            ascii.startsWith("<script") ||
            ascii.startsWith("<iframe") ||
            ascii.startsWith("<img")

    private fun sniffXmlPrologMarkup(ascii: String): String? =
        when {
            ascii.contains("<svg") || ascii.contains("<!doctype svg") -> "image/svg+xml"
            ascii.contains("<html") ||
                ascii.contains("<!doctype html") ||
                ascii.contains("<body") ||
                ascii.contains("<script") ||
                ascii.contains("<iframe") -> "text/html"
            else -> null
        }

    private fun decodeMarkupWindow(window: ByteArray): String =
        when {
            startsWith(window, 0xEF, 0xBB, 0xBF) ->
                window.copyOfRange(3, window.size).decodeToString()
            startsWith(window, 0xFF, 0xFE) -> {
                val evenLen = (window.size - 2) and -2
                if (evenLen <= 0) "" else String(window, 2, evenLen, Charsets.UTF_16LE)
            }
            startsWith(window, 0xFE, 0xFF) -> {
                val evenLen = (window.size - 2) and -2
                if (evenLen <= 0) "" else String(window, 2, evenLen, Charsets.UTF_16BE)
            }
            else -> window.decodeToString()
        }

    private fun stripLeadingBomAndComments(decoded: String): String {
        var rest = decoded.lowercase(Locale.ROOT).trimStart { it.isWhitespace() || it == '\uFEFF' }
        while (rest.startsWith("<!--")) {
            val endComment = rest.indexOf("-->", startIndex = 4)
            if (endComment < 0) break
            rest = rest.substring(endComment + 3).trimStart { it.isWhitespace() || it == '\uFEFF' }
        }
        return rest
    }

    private fun isMachO(header: ByteArray): Boolean =
        startsWith(header, 0xFE, 0xED, 0xFA, 0xCE) ||
            startsWith(header, 0xFE, 0xED, 0xFA, 0xCF) ||
            startsWith(header, 0xCE, 0xFA, 0xED, 0xFE) ||
            startsWith(header, 0xCF, 0xFA, 0xED, 0xFE) ||
            startsWith(header, 0xCA, 0xFE, 0xBA, 0xBE)

    private fun sniffBinaryMedia(header: ByteArray): String? {
        if (startsWith(header, 0x25, 0x50, 0x44, 0x46, 0x2D)) return "application/pdf"
        if (startsWith(header, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) return "image/png"
        if (startsWith(header, 0xFF, 0xD8, 0xFF)) return "image/jpeg"
        if (matchesAt(header, 0, "RIFF") && matchesAt(header, 8, "WEBP")) return "image/webp"
        if (matchesAt(header, 0, "GIF87a") || matchesAt(header, 0, "GIF89a")) return "image/gif"
        if (matchesAt(header, 4, "ftyp") && header.size >= 12) return sniffFtypBrand(header)
        if (matchesAt(header, 0, "OggS")) return "audio/ogg"
        if (matchesAt(header, 0, "ID3") || isMp3FrameSync(header)) return "audio/mpeg"
        if (matchesAt(header, 0, "RIFF") && matchesAt(header, 8, "WAVE")) return "audio/wav"
        if (
            startsWith(header, 0x50, 0x4B, 0x03, 0x04) ||
                startsWith(header, 0x50, 0x4B, 0x05, 0x06) ||
                startsWith(header, 0x50, 0x4B, 0x07, 0x08)
        ) {
            return "application/zip"
        }
        return null
    }

    private fun sniffFtypBrand(header: ByteArray): String {
        val brand = String(header, 8, 4, Charsets.US_ASCII)
        return when {
            brand == "heic" || brand == "heix" || brand == "hevc" || brand == "hevx" -> "image/heic"
            brand == "mif1" || brand == "msf1" -> "image/heif"
            brand == "avif" || brand == "avis" -> "image/avif"
            brand == "qt  " -> "video/quicktime"
            brand == "M4A " || brand == "M4B " || brand == "M4P " || brand == "mp4a" -> "audio/mp4"
            brand == "3ga " -> "audio/3gpp"
            brand.startsWith("3g2") -> "video/3gpp2"
            brand.startsWith("3g") -> "video/3gpp"
            else -> "video/mp4"
        }
    }

    private fun isMp3FrameSync(header: ByteArray): Boolean =
        startsWith(header, 0xFF, 0xFB) ||
            startsWith(header, 0xFF, 0xF3) ||
            startsWith(header, 0xFF, 0xF2)

    private fun startsWith(header: ByteArray, vararg expected: Int): Boolean {
        if (header.size < expected.size) return false
        for (i in expected.indices) {
            if ((header[i].toInt() and 0xFF) != expected[i]) return false
        }
        return true
    }

    private fun matchesAt(header: ByteArray, offset: Int, ascii: String): Boolean {
        if (header.size < offset + ascii.length) return false
        for (i in ascii.indices) {
            if ((header[offset + i].toInt() and 0xFF) != ascii[i].code) return false
        }
        return true
    }
}
