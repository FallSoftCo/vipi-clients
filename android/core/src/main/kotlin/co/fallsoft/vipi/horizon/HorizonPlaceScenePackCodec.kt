package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.mirror.MirrorPackCodec

data class HorizonPlaceScene(
    val id: String,
    val name: String,
    val subtitle: String,
    val viewBoxW: Float,
    val viewBoxH: Float,
    val groundY: Float,
    val layers: Map<String, List<HorizonPackPrimitive>>,
) {
    fun layerPrimitives(name: String): List<HorizonPackPrimitive> = layers[name] ?: emptyList()

    fun totalPrimitives(): Int = layers.values.sumOf { it.size }
}

data class HorizonPlaceScenePack(
    val version: Int,
    val viewBoxW: Float,
    val viewBoxH: Float,
    val groundY: Float,
    val layerOrder: List<String>,
    val scenes: List<HorizonPlaceScene>,
) {
    private val byIdMap: Map<String, HorizonPlaceScene> = scenes.associateBy { it.id }

    fun byId(id: String): HorizonPlaceScene? = byIdMap[id]
}

/**
 * Pure-JVM loader & SHA-256 verifier for `data/horizon/place-scenes-v1.json.gz`. Stores
 * individually hand-crafted multi-layer lineless gouache place scenes (1-by-1 pipeline) with zero
 * Kotlin/Swift LOC bloat and fails closed on corruption, bad schema, or SHA-256 mismatch.
 */
object HorizonPlaceScenePackCodec {
    const val RESOURCE_PATH: String = "/horizon/place-scenes-v1.json.gz"
    const val MAX_PACK_GZIP_BYTES: Int = 1_048_576
    const val PACK_V1_SHA256: String =
        "fdaf33752d375a75e604a923c4247dc1332b3a76c9de0fecd5e6a5eb6f3963e9"

    val PLACE_SCENES_V1: HorizonPlaceScenePack by lazy {
        val gz =
            HorizonPlaceScenePackCodec::class.java.getResourceAsStream(RESOURCE_PATH)?.use {
                it.readBytes()
            } ?: error("Missing Horizon place-scenes pack resource at $RESOURCE_PATH")
        require(gz.size <= MAX_PACK_GZIP_BYTES) {
            "Horizon place-scenes gzip size ${gz.size} exceeds $MAX_PACK_GZIP_BYTES"
        }
        val json = HorizonBuildingPackCodec.gunzipUtf8(gz)
        decodePackJson(json, PACK_V1_SHA256)
            ?: error("Failed to verify/decode Horizon place-scenes-v1.json.gz")
    }

    fun decodePackJson(rawJson: String, expectedSha256: String? = null): HorizonPlaceScenePack? {
        if (expectedSha256 != null && MirrorPackCodec.sha256Hex(rawJson) != expectedSha256) {
            return null
        }
        val root =
            (CollabJsonValue.parse(rawJson, maxChars = 4_194_304) as? CollabJsonValue.Obj)?.entries
                ?: return null
        if (root["format"]?.asStringOrNull() != "vipi-horizon-place-scenes-v1") return null
        val version = root["version"]?.asLongOrNull()?.toInt() ?: return null
        val vbW = HorizonBuildingPackCodec.jFloat(root["viewBoxW"]) ?: return null
        val vbH = HorizonBuildingPackCodec.jFloat(root["viewBoxH"]) ?: return null
        val groundY = HorizonBuildingPackCodec.jFloat(root["groundY"]) ?: return null
        val orderArr = (root["layerOrder"] as? CollabJsonValue.Arr)?.items ?: return null
        val layerOrder = orderArr.mapNotNull { it.asStringOrNull() }
        if (layerOrder.isEmpty() || layerOrder.size != orderArr.size) return null
        val scenesArr = (root["scenes"] as? CollabJsonValue.Arr)?.items ?: return null
        if (scenesArr.isEmpty()) return null
        val parsed = ArrayList<HorizonPlaceScene>(scenesArr.size)
        for (item in scenesArr) {
            parsed += decodeScene(item, layerOrder) ?: return null
        }
        return HorizonPlaceScenePack(version, vbW, vbH, groundY, layerOrder, parsed)
    }

    private fun decodeScene(
        value: CollabJsonValue,
        layerOrder: List<String>,
    ): HorizonPlaceScene? {
        val m = (value as? CollabJsonValue.Obj)?.entries ?: return null
        val id = m["id"]?.asStringOrNull() ?: return null
        val name = m["name"]?.asStringOrNull() ?: return null
        val subtitle = m["subtitle"]?.asStringOrNull() ?: ""
        val vbW = HorizonBuildingPackCodec.jFloat(m["viewBoxW"]) ?: 960f
        val vbH = HorizonBuildingPackCodec.jFloat(m["viewBoxH"]) ?: 320f
        val groundY = HorizonBuildingPackCodec.jFloat(m["groundY"]) ?: 232f
        val layersObj = (m["layers"] as? CollabJsonValue.Obj)?.entries ?: return null
        val decoded = LinkedHashMap<String, List<HorizonPackPrimitive>>(layerOrder.size)
        var total = 0
        for (layerName in layerOrder) {
            val rawLayer = layersObj[layerName] ?: continue
            val prims = HorizonBuildingPackCodec.decodePrimitives(rawLayer) ?: return null
            decoded[layerName] = prims
            total += prims.size
        }
        if (total == 0) return null
        return HorizonPlaceScene(id, name, subtitle, vbW, vbH, groundY, decoded)
    }
}
