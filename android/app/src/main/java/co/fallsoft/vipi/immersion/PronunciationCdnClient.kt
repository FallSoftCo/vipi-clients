package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.ByteBufferSource
import co.fallsoft.vipi.pronunciation.PronunciationCatalogParser
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackBloomFilter
import co.fallsoft.vipi.pronunciation.VpackCatalogBloom
import co.fallsoft.vipi.pronunciation.VpackCatalogBuckets
import co.fallsoft.vipi.pronunciation.VpackCatalogCorePack
import co.fallsoft.vipi.pronunciation.VpackCatalogManifest
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackReader
import co.fallsoft.vipi.pronunciation.normalizeAttributionBaseUrl
import co.fallsoft.vipi.transport.VipiHttpClients
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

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
) {
    private val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')
    private val corePackHttp: OkHttpClient = VipiHttpClients.pronunciationCorePackClient(http)

    internal val metadataHttpClient: OkHttpClient
        get() = http

    internal val corePackHttpClient: OkHttpClient
        get() = corePackHttp

    init {
        validateEndpointUrl(normalizedBaseUrl, allowCleartextLoopback)
    }

    suspend fun fetchCatalog(): VpackCatalogManifest =
        withContext(Dispatchers.IO) {
            val bytes =
                getBytes(
                    relativePath = "v1/catalog-v1.json",
                    maxBytes = MAX_CATALOG_BYTES,
                    allow404 = false,
                ) ?: throw IOException("Catalog manifest missing")
            PronunciationCatalogParser.parse(bytes, allowLoopbackHttp = allowCleartextLoopback)
        }

    suspend fun downloadVerifiedCorePack(
        language: String,
        spec: VpackCatalogCorePack,
        targetFile: File,
        onProgress: (Float) -> Unit = {},
        shouldCommit: () -> Boolean = { true },
    ): VpackReader =
        withContext(Dispatchers.IO) {
            val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
            require(isSafeLangCode(baseLang)) { "Invalid language code: $language" }
            val safePath = sanitizeRelativePath(spec.path)
            val url = buildSafeUrl(safePath)
            val parent = targetFile.parentFile ?: throw IOException("Invalid core pack target")
            check(parent.isDirectory || parent.mkdirs()) {
                "Unable to create core pack directory ${parent.path}"
            }
            val tempFile = File(parent, "${targetFile.name}.partial")
            val request = Request.Builder().url(url).get().build()
            try {
                executeCancellable(request, client = corePackHttp).use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Core pack HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IOException("Empty core pack response body")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var total = 0L
                    var lastPct = -1
                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buf = ByteArray(65_536)
                            while (true) {
                                ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > spec.bytes || total > MAX_CORE_PACK_BYTES) {
                                    throw IOException("Core pack download exceeded expected size")
                                }
                                digest.update(buf, 0, n)
                                output.write(buf, 0, n)
                                if (spec.bytes > 0L) {
                                    val pct = ((total * 100L) / spec.bytes).toInt().coerceIn(0, 100)
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        onProgress(pct / 100f)
                                    }
                                }
                            }
                            output.flush()
                            output.fd.sync()
                        }
                    }
                    if (total != spec.bytes) {
                        throw IOException("Incomplete core pack download ($total != ${spec.bytes})")
                    }
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != spec.sha256.lowercase()) {
                        throw IOException("Core pack SHA-256 mismatch")
                    }
                }
                // Full CRC32C + exhaustive structural validation over mmap'd tempFile (zero heap
                // copy!)
                val verifiedTemp =
                    FileChannel.open(tempFile.toPath(), StandardOpenOption.READ).use { ch ->
                        val mapped = ch.map(FileChannel.MapMode.READ_ONLY, 0L, ch.size())
                        VpackReader.parse(ByteBufferSource(mapped))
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
                atomicReplaceFile(tempFile, targetFile)
                FileChannel.open(targetFile.toPath(), StandardOpenOption.READ).use { ch ->
                    val mapped = ch.map(FileChannel.MapMode.READ_ONLY, 0L, ch.size())
                    VpackReader.openVerified(ByteBufferSource(mapped))
                }
            } finally {
                if (tempFile.exists()) tempFile.delete()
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
            val relativePath =
                bucketsSpec?.resolveBucketPath(normalizedHex)
                    ?: "v1/$baseLang/b/$normalizedHex.vpack"
            getBytes(relativePath = relativePath, maxBytes = MAX_BUCKET_BYTES, allow404 = true)
        }

    private suspend fun executeCancellable(
        request: Request,
        client: OkHttpClient = http,
    ): Response = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        response.close()
                    }
                }
            }
        )
    }

    private suspend fun getBytes(
        relativePath: String,
        maxBytes: Long,
        allow404: Boolean,
    ): ByteArray? {
        val url = buildSafeUrl(relativePath)
        val request = Request.Builder().url(url).get().build()
        executeCancellable(request).use { response ->
            if (allow404 && response.code == 404) return null
            if (!response.isSuccessful) {
                throw IOException("Pronunciation CDN HTTP ${response.code} for $relativePath")
            }
            val body = response.body ?: throw IOException("Empty response body for $relativePath")
            val out = ByteArrayOutputStream()
            body.byteStream().use { input ->
                val buf = ByteArray(16_384)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) {
                        throw IOException("CDN payload exceeded $maxBytes bytes for $relativePath")
                    }
                    out.write(buf, 0, n)
                }
            }
            return out.toByteArray()
        }
    }

    private fun atomicReplaceFile(source: File, target: File) {
        try {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun buildSafeUrl(relativePath: String): String {
        val cleanPath = sanitizeRelativePath(relativePath)
        val full = "$normalizedBaseUrl/$cleanPath"
        validateEndpointUrl(full, allowCleartextLoopback)
        return full
    }

    companion object {
        const val DEFAULT_BASE_URL = PronunciationCatalogParser.DEFAULT_CDN_BASE_URL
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

        internal fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                "%02x".format(it)
            }
    }
}

internal object PronunciationPackDiskOps {
    private val BUCKET_HEX_REGEX = Regex("^[0-9a-f]{2,4}$")

    fun openMmapVerified(file: File): VpackReader {
        val length = file.length()
        if (length < VpackReader.HEADER_BYTES.toLong() || length > Int.MAX_VALUE.toLong()) {
            throw IOException("Invalid .vpack file size: $length")
        }
        val mapped =
            FileChannel.open(file.toPath(), StandardOpenOption.READ).use { channel ->
                channel.map(FileChannel.MapMode.READ_ONLY, 0L, length)
            }
        return VpackReader.openVerified(ByteBufferSource(mapped))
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
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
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
    ): List<PronunciationAudioAttribution> {
        val seen = LinkedHashMap<String, PronunciationAudioAttribution>()
        fun addFromReader(reader: VpackReader) {
            for (speaker in reader.speakers) {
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
                            openMmapVerified(file).also {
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
                                openMmapVerified(file).also {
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
    ): VpackReader? {
        if (!file.isFile) return null
        val parsed = runCatching {
            openMmapVerified(file).also {
                require(it.header.packKind == expectedKind && it.header.language == expectedLang)
            }
        }
            .getOrNull()
        if (parsed == null) file.delete()
        return parsed
    }
}
