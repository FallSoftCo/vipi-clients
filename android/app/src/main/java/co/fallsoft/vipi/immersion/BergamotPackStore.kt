package co.fallsoft.vipi.immersion

import android.content.Context
import android.net.ConnectivityManager
import co.fallsoft.vipi.core.suspendRunCatching
import com.google.android.play.core.assetpacks.AssetPackException
import com.google.android.play.core.assetpacks.AssetPackManager
import com.google.android.play.core.assetpacks.AssetPackManagerFactory
import com.google.android.play.core.assetpacks.AssetPackState
import com.google.android.play.core.assetpacks.AssetPackStateUpdateListener
import com.google.android.play.core.assetpacks.model.AssetPackErrorCode
import com.google.android.play.core.assetpacks.model.AssetPackStatus
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Process-scoped context bridge seeded by [co.fallsoft.vipi.app.VipiApplication.onCreate]. */
internal object BergamotRuntimeContext {
    @Volatile
    var appContext: Context? = null
        private set

    fun init(context: Context) {
        if (appContext == null) {
            val app = context.applicationContext
            appContext = app
            BergamotDemotionState.warmAsync(app)
        }
    }
}

internal enum class BergamotPackFailureKind {
    DISTRIBUTION_UNAVAILABLE,
    WIFI_REQUIRED,
    NETWORK,
    STORAGE,
    CANCELED,
    FAILED,
}

internal class BergamotPackException(
    val kind: BergamotPackFailureKind,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

internal data class ResolvedBergamotDirection(
    val modelPath: String,
    val srcVocabPath: String,
    val trgVocabPath: String,
    val lexPath: String?,
)

/** Abstraction for Bergamot Play Asset Delivery pack discovery, download, and removal. */
internal interface BergamotPackRepository {
    fun isInstalled(code: String): Boolean

    fun installedCodes(candidates: Collection<String>): Set<String>

    fun resolveDirection(code: String, enToXx: Boolean): ResolvedBergamotDirection?

    suspend fun download(code: String, cellularAllowed: Boolean)

    suspend fun remove(code: String)
}

/**
 * On-demand Play Asset Delivery (`com.google.android.play:asset-delivery:2.3.0`) store for Vipi's
 * 56 Mozilla Firefox Translations v3.0 (Bergamot, MPL-2.0) language packs.
 *
 * Ownership: Resolves Play-managed read-only asset pack directories (`getPackLocation`) and
 * app-private verified fixtures (`noBackupFilesDir/bergamot/<code>/`), enforces Vipi's Wi-Fi vs.
 * cellular consent before and during downloads, and removes packs cleanly on user request.
 * Security/failure invariants: Strictly offline during [isInstalled] and [resolveDirection];
 * canonical-path confinement and byte-size checks run on every resolution, with full SHA-256
 * verification for app-private packs.
 */
internal class PlayAssetBergamotPackStore
internal constructor(
    private val managerProvider: () -> AssetPackManager,
    private val manifestProvider: () -> BergamotManifest,
    private val networkProvider: () -> PackNetwork,
    private val networkFlowProvider: () -> Flow<PackNetwork>?,
    private val privateBaseDirProvider: () -> File,
) : BergamotPackRepository {
    constructor(
        context: Context
    ) : this(
        managerProvider = { AssetPackManagerFactory.getInstance(context.applicationContext) },
        manifestProvider = { loadManifest(context.applicationContext) },
        networkProvider = { currentPackNetwork(context.applicationContext) },
        networkFlowProvider = {
            context.applicationContext
                .getSystemService(ConnectivityManager::class.java)
                ?.let(::packNetworks)
        },
        privateBaseDirProvider = { context.applicationContext.noBackupFilesDir },
    )

    private val manager: AssetPackManager by lazy { managerProvider() }
    private val manifest: BergamotManifest by lazy { manifestProvider() }
    private val verifiedPrivateDigests = ConcurrentHashMap<String, String>()

    override fun isInstalled(code: String): Boolean = resolveVerifiedPackRoot(code) != null

    override fun installedCodes(candidates: Collection<String>): Set<String> =
        candidates
            .map(::canonicalLanguageTag)
            .filter { it in BergamotCatalog.SUPPORTED_CODES && isInstalled(it) }
            .toSet()

    override fun resolveDirection(code: String, enToXx: Boolean): ResolvedBergamotDirection? {
        val canonical = canonicalLanguageTag(code)
        val spec = manifest.languages[canonical] ?: return null
        val packRoot = resolveVerifiedPackRoot(canonical) ?: return null
        val dirKey = if (enToXx) "en_to_xx" else "xx_to_en"
        val dirSpec = if (enToXx) spec.enToXx else spec.xxToEn
        val dir = safeChildDir(packRoot, dirKey) ?: return null
        val model = safeChildFile(dir, dirSpec.modelFile.name) ?: return null
        val srcVocab = safeChildFile(dir, dirSpec.srcVocabFile.name) ?: return null
        val trgVocab = safeChildFile(dir, dirSpec.trgVocabFile.name) ?: return null
        val lex = dirSpec.lexFile?.let { safeChildFile(dir, it.name) ?: return null }
        return ResolvedBergamotDirection(
            modelPath = model.absolutePath,
            srcVocabPath = srcVocab.absolutePath,
            trgVocabPath = trgVocab.absolutePath,
            lexPath = lex?.absolutePath,
        )
    }

    override suspend fun download(code: String, cellularAllowed: Boolean) {
        val canonical = canonicalLanguageTag(code)
        val spec =
            withContext(Dispatchers.IO) { manifest.languages[canonical] }
                ?: throw BergamotPackException(
                    BergamotPackFailureKind.DISTRIBUTION_UNAVAILABLE,
                    "No Bergamot pack defined for '$canonical'",
                )
        if (withContext(Dispatchers.IO) { isInstalled(canonical) }) return

        val network = networkProvider()
        if (!network.connected) {
            throw BergamotPackException(
                BergamotPackFailureKind.NETWORK,
                "Internet connection required to download ${spec.packName}",
            )
        }
        if (!cellularAllowed && !network.wifi) {
            throw BergamotPackException(
                BergamotPackFailureKind.WIFI_REQUIRED,
                "Wi-Fi required to download ${spec.packName}",
            )
        }

        val packName = spec.packName
        val completion = CompletableDeferred<Unit>()

        val activeManager =
            try {
                manager
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                throw BergamotPackException(
                    BergamotPackFailureKind.DISTRIBUTION_UNAVAILABLE,
                    "Play Asset Delivery unavailable on this device: ${error.message}",
                    error,
                )
            }

        fun handleState(state: AssetPackState, fromFetchResult: Boolean = false) {
            if (state.name() != packName || completion.isCompleted) return
            when (state.status()) {
                AssetPackStatus.COMPLETED -> completion.complete(Unit)
                AssetPackStatus.FAILED ->
                    completion.completeExceptionally(
                        mapErrorCode(state.errorCode(), "Play Asset Delivery failed for $packName")
                    )
                AssetPackStatus.CANCELED ->
                    completion.completeExceptionally(
                        BergamotPackException(
                            BergamotPackFailureKind.CANCELED,
                            "Download canceled for $packName",
                        )
                    )
                AssetPackStatus.WAITING_FOR_WIFI,
                AssetPackStatus.REQUIRES_USER_CONFIRMATION -> {
                    suspendRunCatching { activeManager.cancel(listOf(packName)) }
                    completion.completeExceptionally(
                        BergamotPackException(
                            if (!cellularAllowed) BergamotPackFailureKind.WIFI_REQUIRED
                            else BergamotPackFailureKind.FAILED,
                            "Play Asset Delivery paused awaiting Wi-Fi or confirmation for $packName",
                        )
                    )
                }
                AssetPackStatus.UNKNOWN,
                AssetPackStatus.NOT_INSTALLED -> {
                    val codeVal = state.errorCode()
                    val error =
                        if (codeVal != AssetPackErrorCode.NO_ERROR) {
                            mapErrorCode(codeVal, "Play Asset Delivery unavailable for $packName")
                        } else if (fromFetchResult) {
                            BergamotPackException(
                                BergamotPackFailureKind.DISTRIBUTION_UNAVAILABLE,
                                "Play Asset Delivery returned status ${state.status()} for $packName",
                            )
                        } else {
                            return
                        }
                    completion.completeExceptionally(error)
                }
                else -> Unit
            }
        }

        val listener = AssetPackStateUpdateListener { state -> handleState(state) }

        coroutineScope {
            var listenerRegistered = false
            var wifiGuardJob: Job? = null
            try {
                try {
                    activeManager.registerListener(listener)
                    listenerRegistered = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    throw BergamotPackException(
                        BergamotPackFailureKind.DISTRIBUTION_UNAVAILABLE,
                        "Play Asset Delivery unavailable on this device: ${error.message}",
                        error,
                    )
                }

                if (!cellularAllowed) {
                    val flow = networkFlowProvider()
                    if (flow != null) {
                        wifiGuardJob =
                            launch(Dispatchers.IO) {
                                flow.collect { current ->
                                    if (!current.wifi && !completion.isCompleted) {
                                        suspendRunCatching {
                                            activeManager.cancel(listOf(packName))
                                        }
                                        completion.completeExceptionally(
                                            BergamotPackException(
                                                BergamotPackFailureKind.WIFI_REQUIRED,
                                                "Wi-Fi connection lost during download of $packName",
                                            )
                                        )
                                    }
                                }
                            }
                    }
                }

                val states =
                    try {
                        activeManager.fetch(listOf(packName)).await()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: AssetPackException) {
                        throw mapErrorCode(
                            error.errorCode,
                            "Play Asset Delivery fetch failed for $packName",
                            error,
                        )
                    } catch (error: Exception) {
                        throw BergamotPackException(
                            BergamotPackFailureKind.DISTRIBUTION_UNAVAILABLE,
                            "Play Asset Delivery fetch unavailable for $packName: ${error.message}",
                            error,
                        )
                    }
                val initialState = states.packStates()[packName]
                if (initialState == null) {
                    completion.completeExceptionally(
                        BergamotPackException(
                            BergamotPackFailureKind.DISTRIBUTION_UNAVAILABLE,
                            "Play Asset Delivery returned no pack state for $packName",
                        )
                    )
                } else {
                    handleState(initialState, fromFetchResult = true)
                }
                completion.await()
            } catch (cancelled: CancellationException) {
                suspendRunCatching { activeManager.cancel(listOf(packName)) }
                throw cancelled
            } finally {
                wifiGuardJob?.cancel()
                if (listenerRegistered) {
                    suspendRunCatching { activeManager.unregisterListener(listener) }
                }
            }
        }

        if (!withContext(Dispatchers.IO) { isInstalled(canonical) }) {
            throw BergamotPackException(
                BergamotPackFailureKind.FAILED,
                "Play Asset Delivery completed for $packName, but verified pack files were not found",
            )
        }
    }

    override suspend fun remove(code: String) =
        withContext(Dispatchers.IO) {
            val canonical = canonicalLanguageTag(code)
            val spec = manifest.languages[canonical] ?: return@withContext
            suspendRunCatching { manager.cancel(listOf(spec.packName)) }
            val padInstalled = suspendRunCatching {
                manager.getPackLocation(spec.packName) != null
            }
                .getOrDefault(false)
            if (padInstalled) {
                manager.removePack(spec.packName).await()
            }
            val privateDir = privatePackDir(canonical)
            val cachePrefix =
                suspendRunCatching { privateDir.canonicalPath }
                    .getOrDefault(privateDir.absolutePath) + File.separator
            if (privateDir.exists()) {
                privateDir.deleteRecursively()
            }
            verifiedPrivateDigests.keys.removeIf { it.startsWith(cachePrefix) }
        }

    private fun resolveVerifiedPackRoot(code: String): File? {
        val canonical = canonicalLanguageTag(code)
        val spec = manifest.languages[canonical] ?: return null

        val padAssets = runCatching {
            manager.getPackLocation(spec.packName)?.assetsPath()
        }
            .getOrNull()
        if (!padAssets.isNullOrBlank()) {
            val padRoot = runCatching { File(padAssets).canonicalFile }.getOrNull()
            if (padRoot != null) {
                val candidate = File(padRoot, "bergamot/$canonical")
                if (verifyPackDirectory(candidate, padRoot, spec, verifySha256 = false)) {
                    return candidate.canonicalFile
                }
            }
        }

        val privateBase = runCatching { privateBaseDirProvider().canonicalFile }.getOrNull()
        if (privateBase != null) {
            val privateDir = privatePackDir(canonical)
            if (
                privateDir.isDirectory &&
                    verifyPackDirectory(privateDir, privateBase, spec, verifySha256 = true)
            ) {
                return privateDir.canonicalFile
            }
        }
        return null
    }

    private fun privatePackDir(canonical: String): File =
        File(privateBaseDirProvider(), "bergamot/$canonical")

    private fun verifyPackDirectory(
        packRoot: File,
        allowedAncestor: File,
        spec: BergamotLanguageSpec,
        verifySha256: Boolean,
    ): Boolean {
        val canonicalRoot = runCatching { packRoot.canonicalFile }.getOrNull() ?: return false
        val ancestorPath = allowedAncestor.path + File.separator
        if (!canonicalRoot.isDirectory || !canonicalRoot.path.startsWith(ancestorPath)) {
            return false
        }
        for ((dirKey, dirSpec) in listOf("en_to_xx" to spec.enToXx, "xx_to_en" to spec.xxToEn)) {
            val dir = safeChildDir(canonicalRoot, dirKey) ?: return false
            for (fileSpec in dirSpec.files) {
                val target = safeChildFile(dir, fileSpec.name) ?: return false
                if (!target.isFile || target.length() != fileSpec.decompressedBytes) return false
                if (verifySha256) {
                    val cacheKey = "${target.path}|${target.length()}|${target.lastModified()}"
                    val digest = verifiedPrivateDigests[cacheKey] ?: sha256Hex(target)
                    if (digest != fileSpec.decompressedSha256) return false
                    verifiedPrivateDigests[cacheKey] = digest
                }
            }
        }
        return true
    }

    private fun safeChildDir(parent: File, childName: String): File? {
        if (
            childName.isBlank() ||
                childName.contains('/') ||
                childName.contains('\\') ||
                childName == ".."
        ) {
            return null
        }
        val parentCanonical = runCatching { parent.canonicalFile }.getOrNull() ?: return null
        val childCanonical =
            runCatching { File(parentCanonical, childName).canonicalFile }.getOrNull()
                ?: return null
        return if (childCanonical.isDirectory && childCanonical.parentFile == parentCanonical) {
            childCanonical
        } else {
            null
        }
    }

    private fun safeChildFile(parent: File, childName: String): File? {
        if (
            childName.isBlank() ||
                childName.contains('/') ||
                childName.contains('\\') ||
                childName == ".."
        ) {
            return null
        }
        val parentCanonical = runCatching { parent.canonicalFile }.getOrNull() ?: return null
        val childCanonical =
            runCatching { File(parentCanonical, childName).canonicalFile }.getOrNull()
                ?: return null
        return if (childCanonical.parentFile == parentCanonical) childCanonical else null
    }

    companion object {
        @Volatile private var sharedInstance: PlayAssetBergamotPackStore? = null

        fun defaultOrNull(
            context: Context? = BergamotRuntimeContext.appContext
        ): BergamotPackRepository? {
            val app = context?.applicationContext ?: return null
            BergamotRuntimeContext.init(app)
            return sharedInstance
                ?: synchronized(this) {
                    sharedInstance ?: PlayAssetBergamotPackStore(app).also { sharedInstance = it }
                }
        }

        private fun mapErrorCode(
            errorCode: Int,
            message: String,
            cause: Throwable? = null,
        ): BergamotPackException {
            val kind =
                when (errorCode) {
                    AssetPackErrorCode.APP_UNAVAILABLE,
                    AssetPackErrorCode.PACK_UNAVAILABLE,
                    AssetPackErrorCode.API_NOT_AVAILABLE,
                    AssetPackErrorCode.APP_NOT_OWNED,
                    AssetPackErrorCode.ACCESS_DENIED,
                    AssetPackErrorCode.UNRECOGNIZED_INSTALLATION,
                    AssetPackErrorCode.INTERNAL_ERROR ->
                        BergamotPackFailureKind.DISTRIBUTION_UNAVAILABLE
                    AssetPackErrorCode.NETWORK_ERROR -> BergamotPackFailureKind.NETWORK
                    AssetPackErrorCode.INSUFFICIENT_STORAGE -> BergamotPackFailureKind.STORAGE
                    else -> BergamotPackFailureKind.FAILED
                }
            return BergamotPackException(kind, "$message (code=$errorCode)", cause)
        }

        private fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        internal fun loadManifest(context: Context): BergamotManifest {
            val raw =
                context.assets.open(BergamotCatalog.MANIFEST_ASSET_PATH).bufferedReader().use {
                    it.readText()
                }
            return parseManifestJson(raw)
        }

        internal fun parseManifestJson(raw: String): BergamotManifest {
            val root = JSONObject(raw)
            val schema = root.getString("schema")
            require(schema == BergamotCatalog.MANIFEST_SCHEMA) {
                "Unsupported Bergamot manifest schema: $schema"
            }
            val license = root.getString("license")
            val array = root.getJSONArray("languages")
            val map = LinkedHashMap<String, BergamotLanguageSpec>(array.length())
            for (i in 0 until array.length()) {
                val row = array.getJSONObject(i)
                val vipiCode = row.getString("vipi_code")
                val directions = row.getJSONObject("directions")
                map[vipiCode] =
                    BergamotLanguageSpec(
                        vipiCode = vipiCode,
                        mozillaCode = row.getString("mozilla_code"),
                        nameEn = row.getString("name_en"),
                        packName = row.getString("pack_name"),
                        compressedBytes = row.getLong("compressed_bytes"),
                        decompressedBytes = row.getLong("decompressed_bytes"),
                        enToXx = parseDirection(directions.getJSONObject("en_to_xx")),
                        xxToEn = parseDirection(directions.getJSONObject("xx_to_en")),
                    )
            }
            return BergamotManifest(schema = schema, license = license, languages = map)
        }

        private fun parseDirection(obj: JSONObject): BergamotDirectionSpec {
            val filesArr = obj.getJSONArray("files")
            val files = ArrayList<BergamotFileSpec>(filesArr.length())
            for (i in 0 until filesArr.length()) {
                val f = filesArr.getJSONObject(i)
                files +=
                    BergamotFileSpec(
                        fileType = f.getString("file_type"),
                        name = f.getString("name"),
                        decompressedBytes = f.getLong("decompressed_bytes"),
                        decompressedSha256 = f.getString("decompressed_sha256").lowercase(),
                    )
            }
            return BergamotDirectionSpec(
                source = obj.getString("source"),
                target = obj.getString("target"),
                version = obj.getString("version"),
                architecture = obj.getString("architecture"),
                files = files,
            )
        }
    }
}
