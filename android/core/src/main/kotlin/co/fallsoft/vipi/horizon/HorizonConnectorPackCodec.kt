package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.mirror.MirrorPackCodec

data class HorizonPackConnector(
    val id: String,
    val name: String,
    val leftTerrain: String,
    val rightTerrain: String,
    val kind: String,
    val viewBoxW: Float,
    val viewBoxH: Float,
    val groundY: Float,
    val primitives: List<HorizonPackPrimitive>,
    val litPrimitives: List<HorizonPackPrimitive>,
)

data class HorizonResolvedConnector(val connector: HorizonPackConnector, val mirrored: Boolean)

data class HorizonConnectorPack(
    val version: Int,
    val viewBoxW: Float,
    val viewBoxH: Float,
    val groundY: Float,
    val terrains: List<String>,
    val connectors: List<HorizonPackConnector>,
) {
    private val byIdMap: Map<String, HorizonPackConnector> = connectors.associateBy { it.id }

    fun byId(id: String): HorizonPackConnector? = byIdMap[id]

    /**
     * Resolves a physical biome connector for any directed pair `(leftTerrain -> rightTerrain)`.
     * Returns `null` when both sides share the same terrain. Automatically mirrors reverse pairs so
     * `N*(N-1)/2` crafted connectors cover all `N*(N-1)` directed transitions.
     */
    fun resolveConnector(leftTerrain: String, rightTerrain: String): HorizonResolvedConnector? {
        if (leftTerrain == rightTerrain) return null
        val direct = byIdMap["${leftTerrain}__${rightTerrain}"]
        if (direct != null) return HorizonResolvedConnector(direct, mirrored = false)
        val reverse = byIdMap["${rightTerrain}__${leftTerrain}"]
        if (reverse != null) return HorizonResolvedConnector(reverse, mirrored = true)
        return null
    }
}

/**
 * Pure-JVM loader & SHA-256 verifier for `data/horizon/connectors-pack-v1.json.gz`. Fails closed on
 * corrupted gzip, invalid format, or mismatched SHA-256 digest.
 */
object HorizonConnectorPackCodec {
    const val RESOURCE_PATH: String = "/horizon/connectors-pack-v1.json.gz"
    const val MAX_PACK_GZIP_BYTES: Int = 36_864
    const val PACK_V1_SHA256: String =
        "25c0ebdc74ffcc7050a03d5b452a4bf6770588016f274d6c993adf1a5143833a"

    val CONNECTORS_PACK_V1: HorizonConnectorPack by lazy {
        val gz =
            HorizonConnectorPackCodec::class.java.getResourceAsStream(RESOURCE_PATH)?.use {
                it.readBytes()
            } ?: error("Missing Horizon connector pack resource at $RESOURCE_PATH")
        require(gz.size <= MAX_PACK_GZIP_BYTES) {
            "Horizon connector pack gzip size ${gz.size} exceeds $MAX_PACK_GZIP_BYTES"
        }
        val json = HorizonBuildingPackCodec.gunzipUtf8(gz)
        decodePackJson(json, PACK_V1_SHA256)
            ?: error("Failed to verify/decode Horizon connectors-pack-v1.json.gz")
    }

    fun decodePackJson(rawJson: String, expectedSha256: String? = null): HorizonConnectorPack? {
        if (expectedSha256 != null && MirrorPackCodec.sha256Hex(rawJson) != expectedSha256) {
            return null
        }
        val root =
            (CollabJsonValue.parse(rawJson, maxChars = 1_048_576) as? CollabJsonValue.Obj)?.entries
                ?: return null
        if (root["format"]?.asStringOrNull() != "vipi-horizon-connectors-pack-v1") return null
        val version = root["version"]?.asLongOrNull()?.toInt() ?: return null
        val vbW = HorizonBuildingPackCodec.jFloat(root["viewBoxW"]) ?: return null
        val vbH = HorizonBuildingPackCodec.jFloat(root["viewBoxH"]) ?: return null
        val groundY = HorizonBuildingPackCodec.jFloat(root["groundY"]) ?: return null
        val terrainsArr = (root["terrains"] as? CollabJsonValue.Arr)?.items ?: return null
        val terrains = terrainsArr.mapNotNull { it.asStringOrNull() }
        if (terrains.size < 2 || terrains.size != terrainsArr.size) return null
        val rawArr = (root["connectors"] as? CollabJsonValue.Arr)?.items ?: return null
        val parsed = ArrayList<HorizonPackConnector>(rawArr.size)
        for (item in rawArr) {
            parsed += decodeConnector(item) ?: return null
        }
        return HorizonConnectorPack(version, vbW, vbH, groundY, terrains, parsed)
    }

    private fun decodeConnector(value: CollabJsonValue): HorizonPackConnector? {
        val m = (value as? CollabJsonValue.Obj)?.entries ?: return null
        val id = m["id"]?.asStringOrNull() ?: return null
        val name = m["name"]?.asStringOrNull() ?: return null
        val leftTerrain = m["leftTerrain"]?.asStringOrNull() ?: return null
        val rightTerrain = m["rightTerrain"]?.asStringOrNull() ?: return null
        val kind = m["kind"]?.asStringOrNull() ?: return null
        val vbW = HorizonBuildingPackCodec.jFloat(m["viewBoxW"]) ?: 140f
        val vbH = HorizonBuildingPackCodec.jFloat(m["viewBoxH"]) ?: 120f
        val groundY = HorizonBuildingPackCodec.jFloat(m["groundY"]) ?: 72f
        val prims = HorizonBuildingPackCodec.decodePrimitives(m["primitives"]) ?: return null
        if (prims.isEmpty()) return null
        val litPrims = HorizonBuildingPackCodec.decodePrimitives(m["litPrimitives"]) ?: emptyList()
        return HorizonPackConnector(
            id,
            name,
            leftTerrain,
            rightTerrain,
            kind,
            vbW,
            vbH,
            groundY,
            prims,
            litPrims,
        )
    }
}
