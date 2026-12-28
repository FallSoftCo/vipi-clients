package co.fallsoft.vipi.immersion

import android.content.Context
import android.util.Log
import co.fallsoft.vipi.core.slang.SlangCatalog
import java.io.FileNotFoundException

/**
 * Loads and caches the bundled `slang/slang-catalog-v1.json` asset manifest.
 *
 * Fails open to [SlangCatalog.empty] when packs have not yet been compiled into the build so
 * translation gracefully falls through to Tier 0/1/2 NMT.
 */
internal object SlangCatalogLoader {
    private const val TAG = "VipiSlang"
    private val lock = Any()

    @Volatile private var cached: SlangCatalog? = null

    fun load(context: Context): SlangCatalog {
        cached?.let {
            return it
        }
        synchronized(lock) {
            cached?.let {
                return it
            }
            val loaded =
                try {
                    val raw =
                        context.applicationContext.assets
                            .open(SlangCatalog.CATALOG_ASSET_PATH)
                            .bufferedReader()
                            .use { it.readText() }
                    parseOrEmpty(raw)
                } catch (_: FileNotFoundException) {
                    SlangCatalog.empty()
                } catch (error: Exception) {
                    logWarn("Failed to read slang catalog asset: ${error.javaClass.simpleName}")
                    SlangCatalog.empty()
                }
            cached = loaded
            return loaded
        }
    }

    internal fun parseOrEmpty(raw: String): SlangCatalog {
        if (raw.isBlank()) return SlangCatalog.empty()
        return try {
            SlangCatalog.parse(raw)
        } catch (error: IllegalArgumentException) {
            logWarn("Invalid slang catalog JSON: ${error.message}")
            SlangCatalog.empty()
        }
    }

    internal fun logWarn(message: String) {
        try {
            Log.w(TAG, message)
        } catch (error: RuntimeException) {
            if (error.message?.contains("not mocked") == true) {
                System.err.println("[$TAG] $message")
            } else {
                throw error
            }
        }
    }

    internal fun resetCacheForTest() {
        synchronized(lock) { cached = null }
    }
}
