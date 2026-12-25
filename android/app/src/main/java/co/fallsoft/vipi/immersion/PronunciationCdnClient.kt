package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.ByteBufferSource
import co.fallsoft.vipi.pronunciation.PronunciationCatalogParser
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackBloomFilter
import co.fallsoft.vipi.pronunciation.VpackCatalogBloom
import co.fallsoft.vipi.pronunciation.VpackCatalogBuckets
import co.fallsoft.vipi.pronunciation.VpackCatalogCorePack
import co.fallsoft.vipi.pronunciation.VpackCatalogManifest
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackReader
import co.fallsoft.vipi.pronunciation.normalizeAttributionBaseUrl
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import co.fallsoft.vipi.transport.VipiHttpClients
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

/*
 * PronunciationCdnClient — strictly unauthenticated, cookie-free CDN transport for Vipi's Stage 1
 * Offline Core Packs (`v1/{lang}/{lang}-core-v1.vpack`), Stage 2 `VBF1` Bloom filters
 * (`v1/{lang}/bloom-v1.bin`), and Stage 2 anonymous `k ~= 100` privacy buckets
 * (`v1/{lang}/b/{bucketHex}.vpack`).
 *
 * Security/privacy invariants:
 * - Derived from `VipiHttpClients.pronunciationCdnClient(...)` (shared pooled dispatcher,
 *   `CookieJar.NO_COOKIES`, redirects disabled, zero `Authorization` / `Cookie` / `X-Vipi-*`
 *   headers, TLS HTTPS-only except explicit loopback tests).
 * - Parses `v1/catalog-v1.json` through `:core`'s canonical [PronunciationCatalogParser] so Android
 *   and iOS enforce 100% identical fail-closed schema validation.
 * - Never transmits user text, lemmas, search tokens, or account identifiers in URLs or headers.
 * - Verifies SHA-256 and `VpackReader` CRC32C/license allowlist before atomically publishing files.
 */
internal class PronunciationCdnClient(
    baseUrl: String = DEFAULT_BASE_URL,
    private val allowCleartextLoopback: Boolean = false,
    private val http: OkHttpClient =
        VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = allowCleartextLoopback),
    private val catalogPath: String = PronunciationCatalogParser.DEFAULT_CATALOG_PATH,
    internal val allowStudio: Boolean = false,
    internal val isStudioPhrases: Boolean = false,
) {
    private val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')
    private val corePackHttp: OkHttpClient = VipiHttpClients.pronunciationCorePackClient(http)
    private val metadataDownloader =
        VerifiedFileDownloader(
            client = http,
            allowLoopbackHttp = allowCleartextLoopback,
            redirectPolicy = VerifiedFileDownloader.RedirectPolicy.RefuseAll,
        )
    private val corePackDownloader =
        VerifiedFileDownloader(
            client = corePackHttp,
            allowLoopbackHttp = allowCleartextLoopback,
            redirectPolicy = VerifiedFileDownloader.RedirectPolicy.RefuseAll,
        )

    internal val metadataHttpClient: OkHttpClient
        get() = http

    internal val corePackHttpClient: OkHttpClient
        get() = corePackHttp

    init {
        validateEndpointUrl(normalizedBaseUrl, allowCleartextLoopback)
    }

    suspend fun fetchCatalog(): VpackCatalogManifest =
        withContext(Dispatchers.IO) {
            val safeCatalogPath = sanitizeRelativePath(catalogPath)
            val bytes =
                getBytes(
                    relativePath = safeCatalogPath,
                    maxBytes = MAX_CATALOG_BYTES,
                    allow404 = false,
                ) ?: throw IOException("Catalog manifest missing at $safeCatalogPath")
            val parsed =
                PronunciationCatalogParser.parse(bytes, allowLoopbackHttp = allowCleartextLoopback)
            if (allowStudio && !parsed.isStudioCatalog) {
                throw IOException("Expected Studio Voice catalog at $safeCatalogPath")
            }
            if (!allowStudio && parsed.isStudioCatalog) {
                throw IOException("Refusing Studio Voice catalog on human pronunciation client")
            }
            if (isStudioPhrases && !parsed.isStudioPhrasesCatalog) {
                throw IOException("Expected Studio Phrases catalog at $safeCatalogPath")
            }
            if (allowStudio && !isStudioPhrases && parsed.isStudioPhrasesCatalog) {
                throw IOException("Refusing Studio Phrases catalog on Studio Words client")
            }
            parsed
        }

    suspend fun downloadVerifiedCorePack(
        language: String,
        spec: VpackCatalogCorePack,
        targetFile: File,
        onProgress: (Float) -> Unit = {},
        shouldCommit: () -> Boolean = { true },
        onTempFile: ((File?) -> Unit)? = null,
    ): VpackReader =
        withContext(Dispatchers.IO) {
            val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
            require(isSafeLangCode(baseLang)) { "Invalid language code: $language" }
            val safePath = sanitizeRelativePath(spec.path)
            val url = buildSafeUrl(safePath)
            var lastPct = -1
            corePackDownloader.downloadFile(
                url = url,
                target = targetFile,
                options =
                    VerifiedFileDownloader.RequestOptions(
                        maxBytes = MAX_CORE_PACK_BYTES,
                        expectedBytes = spec.bytes,
                        expectedSha256 = spec.sha256,
                        onProgress = { total ->
                            if (spec.bytes > 0L) {
                                val pct = ((total * 100L) / spec.bytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct / 100f)
                                }
                            }
                        },
                    ),
                onTempFile = onTempFile,
                beforeCommit = { tempFile ->
                    // Full CRC32C + exhaustive structural validation over mmap'd tempFile (zero
                    // heap copy!)
                    val verifiedTemp =
                        FileChannel.open(tempFile.toPath(), StandardOpenOption.READ).use { ch ->
                            val mapped = ch.map(FileChannel.MapMode.READ_ONLY, 0L, ch.size())
                            val src = ByteBufferSource(mapped)
                            if (allowStudio) VpackReader.parseStudio(src)
                            else VpackReader.parse(src)
                        }
                    if (verifiedTemp.header.packKind != VpackPackKind.CORE) {
                        throw IOException("Downloaded pack is not a CORE pack")
                    }
                    if (verifiedTemp.header.language != baseLang) {
                        throw IOException(
                            "Downloaded pack language mismatch (${verifiedTemp.header.language} != $baseLang)"
                        )
                    }
                    if (!shouldCommit()) {
                        throw CancellationException("Core pack download aborted by store purge")
                    }
                },
            )
            FileChannel.open(targetFile.toPath(), StandardOpenOption.READ).use { ch ->
                val mapped = ch.map(FileChannel.MapMode.READ_ONLY, 0L, ch.size())
                val src = ByteBufferSource(mapped)
                if (allowStudio) VpackReader.openVerifiedStudio(src)
                else VpackReader.openVerified(src)
            }
        }

    suspend fun fetchBloomFilter(spec: VpackCatalogBloom): ByteArray =
        withContext(Dispatchers.IO) {
            val safePath = sanitizeRelativePath(spec.path)
            val bytes =
                getBytes(relativePath = safePath, maxBytes = MAX_BLOOM_BYTES, allow404 = false)
                    ?: throw IOException("Bloom filter missing at $safePath")
            if (bytes.size.toLong() != spec.bytes) {
                throw IOException("Bloom filter size mismatch (${bytes.size} != ${spec.bytes})")
            }
            val actualSha = sha256Hex(bytes)
            if (actualSha != spec.sha256.lowercase()) {
                throw IOException("Bloom filter SHA-256 mismatch")
            }
            VpackBloomFilter.parse(bytes)
            bytes
        }

    suspend fun fetchBucket(
        language: String,
        bucketHex: String,
        bucketsSpec: VpackCatalogBuckets? = null,
    ): ByteArray? =
        withContext(Dispatchers.IO) {
            val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
            require(isSafeLangCode(baseLang)) { "Invalid language code: $language" }
            val normalizedHex = bucketHex.trim().lowercase()
            require(PronunciationCatalogParser.isValidBucketHex(normalizedHex)) {
                "Invalid bucket hex id: $bucketHex"
            }
            val defaultPrefix =
                when {
                    isStudioPhrases -> "studio-phrases-v1"
                    allowStudio -> "studio-v1"
                    else -> "v1"
                }
            val relativePath =
                bucketsSpec?.resolveBucketPath(normalizedHex)
                    ?: "$defaultPrefix/$baseLang/b/$normalizedHex.vpack"
            getBytes(relativePath = relativePath, maxBytes = MAX_BUCKET_BYTES, allow404 = true)
        }

    private suspend fun getBytes(
        relativePath: String,
        maxBytes: Long,
        allow404: Boolean,
    ): ByteArray? =
        metadataDownloader.fetchBytesOrNull(
            url = buildSafeUrl(relativePath),
            options =
                VerifiedFileDownloader.RequestOptions(maxBytes = maxBytes, allow404 = allow404),
        )

    private fun buildSafeUrl(relativePath: String): String {
        val cleanPath = sanitizeRelativePath(relativePath)
        val full = "$normalizedBaseUrl/$cleanPath"
        validateEndpointUrl(full, allowCleartextLoopback)
        return full
    }

    companion object {
        const val DEFAULT_BASE_URL = PronunciationCatalogParser.DEFAULT_CDN_BASE_URL
        const val STUDIO_PHRASES_CATALOG_URL = PronunciationCatalogParser.STUDIO_PHRASES_CATALOG_URL

        /** Dedicated client for the disjoint Studio Voice (`studio-v1/`, `.vpack` v2) CDN tree. */
        fun studio(
            baseUrl: String = DEFAULT_BASE_URL,
            allowCleartextLoopback: Boolean = false,
            http: OkHttpClient =
                VipiHttpClients.pronunciationCdnClient(
                    allowCleartextLoopback = allowCleartextLoopback
                ),
        ): PronunciationCdnClient =
            PronunciationCdnClient(
                baseUrl = baseUrl,
                allowCleartextLoopback = allowCleartextLoopback,
                http = http,
                catalogPath = PronunciationCatalogParser.STUDIO_CATALOG_PATH,
                allowStudio = true,
            )

        /**
         * Dedicated client for the disjoint Studio Phrases (`studio-phrases-v1/`, `.vpack` v2) CDN
         * tree.
         */
        fun studioPhrases(
            baseUrl: String = DEFAULT_BASE_URL,
            allowCleartextLoopback: Boolean = false,
            http: OkHttpClient =
                VipiHttpClients.pronunciationCdnClient(
                    allowCleartextLoopback = allowCleartextLoopback
                ),
        ): PronunciationCdnClient =
            PronunciationCdnClient(
                baseUrl = baseUrl,
                allowCleartextLoopback = allowCleartextLoopback,
                http = http,
                catalogPath = PronunciationCatalogParser.STUDIO_PHRASES_CATALOG_PATH,
                allowStudio = true,
                isStudioPhrases = true,
            )

        const val MAX_CATALOG_BYTES = PronunciationCatalogParser.MAX_CATALOG_BYTES.toLong()
        const val MAX_BLOOM_BYTES = PronunciationCatalogParser.MAX_BLOOM_BYTES
        const val MAX_BUCKET_BYTES = 2L * 1024L * 1024L
        const val MAX_CORE_PACK_BYTES = PronunciationCatalogParser.MAX_CORE_PACK_BYTES

        internal fun isSafeLangCode(code: String): Boolean =
            PronunciationCatalogParser.isSafeLanguageCode(code)

        internal fun isValidSha256Hex(value: String): Boolean =
            PronunciationCatalogParser.isValidSha256Hex(value)

        internal fun sanitizeRelativePath(path: String): String =
            PronunciationCatalogParser.sanitizeRelativePath(path)

        internal fun validateEndpointUrl(url: String, allowCleartextLoopback: Boolean) {
            val parsed =
                url.toHttpUrlOrNull() ?: throw IllegalArgumentException("Invalid CDN URL: $url")
            val isLoopback =
                parsed.host == "127.0.0.1" || parsed.host == "localhost" || parsed.host == "::1"
            require(parsed.isHttps || (allowCleartextLoopback && isLoopback)) {
                "Pronunciation CDN requires HTTPS: $url"
            }
        }

        internal fun sha256Hex(bytes: ByteArray): String = VerifiedFileDownloader.sha256Hex(bytes)
    }
}

internal object PronunciationPackDiskOps {
    private val BUCKET_HEX_REGEX = Regex("^[0-9a-f]{2,4}$")

    fun openMmapVerified(file: File, allowStudio: Boolean = false): VpackReader {
        val length = file.length()
        if (length < VpackReader.HEADER_BYTES.toLong() || length > Int.MAX_VALUE.toLong()) {
            throw IOException("Invalid .vpack file size: $length")
        }
        val mapped =
            FileChannel.open(file.toPath(), StandardOpenOption.READ).use { channel ->
                channel.map(FileChannel.MapMode.READ_ONLY, 0L, length)
            }
        val source = ByteBufferSource(mapped)
        return if (allowStudio) VpackReader.openVerifiedStudio(source)
        else VpackReader.openVerified(source)
    }

    fun atomicWrite(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: throw IOException("Missing parent directory")
        check(parent.isDirectory || parent.mkdirs()) { "Could not create directory ${parent.path}" }
        val tmp = File(parent, "${target.name}.tmp-${java.util.UUID.randomUUID()}")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            VerifiedFileDownloader.atomicReplaceFile(tmp, target)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    fun isOrphanTempName(name: String): Boolean =
        name.endsWith(".partial") || name.contains(".partial-") || name.contains(".tmp-")

    fun sweepOrphanTempFiles(dirs: List<File>, protectedPaths: Set<String>): Int {
        var removed = 0
        fun sweep(dir: File) {
            if (!dir.isDirectory) return
            for (child in dir.listFiles().orEmpty()) {
                if (child.isDirectory) {
                    sweep(child)
                } else if (child.isFile && isOrphanTempName(child.name)) {
                    if (child.absolutePath !in protectedPaths && child.delete()) {
                        removed++
                    }
                }
            }
        }
        dirs.forEach(::sweep)
        return removed
    }

    fun collectAudioAttributions(
        coreDir: File,
        bucketsRootDir: File,
        cachedCoreReader: (String) -> VpackReader?,
        cachedBucketReader: (String, String) -> VpackReader? = { _, _ -> null },
        allowStudio: Boolean = false,
    ): List<PronunciationAudioAttribution> {
        val seen = LinkedHashMap<String, PronunciationAudioAttribution>()
        fun addFromReader(reader: VpackReader) {
            for (speaker in reader.speakers) {
                if (speaker.license == VpackLicense.STUDIO_VOICE) continue
                val normalizedUrl = normalizeAttributionBaseUrl(speaker.baseUrl)
                val dedupKey =
                    "${reader.header.language}|${speaker.name}|${speaker.source}|" +
                        "${speaker.license.spdxLabel}|$normalizedUrl"
                seen.putIfAbsent(
                    dedupKey,
                    PronunciationAudioAttribution(
                        language = reader.header.language,
                        packKind = reader.header.packKind,
                        speakerName = speaker.name,
                        source = speaker.source,
                        baseUrl = normalizedUrl,
                        license = speaker.license,
                    ),
                )
            }
        }
        if (coreDir.isDirectory) {
            for (file in coreDir.listFiles().orEmpty().sortedBy { it.name }) {
                if (!file.isFile || !file.name.endsWith("-core-v1.vpack")) continue
                val lang = file.name.removeSuffix("-core-v1.vpack")
                if (!PronunciationCdnClient.isSafeLangCode(lang)) continue
                val reader =
                    cachedCoreReader(lang)
                        ?: runCatching {
                            openMmapVerified(file, allowStudio = allowStudio).also {
                                require(
                                    it.header.packKind == VpackPackKind.CORE &&
                                        it.header.language == lang
                                )
                            }
                        }
                            .getOrNull()
                reader?.let(::addFromReader)
            }
        }
        if (bucketsRootDir.isDirectory) {
            for (langDir in bucketsRootDir.listFiles().orEmpty().sortedBy { it.name }) {
                if (!langDir.isDirectory) continue
                val lang = langDir.name
                if (!PronunciationCdnClient.isSafeLangCode(lang)) continue
                for (file in langDir.listFiles().orEmpty().sortedBy { it.name }) {
                    if (!file.isFile || !file.name.endsWith(".vpack")) continue
                    val hex = file.name.removeSuffix(".vpack")
                    if (!BUCKET_HEX_REGEX.matches(hex)) continue
                    val reader =
                        cachedBucketReader(lang, hex)
                            ?: runCatching {
                                openMmapVerified(file, allowStudio = allowStudio).also {
                                    require(
                                        it.header.packKind == VpackPackKind.BUCKET &&
                                            it.header.language == lang
                                    )
                                }
                            }
                                .getOrNull()
                    reader?.let(::addFromReader)
                }
            }
        }
        return seen.values.sortedWith(
            compareBy<PronunciationAudioAttribution> { it.language }
                .thenBy { it.source }
                .thenBy { it.speakerName.lowercase(Locale.ROOT) }
                .thenBy { it.license.id }
        )
    }

    fun bucketCacheBytesUsed(bucketsRootDir: File): Long {
        if (!bucketsRootDir.isDirectory) return 0L
        var total = 0L
        for (langDir in bucketsRootDir.listFiles().orEmpty()) {
            if (!langDir.isDirectory) continue
            for (file in langDir.listFiles().orEmpty()) {
                if (file.isFile && file.name.endsWith(".vpack")) total += file.length()
            }
        }
        return total
    }

    fun scanExistingBucketsByAge(bucketsRootDir: File): List<String> {
        if (!bucketsRootDir.isDirectory) return emptyList()
        val existing = ArrayList<Pair<String, Long>>()
        for (langDir in bucketsRootDir.listFiles().orEmpty()) {
            if (!langDir.isDirectory) continue
            val lang = langDir.name
            if (!PronunciationCdnClient.isSafeLangCode(lang)) continue
            for (file in langDir.listFiles().orEmpty()) {
                if (!file.isFile || !file.name.endsWith(".vpack")) continue
                val hex = file.name.removeSuffix(".vpack")
                if (!BUCKET_HEX_REGEX.matches(hex)) continue
                existing.add("$lang/$hex" to file.lastModified())
            }
        }
        existing.sortWith(compareBy<Pair<String, Long>> { it.second }.thenBy { it.first })
        return existing.map { it.first }
    }

    fun pruneUninstalledBloomFiles(bloomRootDir: File, installedCoreLanguages: Set<String>) {
        if (!bloomRootDir.isDirectory) return
        for (file in bloomRootDir.listFiles().orEmpty()) {
            if (!file.isFile) continue
            val lang =
                when {
                    file.name.endsWith("-bloom-v1.bin") -> file.name.removeSuffix("-bloom-v1.bin")
                    file.name.endsWith("-meta.json") -> file.name.removeSuffix("-meta.json")
                    else -> null
                }
            if (lang == null || lang !in installedCoreLanguages) {
                file.delete()
            }
        }
    }

    internal data class BucketMeta(
        val bucketCount: Int,
        val urlTemplate: String?,
        val coreSha256: String? = null,
        val packRev: Long? = null,
        val bloomSha256: String? = null,
    )

    fun writeBucketMeta(
        metaFile: File,
        bucketCount: Int,
        urlTemplate: String?,
        coreSha256: String? = null,
        packRev: Long? = null,
        bloomSha256: String? = null,
    ) {
        val obj = org.json.JSONObject().put("bucket_count", bucketCount)
        sanitizeBucketUrlTemplate(urlTemplate)?.let { obj.put("url_template", it) }
        coreSha256
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf(PronunciationCatalogParser::isValidSha256Hex)
            ?.let { obj.put("core_sha256", it) }
        packRev?.takeIf { it > 0L }?.let { obj.put("pack_rev", it) }
        bloomSha256
            ?.trim()
            ?.lowercase(Locale.ROOT)
            ?.takeIf(PronunciationCatalogParser::isValidSha256Hex)
            ?.let { obj.put("bloom_sha256", it) }
        atomicWrite(metaFile, obj.toString().toByteArray(Charsets.UTF_8))
    }

    fun sanitizeBucketUrlTemplate(rawTemplate: String?): String? {
        val trimmed = rawTemplate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching {
            val clean =
                PronunciationCatalogParser.sanitizeRelativePath(
                    trimmed,
                    allowTemplateBraces = true,
                )
            require(clean.contains("{bucket_hex}"))
            PronunciationCatalogParser.sanitizeRelativePath(clean.replace("{bucket_hex}", "00"))
            clean
        }
            .getOrNull()
    }

    fun readBucketMeta(metaFile: File, fallback: Int, maxBucketCount: Int): BucketMeta {
        if (!metaFile.isFile) return BucketMeta(fallback, null)
        return runCatching {
                val obj = org.json.JSONObject(metaFile.readText())
                val value = obj.optInt("bucket_count", -1)
                val count =
                    if (value in 1..maxBucketCount && (value and (value - 1)) == 0) value
                    else fallback
                val template = sanitizeBucketUrlTemplate(obj.optString("url_template", ""))
                val coreSha =
                    obj.optString("core_sha256", "")
                        .trim()
                        .lowercase(Locale.ROOT)
                        .takeIf(PronunciationCatalogParser::isValidSha256Hex)
                val packRev = obj.optLong("pack_rev", 0L).takeIf { it > 0L }
                val bloomSha =
                    obj.optString("bloom_sha256", "")
                        .trim()
                        .lowercase(Locale.ROOT)
                        .takeIf(PronunciationCatalogParser::isValidSha256Hex)
                BucketMeta(count, template, coreSha, packRev, bloomSha)
            }
            .getOrDefault(BucketMeta(fallback, null))
    }

    fun readBucketCountMeta(metaFile: File, fallback: Int, maxBucketCount: Int): Int =
        readBucketMeta(metaFile, fallback, maxBucketCount).bucketCount

    fun readAndMigrateBloomFile(primaryFile: File, legacyFile: File): VpackBloomFilter? {
        val sourceFile =
            when {
                primaryFile.isFile -> primaryFile
                legacyFile.isFile -> legacyFile
                else -> return null
            }
        val bytes = runCatching { sourceFile.readBytes() }.getOrNull() ?: return null
        val parsed = runCatching { VpackBloomFilter.parse(bytes) }.getOrNull()
        if (parsed == null) {
            sourceFile.delete()
            return null
        }
        if (sourceFile === legacyFile) {
            runCatching {
                atomicWrite(primaryFile, bytes)
                legacyFile.delete()
            }
        }
        return parsed
    }

    fun deleteLanguageArtifacts(
        corePackFile: File,
        bucketsLangDir: File,
        bloomFile: File,
        metaFile: File,
        legacyBloomDir: File,
        baseLang: String,
    ) {
        corePackFile.delete()
        bucketsLangDir.deleteRecursively()
        bloomFile.delete()
        metaFile.delete()
        File(legacyBloomDir, "$baseLang-bloom-v1.bin").delete()
        File(legacyBloomDir, "$baseLang-meta.json").delete()
    }

    fun openValidatedPack(
        file: File,
        expectedKind: VpackPackKind,
        expectedLang: String,
        allowStudio: Boolean = false,
    ): VpackReader? {
        if (!file.isFile) return null
        val parsed = runCatching {
            openMmapVerified(file, allowStudio = allowStudio).also {
                require(it.header.packKind == expectedKind && it.header.language == expectedLang)
            }
        }
            .getOrNull()
        if (parsed == null) file.delete()
        return parsed
    }
}
