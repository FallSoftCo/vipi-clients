package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.mirror.MirrorPackCodec

data class HorizonPlaceSceneShardEntry(
    val shardId: String,
    val resource: String,
    val sha256: String,
    val gzipBytes: Int,
    val maxGzipBytes: Int,
    val sceneCount: Int,
)

data class HorizonPlaceSceneManifest(
    val version: Int,
    val maxShardGzipBytes: Int,
    val shards: Map<String, HorizonPlaceSceneShardEntry>,
    val places: Map<String, String>,
)

/**
 * Backward-compatible sharded Horizon place-scene loader with SHA-256 verification and a bounded
 * LRU shard cache (`maxShards = 3`). Keeps `place-scenes-v1.json.gz` (#001..#044) as the frozen
 * `core` shard while loading regional shards lazily on demand and failing closed on corruption,
 * unknown shard IDs, oversized payloads, or SHA-256 mismatches.
 */
class HorizonPlaceSceneStore(
    val manifest: HorizonPlaceSceneManifest,
    private val maxShards: Int = DEFAULT_MAX_SHARDS,
    private val resourceLoader: (String) -> ByteArray? = ::loadBundledResource,
    private val corePackProvider: () -> HorizonPlaceScenePack = {
        HorizonPlaceScenePackCodec.PLACE_SCENES_V1
    },
) {
    private val lruCache = LinkedHashMap<String, HorizonPlaceScenePack>(maxShards + 1, 0.75f, true)

    val layerOrder: List<String>
        get() = corePackProvider().layerOrder

    fun allPlaceIds(): Set<String> = manifest.places.keys

    @Synchronized fun cachedShardIds(): List<String> = lruCache.keys.toList()

    @Synchronized
    fun clearCache() {
        lruCache.clear()
    }

    fun byId(id: String): HorizonPlaceScene? {
        val shardId = manifest.places[id] ?: return null
        if (shardId == CORE_SHARD_ID) {
            return corePackProvider().byId(id)
        }
        val pack = loadShard(shardId) ?: return null
        return pack.byId(id)
    }

    @Synchronized
    internal fun loadShard(shardId: String): HorizonPlaceScenePack? {
        lruCache[shardId]?.let {
            return it
        }
        val meta = manifest.shards[shardId] ?: return null
        val gz = resourceLoader(meta.resource) ?: return null
        val cap = minOf(meta.maxGzipBytes, HorizonPlaceScenePackCodec.MAX_PACK_GZIP_BYTES)
        if (gz.size > cap) return null
        val json = HorizonBuildingPackCodec.gunzipUtf8(gz)
        val decoded = HorizonPlaceScenePackCodec.decodePackJson(json, meta.sha256) ?: return null
        if (decoded.scenes.size != meta.sceneCount) return null
        if (maxShards > 0) {
            lruCache[shardId] = decoded
            while (lruCache.size > maxShards) {
                val eldest = lruCache.entries.iterator().next().key
                lruCache.remove(eldest)
            }
        }
        return decoded
    }

    companion object {
        const val MANIFEST_RESOURCE_PATH: String = "/horizon/place-scenes-manifest-v1.json"
        const val MANIFEST_V1_SHA256: String =
            "0df374ee7a7da6f180a97c9496f1ac32219d294b2c2c804c6d684959afc128d6"
        const val CORE_SHARD_ID: String = "core"
        const val DEFAULT_MAX_SHARDS: Int = 3
        const val MAX_MANIFEST_BYTES: Int = 262_144

        val DEFAULT: HorizonPlaceSceneStore by lazy {
            val raw =
                loadBundledResource("place-scenes-manifest-v1.json")?.decodeToString()
                    ?: error("Missing Horizon place-scenes manifest at $MANIFEST_RESOURCE_PATH")
            require(raw.toByteArray(Charsets.UTF_8).size <= MAX_MANIFEST_BYTES) {
                "Horizon place-scenes manifest exceeds $MAX_MANIFEST_BYTES bytes"
            }
            val manifest =
                decodeManifestJson(raw, MANIFEST_V1_SHA256)
                    ?: error("Failed to verify/decode place-scenes-manifest-v1.json")
            HorizonPlaceSceneStore(manifest)
        }

        fun loadBundledResource(resourceName: String): ByteArray? {
            if (
                resourceName.isEmpty() ||
                    resourceName.contains('/') ||
                    resourceName.contains('\\') ||
                    resourceName.contains("..")
            ) {
                return null
            }
            return HorizonPlaceSceneStore::class
                .java
                .getResourceAsStream("/horizon/$resourceName")
                ?.use { it.readBytes() }
        }

        fun decodeManifestJson(
            rawJson: String,
            expectedSha256: String? = null,
        ): HorizonPlaceSceneManifest? {
            if (expectedSha256 != null && MirrorPackCodec.sha256Hex(rawJson) != expectedSha256) {
                return null
            }
            val root =
                (CollabJsonValue.parse(rawJson, maxChars = MAX_MANIFEST_BYTES)
                        as? CollabJsonValue.Obj)
                    ?.entries ?: return null
            if (root["format"]?.asStringOrNull() != "vipi-horizon-place-scenes-manifest-v1") {
                return null
            }
            val version = root["version"]?.asLongOrNull()?.toInt() ?: return null
            val maxShardGz = root["maxShardGzipBytes"]?.asLongOrNull()?.toInt() ?: return null
            if (maxShardGz <= 0 || maxShardGz > HorizonPlaceScenePackCodec.MAX_PACK_GZIP_BYTES) {
                return null
            }
            val shardsObj = (root["shards"] as? CollabJsonValue.Obj)?.entries ?: return null
            if (shardsObj.isEmpty()) return null
            val shards = LinkedHashMap<String, HorizonPlaceSceneShardEntry>(shardsObj.size)
            for ((sid, rawMeta) in shardsObj) {
                shards[sid] = decodeShardEntry(sid, rawMeta) ?: return null
            }
            val placesObj = (root["places"] as? CollabJsonValue.Obj)?.entries ?: return null
            if (placesObj.isEmpty()) return null
            val places = LinkedHashMap<String, String>(placesObj.size)
            for ((pid, rawSid) in placesObj) {
                val sid = rawSid.asStringOrNull() ?: return null
                if (!shards.containsKey(sid)) return null
                places[pid] = sid
            }
            return HorizonPlaceSceneManifest(version, maxShardGz, shards, places)
        }

        private fun decodeShardEntry(
            sid: String,
            rawMeta: CollabJsonValue,
        ): HorizonPlaceSceneShardEntry? {
            val m = (rawMeta as? CollabJsonValue.Obj)?.entries ?: return null
            val resource = m["resource"]?.asStringOrNull() ?: return null
            if (resource.isEmpty() || resource.contains('/') || resource.contains("..")) {
                return null
            }
            val sha = m["sha256"]?.asStringOrNull() ?: return null
            if (sha.length != 64) return null
            val gzBytes = m["gzipBytes"]?.asLongOrNull()?.toInt() ?: return null
            val cap = m["maxGzipBytes"]?.asLongOrNull()?.toInt() ?: return null
            val count = m["sceneCount"]?.asLongOrNull()?.toInt() ?: return null
            if (gzBytes <= 0 || gzBytes > cap || count <= 0) return null
            return HorizonPlaceSceneShardEntry(sid, resource, sha, gzBytes, cap, count)
        }
    }
}
