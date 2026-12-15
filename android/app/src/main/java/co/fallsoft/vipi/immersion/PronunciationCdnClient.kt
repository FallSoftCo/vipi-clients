package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.ByteBufferSource
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackBloomFilter
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackReader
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
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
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
import org.json.JSONObject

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
 * - Never transmits user text, lemmas, search tokens, or account identifiers in URLs or headers.
 * - Verifies SHA-256 and `VpackReader` CRC32C/license allowlist before atomically publishing files.
 */
internal data class PronunciationCorePackSpec(
    val path: String,
    val bytes: Long,
    val sha256: String,
    val terms: Int,
    val clips: Int,
    val speakers: Int,
)

internal data class PronunciationBucketsSpec(val numBuckets: Int, val urlTemplate: String)

internal data class PronunciationBloomSpec(val path: String, val bytes: Long, val sha256: String)

internal data class PronunciationLanguageManifest(
    val language: String,
    val packRevision: Long,
    val corePack: PronunciationCorePackSpec,
    val buckets: PronunciationBucketsSpec,
    val bloom: PronunciationBloomSpec?,
)

internal data class PronunciationCatalogManifest(
    val schemaVersion: Int,
    val cdnBaseUrl: String,
    val languages: Map<String, PronunciationLanguageManifest>,
) {
    companion object {
        fun parse(jsonText: String): PronunciationCatalogManifest {
            val root = JSONObject(jsonText)
            val version = root.optInt("schema_version", 0)
            require(version == 1) { "Unsupported pronunciation catalog schema_version=$version" }
            val cdnBase =
                root
                    .optString("cdn_base_url", PronunciationCdnClient.DEFAULT_BASE_URL)
                    .trim()
                    .trimEnd('/')
            val arr = root.getJSONArray("languages")
            val byLang = LinkedHashMap<String, PronunciationLanguageManifest>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val lang = PronunciationTextNormalizer.canonicalizeLanguage(obj.getString("lang"))
                require(PronunciationCdnClient.isSafeLangCode(lang)) {
                    "Invalid catalog language code: $lang"
                }
                val packRev = obj.optLong("pack_rev", 1L)
                val core = obj.getJSONObject("core_pack")
                val corePath = PronunciationCdnClient.sanitizeRelativePath(core.getString("path"))
                val coreSha = core.getString("sha256").trim().lowercase()
                require(PronunciationCdnClient.isValidSha256Hex(coreSha)) {
                    "Invalid core pack sha256 for $lang"
                }
                val coreBytes = core.getLong("bytes")
                require(coreBytes in 64L..PronunciationCdnClient.MAX_CORE_PACK_BYTES) {
                    "Core pack size out of bounds for $lang: $coreBytes"
                }

                val bucketsObj = obj.getJSONObject("buckets")
                val numBuckets = bucketsObj.getInt("num_buckets")
                require(numBuckets in 1..65_536 && (numBuckets and (numBuckets - 1)) == 0) {
                    "Invalid bucket count for $lang: $numBuckets"
                }
                val urlTemplate =
                    PronunciationCdnClient.sanitizeRelativePath(
                        bucketsObj.getString("url_template")
                    )

                val bloomSpec =
                    obj.optJSONObject("bloom")?.let { b ->
                        val bPath = PronunciationCdnClient.sanitizeRelativePath(b.getString("path"))
                        val bBytes = b.getLong("bytes")
                        val bSha = b.getString("sha256").trim().lowercase()
                        require(bBytes in 16L..PronunciationCdnClient.MAX_BLOOM_BYTES) {
                            "Bloom size out of bounds for $lang: $bBytes"
                        }
                        require(PronunciationCdnClient.isValidSha256Hex(bSha)) {
                            "Invalid bloom sha256 for $lang"
                        }
                        PronunciationBloomSpec(path = bPath, bytes = bBytes, sha256 = bSha)
                    }

                byLang[lang] =
                    PronunciationLanguageManifest(
                        language = lang,
                        packRevision = packRev,
                        corePack =
                            PronunciationCorePackSpec(
                                path = corePath,
                                bytes = coreBytes,
                                sha256 = coreSha,
                                terms = core.optInt("terms", 0),
                                clips = core.optInt("clips", 0),
                                speakers = core.optInt("speakers", 0),
                            ),
                        buckets =
                            PronunciationBucketsSpec(
                                numBuckets = numBuckets,
                                urlTemplate = urlTemplate,
                            ),
                        bloom = bloomSpec,
                    )
            }
            return PronunciationCatalogManifest(
                schemaVersion = version,
                cdnBaseUrl = cdnBase,
                languages = byLang,
            )
        }
    }
}

internal class PronunciationCdnClient(
    baseUrl: String = DEFAULT_BASE_URL,
    private val allowCleartextLoopback: Boolean = false,
    private val http: OkHttpClient =
        VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = allowCleartextLoopback),
) {
    private val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')

    init {
        validateEndpointUrl(normalizedBaseUrl, allowCleartextLoopback)
    }

    suspend fun fetchCatalog(): PronunciationCatalogManifest =
        withContext(Dispatchers.IO) {
            val bytes =
                getBytes(
                    relativePath = "v1/catalog-v1.json",
                    maxBytes = MAX_CATALOG_BYTES,
                    allow404 = false,
                ) ?: throw IOException("Catalog manifest missing")
            PronunciationCatalogManifest.parse(bytes.toString(Charsets.UTF_8))
        }

    suspend fun downloadVerifiedCorePack(
        language: String,
        spec: PronunciationCorePackSpec,
        targetFile: File,
        onProgress: (Float) -> Unit = {},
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
                executeCancellable(request).use { response ->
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
                atomicReplaceFile(tempFile, targetFile)
                FileChannel.open(targetFile.toPath(), StandardOpenOption.READ).use { ch ->
                    val mapped = ch.map(FileChannel.MapMode.READ_ONLY, 0L, ch.size())
                    VpackReader.openVerified(ByteBufferSource(mapped))
                }
            } finally {
                if (tempFile.exists()) tempFile.delete()
            }
        }

    suspend fun fetchBloomFilter(spec: PronunciationBloomSpec): ByteArray =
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

    suspend fun fetchBucket(language: String, bucketHex: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
            require(isSafeLangCode(baseLang)) { "Invalid language code: $language" }
            val normalizedHex = bucketHex.trim().lowercase()
            require(BUCKET_HEX_PATTERN.matches(normalizedHex)) {
                "Invalid bucket hex id: $bucketHex"
            }
            getBytes(
                relativePath = "v1/$baseLang/b/$normalizedHex.vpack",
                maxBytes = MAX_BUCKET_BYTES,
                allow404 = true,
            )
        }

    private suspend fun executeCancellable(request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = http.newCall(request)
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
        const val DEFAULT_BASE_URL = "https://voices.vipi.app"
        const val MAX_CATALOG_BYTES = 512L * 1024L
        const val MAX_BLOOM_BYTES = 4L * 1024L * 1024L
        const val MAX_BUCKET_BYTES = 2L * 1024L * 1024L
        const val MAX_CORE_PACK_BYTES = 25L * 1024L * 1024L

        private val LANG_CODE_PATTERN = Regex("^[a-z]{2,8}$")
        private val BUCKET_HEX_PATTERN = Regex("^[0-9a-f]{2,4}$")
        private val SHA256_PATTERN = Regex("^[0-9a-f]{64}$")

        internal fun isSafeLangCode(code: String): Boolean = LANG_CODE_PATTERN.matches(code)

        internal fun isValidSha256Hex(value: String): Boolean = SHA256_PATTERN.matches(value)

        internal fun sanitizeRelativePath(path: String): String {
            val trimmed = path.trim().trimStart('/')
            require(
                trimmed.isNotEmpty() &&
                    !trimmed.contains("..") &&
                    !trimmed.contains('\\') &&
                    !trimmed.contains('?') &&
                    !trimmed.contains('#') &&
                    !trimmed.contains("://")
            ) {
                "Unsafe CDN relative path: $path"
            }
            return trimmed
        }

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
