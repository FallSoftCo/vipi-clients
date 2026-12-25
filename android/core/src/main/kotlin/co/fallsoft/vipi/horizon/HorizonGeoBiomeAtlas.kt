package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.mirror.MirrorPackCodec
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Raw hierarchical place node stored compactly inside `world-geo-biomes-v1.json.gz`. */
data class HorizonGeoBiomeNode(
    val id: String,
    val name: String,
    val tier: Int,
    val lat: Double,
    val lon: Double,
    val radiusKm: Double,
    val parentId: String? = null,
    val utcOffsetMin: Int? = null,
    val baseBiome: HorizonWorldBiome? = null,
    val densityOverride: Float? = null,
    val paletteTintHex: String? = null,
    val signatureBuildings: List<String> = emptyList(),
    val backdropMotif: String? = null,
    val foregroundSurface: String? = null,
)

/** Resolved place biome produced by cascading `Tier 0 -> Tier 1 -> Tier 2 -> Tier 3` overrides. */
data class HorizonResolvedPlaceBiome(
    val id: String,
    val name: String,
    val tier: Int,
    val breadcrumb: List<String>,
    val lat: Double,
    val lon: Double,
    val utcOffsetMinutes: Int,
    val baseBiome: HorizonWorldBiome,
    val effectiveDensity: Float,
    val paletteTintHex: String,
    val signatureBuildings: List<String>,
    val backdropMotif: String,
    val foregroundSurface: String,
)

/** Pure weighted zone descriptor used by `HorizonBiomeBlender` & `HorizonFlattenedWorldPainter`. */
data class HorizonBiomeBlendZone(
    val xFrac: Float,
    val place: HorizonResolvedPlaceBiome,
    val utcOffsetMinutes: Int = place.utcOffsetMinutes,
)

data class HorizonBiomeBlendSample(
    val weights: List<Float>,
    val effectiveDensity: Float,
    val dominantIndex: Int,
)

/**
 * Pure-JVM SHA-256-verified loader & 100% offline hierarchical reverse-geocoder for
 * `data/horizon/world-geo-biomes-v1.json.gz` (`221` global places in `11.9 KiB` gzipped).
 */
class HorizonGeoBiomeAtlas(val nodes: List<HorizonGeoBiomeNode>) {
    private val byIdMap: Map<String, HorizonGeoBiomeNode> = nodes.associateBy { it.id }

    fun nodeById(id: String): HorizonGeoBiomeNode? = byIdMap[id]

    fun resolveById(id: String): HorizonResolvedPlaceBiome? {
        val leaf = byIdMap[id] ?: return null
        val chain = mutableListOf<HorizonGeoBiomeNode>()
        var cursor: HorizonGeoBiomeNode? = leaf
        var guard = 0
        while (cursor != null && guard < 8) {
            chain += cursor
            cursor = cursor.parentId?.let { byIdMap[it] }
            guard++
        }
        chain.reverse()
        var utc = 0
        var biome = HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD
        var density = 0.58f
        var tint = "#E4D8C8"
        var buildings: List<String> = emptyList()
        var backdrop = "farmland_hills"
        var surface = "neighborhood_sidewalk"
        for (n in chain) {
            n.utcOffsetMin?.let { utc = it }
            n.baseBiome?.let { biome = it }
            n.densityOverride?.let { density = it.coerceIn(0.10f, 1.0f) }
            n.paletteTintHex?.let { tint = it }
            if (n.signatureBuildings.isNotEmpty()) buildings = n.signatureBuildings
            n.backdropMotif?.let { backdrop = it }
            n.foregroundSurface?.let { surface = it }
        }
        return HorizonResolvedPlaceBiome(
            id = leaf.id,
            name = leaf.name,
            tier = leaf.tier,
            breadcrumb = chain.map { it.name },
            lat = leaf.lat,
            lon = leaf.lon,
            utcOffsetMinutes = utc,
            baseBiome = biome,
            effectiveDensity = density,
            paletteTintHex = tint,
            signatureBuildings = buildings,
            backdropMotif = backdrop,
            foregroundSurface = surface,
        )
    }

    /**
     * Offline Haversine reverse-geocoder: returns the highest-tier node whose `radiusKm` encloses
     * `(lat, lon)`, breaking ties by nearest distance; falls back to the nearest global node if
     * outside every metro/rurality radius.
     */
    fun resolve(lat: Double, lon: Double): HorizonResolvedPlaceBiome {
        var bestInside: Pair<HorizonGeoBiomeNode, Double>? = null
        var nearestAny: Pair<HorizonGeoBiomeNode, Double>? = null
        for (n in nodes) {
            val d = haversineKm(lat, lon, n.lat, n.lon)
            if (nearestAny == null || d < nearestAny.second) nearestAny = n to d
            if (d <= n.radiusKm) {
                val cur = bestInside
                if (
                    cur == null ||
                        n.tier > cur.first.tier ||
                        (n.tier == cur.first.tier && d < cur.second)
                ) {
                    bestInside = n to d
                }
            }
        }
        val winner = (bestInside ?: nearestAny)?.first ?: error("Geo-biome atlas is empty")
        return resolveById(winner.id) ?: error("Failed to cascade resolve ${winner.id}")
    }

    companion object {
        const val RESOURCE_PATH: String = "/horizon/world-geo-biomes-v1.json.gz"
        const val MAX_ATLAS_GZIP_BYTES: Int = 32_768
        const val ATLAS_V1_SHA256: String =
            "441360826ceb9795d99cbb3f36fc097ff026bb116a6d7f0cd3ee209480ea7923"

        val WORLD_ATLAS_V1: HorizonGeoBiomeAtlas by lazy {
            val gz =
                HorizonGeoBiomeAtlas::class.java.getResourceAsStream(RESOURCE_PATH)?.use {
                    it.readBytes()
                } ?: error("Missing Horizon geo-biome atlas resource at $RESOURCE_PATH")
            require(gz.size <= MAX_ATLAS_GZIP_BYTES) {
                "Geo-biome atlas gzip size ${gz.size} exceeds $MAX_ATLAS_GZIP_BYTES"
            }
            val json = HorizonBuildingPackCodec.gunzipUtf8(gz)
            decodeAtlasJson(json, ATLAS_V1_SHA256)
                ?: error("Failed to verify/decode Horizon world-geo-biomes-v1.json.gz")
        }

        fun decodeAtlasJson(
            rawJson: String,
            expectedSha256: String? = null,
        ): HorizonGeoBiomeAtlas? {
            if (expectedSha256 != null && MirrorPackCodec.sha256Hex(rawJson) != expectedSha256) {
                return null
            }
            val root =
                (CollabJsonValue.parse(rawJson, maxChars = 1_048_576) as? CollabJsonValue.Obj)
                    ?.entries ?: return null
            if (root["format"]?.asStringOrNull() != "vipi-horizon-world-geo-biomes-v1") return null
            val arr = (root["nodes"] as? CollabJsonValue.Arr)?.items ?: return null
            val parsed = ArrayList<HorizonGeoBiomeNode>(arr.size)
            for (item in arr) {
                parsed += decodeNode(item) ?: return null
            }
            return HorizonGeoBiomeAtlas(parsed)
        }

        private fun decodeNode(value: CollabJsonValue): HorizonGeoBiomeNode? {
            val m = (value as? CollabJsonValue.Obj)?.entries ?: return null
            val id = m["id"]?.asStringOrNull() ?: return null
            val name = m["name"]?.asStringOrNull() ?: return null
            val tier = m["tier"]?.asLongOrNull()?.toInt() ?: return null
            val lat = jDouble(m["lat"]) ?: return null
            val lon = jDouble(m["lon"]) ?: return null
            val rad = jDouble(m["radiusKm"]) ?: return null
            val buildings =
                (m["signatureBuildings"] as? CollabJsonValue.Arr)?.items?.mapNotNull {
                    it.asStringOrNull()
                } ?: emptyList()
            return HorizonGeoBiomeNode(
                id = id,
                name = name,
                tier = tier,
                lat = lat,
                lon = lon,
                radiusKm = rad,
                parentId = m["parentId"]?.asStringOrNull(),
                utcOffsetMin = m["utcOffsetMin"]?.asLongOrNull()?.toInt(),
                baseBiome = HorizonWorldBiome.fromWire(m["baseBiome"]?.asStringOrNull()),
                densityOverride = jDouble(m["densityOverride"])?.toFloat(),
                paletteTintHex = m["paletteTintHex"]?.asStringOrNull(),
                signatureBuildings = buildings,
                backdropMotif = m["backdropMotif"]?.asStringOrNull(),
                foregroundSurface = m["foregroundSurface"]?.asStringOrNull(),
            )
        }

        private fun jDouble(v: CollabJsonValue?): Double? =
            when (v) {
                is CollabJsonValue.DoubleNum -> v.value
                is CollabJsonValue.IntNum -> v.value.toDouble()
                else -> null
            }

        fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a =
                sin(dLat * 0.5) * sin(dLat * 0.5) +
                    cos(Math.toRadians(lat1)) *
                        cos(Math.toRadians(lat2)) *
                        sin(dLon * 0.5) *
                        sin(dLon * 0.5)
            return 2.0 * 6371.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        }
    }
}

/**
 * Pure `C¹` cosine-feathered continuous multi-biome blend math so neighboring zones seamlessly
 * dissolve backgrounds, ground planes, densities, and local solar illumination (weights ALWAYS sum
 * to `1.0`).
 */
object HorizonBiomeBlender {
    fun sample(xFrac: Float, zones: List<HorizonBiomeBlendZone>): HorizonBiomeBlendSample {
        require(zones.isNotEmpty()) { "Zones must not be empty" }
        if (zones.size == 1) {
            return HorizonBiomeBlendSample(
                weights = listOf(1f),
                effectiveDensity = zones[0].place.effectiveDensity,
                dominantIndex = 0,
            )
        }
        val x = xFrac.coerceIn(0f, 1f)
        val sorted = zones.withIndex().sortedBy { it.value.xFrac }
        val raw = FloatArray(zones.size)
        val first = sorted.first()
        val last = sorted.last()
        when {
            x <= first.value.xFrac -> raw[first.index] = 1f
            x >= last.value.xFrac -> raw[last.index] = 1f
            else -> {
                val pos =
                    sorted.indexOfLast { it.value.xFrac <= x }.coerceIn(0, sorted.lastIndex - 1)
                val a = sorted[pos]
                val b = sorted[pos + 1]
                val span = (b.value.xFrac - a.value.xFrac).coerceAtLeast(0.0001f)
                val u = ((x - a.value.xFrac) / span).coerceIn(0f, 1f)
                val ease = (1f - cos(u * PI.toFloat())) * 0.5f
                raw[a.index] = 1f - ease
                raw[b.index] = ease
            }
        }
        var sum = 0f
        var density = 0f
        var domIdx = 0
        for (i in zones.indices) {
            sum += raw[i]
            if (raw[i] > raw[domIdx]) domIdx = i
        }
        val norm = raw.map { if (sum > 0f) it / sum else 0f }
        for (i in zones.indices) density += norm[i] * zones[i].place.effectiveDensity
        return HorizonBiomeBlendSample(norm, density, domIdx)
    }
}
