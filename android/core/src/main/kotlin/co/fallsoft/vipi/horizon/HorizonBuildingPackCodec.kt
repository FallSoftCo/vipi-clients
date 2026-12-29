package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.mirror.MirrorPackCodec
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

enum class HorizonBuildingCategory(val wireName: String) {
    COMMON("common"),
    REGIONAL("regional"),
    LANDMARK("landmark"),
    CIVIC("civic"),
    SACRED("sacred"),
    WORKPLACE("workplace"),
    HOME("home");

    companion object {
        fun fromWire(value: String?): HorizonBuildingCategory? = entries.firstOrNull {
            it.wireName == value
        }
    }
}

enum class HorizonStreetscapeDensity(val wireName: String) {
    RURAL("rural"),
    SUBURBAN("suburban"),
    URBAN("urban");

    companion object {
        fun fromWire(value: String?): HorizonStreetscapeDensity? = entries.firstOrNull {
            it.wireName == value
        }
    }
}

/**
 * Pure cross-platform biomechanical / settlement archetype driving REAL density, spacing, elevation
 * tiers, depth layers, terrain plane, flora, and parallax background variety across the Living
 * Horizon (`+0.5`).
 */
data class HorizonBiomeProfile(
    val defaultDensity: HorizonStreetscapeDensity,
    val minStructures: Int,
    val maxStructures: Int,
    val depthLayers: Int,
    val elevationJitterPt: Float,
    val hasWaterfront: Boolean,
    val spacingScale: Float,
)

enum class HorizonWorldBiome(val wireName: String, val profile: HorizonBiomeProfile) {
    ALPINE_MOUNTAIN(
        "alpine_mountain",
        HorizonBiomeProfile(HorizonStreetscapeDensity.RURAL, 2, 3, 2, 16f, true, 1.35f),
    ),
    COASTAL_HARBOR(
        "coastal_harbor",
        HorizonBiomeProfile(HorizonStreetscapeDensity.SUBURBAN, 3, 4, 1, 0f, true, 1.05f),
    ),
    DESERT_OASIS(
        "desert_oasis",
        HorizonBiomeProfile(HorizonStreetscapeDensity.RURAL, 3, 4, 1, 4f, true, 1.18f),
    ),
    RURAL_COUNTRYSIDE(
        "rural_countryside",
        HorizonBiomeProfile(HorizonStreetscapeDensity.RURAL, 2, 2, 1, 6f, false, 1.55f),
    ),
    SUBURBAN_NEIGHBORHOOD(
        "suburban_neighborhood",
        HorizonBiomeProfile(HorizonStreetscapeDensity.SUBURBAN, 4, 4, 1, 2f, false, 1.05f),
    ),
    HISTORIC_OLD_TOWN(
        "historic_old_town",
        HorizonBiomeProfile(HorizonStreetscapeDensity.URBAN, 5, 6, 1, 3f, false, 0.72f),
    ),
    DENSE_METROPOLIS(
        "dense_metropolis",
        HorizonBiomeProfile(HorizonStreetscapeDensity.URBAN, 6, 8, 2, 0f, false, 0.62f),
    ),
    TROPICAL_RAINFOREST_VILLAGE(
        "tropical_rainforest_village",
        HorizonBiomeProfile(HorizonStreetscapeDensity.RURAL, 3, 4, 2, 8f, true, 1.15f),
    );

    companion object {
        fun fromWire(value: String?): HorizonWorldBiome? = entries.firstOrNull {
            it.wireName == value
        }
    }
}

data class HorizonPackGradStop(val offset: Float, val hex: String, val alpha: Float)

data class HorizonPackGradient(
    val isRadial: Boolean,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val radius: Float,
    val stops: List<HorizonPackGradStop>,
)

sealed interface HorizonPackPrimitive {
    val fillHex: String?
    val gradient: HorizonPackGradient?
    val alpha: Float

    data class Rect(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val rx: Float,
        override val fillHex: String?,
        override val gradient: HorizonPackGradient?,
        override val alpha: Float,
    ) : HorizonPackPrimitive

    data class Ellipse(
        val cx: Float,
        val cy: Float,
        val rx: Float,
        val ry: Float,
        override val fillHex: String?,
        override val gradient: HorizonPackGradient?,
        override val alpha: Float,
    ) : HorizonPackPrimitive

    data class Path(
        val d: String,
        override val fillHex: String?,
        override val gradient: HorizonPackGradient?,
        override val alpha: Float,
    ) : HorizonPackPrimitive
}

data class HorizonPackBuilding(
    val id: String,
    val name: String,
    val category: HorizonBuildingCategory,
    val biomes: Set<HorizonStreetscapeDensity>,
    val region: String,
    val placeType: String,
    val viewBoxW: Float,
    val viewBoxH: Float,
    val primitives: List<HorizonPackPrimitive>,
    val litPrimitives: List<HorizonPackPrimitive>,
)

data class HorizonBuildingPack(
    val version: Int,
    val viewBoxW: Float,
    val viewBoxH: Float,
    val groundY: Float,
    val buildings: List<HorizonPackBuilding>,
) {
    private val byIdMap: Map<String, HorizonPackBuilding> = buildings.associateBy { it.id }

    fun byId(id: String): HorizonPackBuilding? = byIdMap[id]

    fun byCategory(category: HorizonBuildingCategory): List<HorizonPackBuilding> =
        buildings.filter {
            it.category == category
        }

    fun forBiome(biome: HorizonStreetscapeDensity): List<HorizonPackBuilding> = buildings.filter {
        biome in it.biomes
    }

    fun forRegion(isoCode: String): List<HorizonPackBuilding> = buildings.filter {
        it.region.equals(isoCode, ignoreCase = true) || it.region == "global"
    }
}

/**
 * Pure-JVM loader & SHA-256 verifier for `data/horizon/buildings-pack-v1.json.gz`. Fails closed on
 * corrupted gzip, invalid format, or mismatched SHA-256 digest.
 */
object HorizonBuildingPackCodec {
    const val RESOURCE_PATH: String = "/horizon/buildings-pack-v1.json.gz"
    const val MAX_PACK_GZIP_BYTES: Int = 262_144
    const val PACK_V1_SHA256: String =
        "fe69fe6bb0cf00ae670237d70ddc1a1c9c3b18085a681348aaca2e82328743ef"

    val BUILDINGS_PACK_V1: HorizonBuildingPack by lazy {
        val gz =
            HorizonBuildingPackCodec::class.java.getResourceAsStream(RESOURCE_PATH)?.use {
                it.readBytes()
            } ?: error("Missing Horizon building pack resource at $RESOURCE_PATH")
        require(gz.size <= MAX_PACK_GZIP_BYTES) {
            "Horizon pack gzip size ${gz.size} exceeds $MAX_PACK_GZIP_BYTES"
        }
        val json = gunzipUtf8(gz)
        decodePackJson(json, PACK_V1_SHA256)
            ?: error("Failed to verify/decode Horizon buildings-pack-v1.json.gz")
    }

    fun gunzipUtf8(gzBytes: ByteArray): String =
        GZIPInputStream(ByteArrayInputStream(gzBytes)).use {
            it.readBytes().toString(Charsets.UTF_8)
        }

    fun decodePackJson(rawJson: String, expectedSha256: String? = null): HorizonBuildingPack? {
        if (expectedSha256 != null && MirrorPackCodec.sha256Hex(rawJson) != expectedSha256) {
            return null
        }
        val root =
            (CollabJsonValue.parse(rawJson, maxChars = 2_097_152) as? CollabJsonValue.Obj)?.entries
                ?: return null
        if (root["format"]?.asStringOrNull() != "vipi-horizon-buildings-pack-v1") return null
        val version = root["version"]?.asLongOrNull()?.toInt() ?: return null
        val vbW = jFloat(root["viewBoxW"]) ?: return null
        val vbH = jFloat(root["viewBoxH"]) ?: return null
        val groundY = jFloat(root["groundY"]) ?: return null
        val rawArr = (root["buildings"] as? CollabJsonValue.Arr)?.items ?: return null
        val parsed = ArrayList<HorizonPackBuilding>(rawArr.size)
        for (item in rawArr) {
            parsed += decodeBuilding(item) ?: return null
        }
        return HorizonBuildingPack(version, vbW, vbH, groundY, parsed)
    }

    private fun decodeBuilding(value: CollabJsonValue): HorizonPackBuilding? {
        val m = (value as? CollabJsonValue.Obj)?.entries ?: return null
        val id = m["id"]?.asStringOrNull() ?: return null
        val name = m["name"]?.asStringOrNull() ?: return null
        val cat = HorizonBuildingCategory.fromWire(m["category"]?.asStringOrNull()) ?: return null
        val biomesArr = (m["biomes"] as? CollabJsonValue.Arr)?.items ?: return null
        val biomes =
            biomesArr.mapNotNull { HorizonStreetscapeDensity.fromWire(it.asStringOrNull()) }.toSet()
        if (biomes.isEmpty()) return null
        val region = m["region"]?.asStringOrNull() ?: "global"
        val placeType = m["placeType"]?.asStringOrNull() ?: "home"
        val vbW = jFloat(m["viewBoxW"]) ?: 200f
        val vbH = jFloat(m["viewBoxH"]) ?: 180f
        val prims = decodePrimitives(m["primitives"]) ?: return null
        val litPrims = decodePrimitives(m["litPrimitives"]) ?: emptyList()
        return HorizonPackBuilding(
            id,
            name,
            cat,
            biomes,
            region,
            placeType,
            vbW,
            vbH,
            prims,
            litPrims,
        )
    }

    internal fun decodePrimitives(value: CollabJsonValue?): List<HorizonPackPrimitive>? {
        val arr = (value as? CollabJsonValue.Arr)?.items ?: return null
        val out = ArrayList<HorizonPackPrimitive>(arr.size)
        for (item in arr) {
            val m = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val t = m["t"]?.asStringOrNull() ?: return null
            val fill = m["f"]?.asStringOrNull()
            val grad = m["g"]?.let(::decodeGradient)
            val alpha = jFloat(m["a"]) ?: 1f
            out +=
                when (t) {
                    "r" ->
                        HorizonPackPrimitive.Rect(
                            x = jFloat(m["x"]) ?: return null,
                            y = jFloat(m["y"]) ?: return null,
                            w = jFloat(m["w"]) ?: return null,
                            h = jFloat(m["h"]) ?: return null,
                            rx = jFloat(m["rx"]) ?: 0f,
                            fillHex = fill,
                            gradient = grad,
                            alpha = alpha,
                        )
                    "e" ->
                        HorizonPackPrimitive.Ellipse(
                            cx = jFloat(m["cx"]) ?: return null,
                            cy = jFloat(m["cy"]) ?: return null,
                            rx = jFloat(m["rx"]) ?: return null,
                            ry = jFloat(m["ry"]) ?: return null,
                            fillHex = fill,
                            gradient = grad,
                            alpha = alpha,
                        )
                    "p" ->
                        HorizonPackPrimitive.Path(
                            d = m["d"]?.asStringOrNull() ?: return null,
                            fillHex = fill,
                            gradient = grad,
                            alpha = alpha,
                        )
                    else -> return null
                }
        }
        return out
    }

    private fun decodeGradient(value: CollabJsonValue): HorizonPackGradient? {
        val m = (value as? CollabJsonValue.Obj)?.entries ?: return null
        val kind = m["k"]?.asStringOrNull() ?: return null
        val stopsArr = (m["s"] as? CollabJsonValue.Arr)?.items ?: return null
        val stops = stopsArr.mapNotNull { st ->
            val pair = (st as? CollabJsonValue.Arr)?.items ?: return@mapNotNull null
            if (pair.size < 3) return@mapNotNull null
            val off = jFloat(pair[0]) ?: return@mapNotNull null
            val hex = pair[1].asStringOrNull() ?: return@mapNotNull null
            val al = jFloat(pair[2]) ?: 1f
            HorizonPackGradStop(off, hex, al)
        }
        if (stops.size < 2) return null
        return HorizonPackGradient(
            isRadial = kind == "rad",
            x0 = jFloat(m["x0"]) ?: 0f,
            y0 = jFloat(m["y0"]) ?: 0f,
            x1 = jFloat(m["x1"]) ?: 0f,
            y1 = jFloat(m["y1"]) ?: 0f,
            radius = jFloat(m["r"]) ?: 1f,
            stops = stops,
        )
    }

    internal fun jFloat(v: CollabJsonValue?): Float? =
        when (v) {
            is CollabJsonValue.DoubleNum -> v.value.toFloat()
            is CollabJsonValue.IntNum -> v.value.toFloat()
            else -> null
        }
}

data class HorizonTimezoneStop(
    val xFrac: Float,
    val utcOffsetMinutes: Int,
    val cityLabel: String,
)

data class HorizonSkyColumnSample(
    val zenithArgb: Long,
    val midArgb: Long,
    val horizonArgb: Long,
    val nightGlow: Float,
    val sunElevation: Float,
    val localMinuteOfDay: Int,
)

/**
 * Pure cross-platform "Flatten the World" horizontal timezone interpolation math: blends local sky
 * columns seamlessly across contacts living in distant time zones (zero harsh seam lines!).
 */
object HorizonTimezonePanorama {
    fun localMinuteOfDay(utcMinutes: Int, utcOffsetMinutes: Int): Int =
        Math.floorMod(utcMinutes + utcOffsetMinutes, 1440)

    fun localNightGlowFactor(localMinuteOfDay: Int): Float {
        val h = (Math.floorMod(localMinuteOfDay, 1440)) / 60f
        return when {
            h in 8.0f..16.5f -> 0f
            h > 16.5f && h < 20.5f -> (h - 16.5f) / 4.0f
            h > 4.5f && h < 8.0f -> 1f - (h - 4.5f) / 3.5f
            else -> 1f
        }
    }

    fun sunElevation(localMinuteOfDay: Int): Float {
        val h = Math.floorMod(localMinuteOfDay, 1440) / 60f
        // Peak at 12:00 (+1.0), horizon at 06:00 / 18:00 (0.0), midnight (-1.0)
        return (-cos((h / 24f) * 2f * PI.toFloat())).coerceIn(-1f, 1f)
    }

    fun sampleSkyColumn(
        xFrac: Float,
        utcMinutes: Int,
        stops: List<HorizonTimezoneStop>,
    ): HorizonSkyColumnSample {
        require(stops.isNotEmpty()) { "Timezone stops must not be empty" }
        val sorted = stops.sortedBy { it.xFrac }
        val x = xFrac.coerceIn(0f, 1f)
        val (s0, s1, t) =
            when {
                sorted.size == 1 || x <= sorted.first().xFrac ->
                    Triple(sorted.first(), sorted.first(), 0f)
                x >= sorted.last().xFrac -> Triple(sorted.last(), sorted.last(), 0f)
                else -> {
                    val idx = sorted.indexOfLast { it.xFrac <= x }.coerceIn(0, sorted.lastIndex - 1)
                    val a = sorted[idx]
                    val b = sorted[idx + 1]
                    val span = (b.xFrac - a.xFrac).coerceAtLeast(0.0001f)
                    val raw = ((x - a.xFrac) / span).coerceIn(0f, 1f)
                    // C¹ cosine ease eliminates harsh vertical seam transitions
                    val eased = (1f - cos(raw * PI.toFloat())) * 0.5f
                    Triple(a, b, eased)
                }
            }
        val m0 = localMinuteOfDay(utcMinutes, s0.utcOffsetMinutes)
        val m1 = localMinuteOfDay(utcMinutes, s1.utcOffsetMinutes)
        val c0 = paletteForLocalMinute(m0)
        val c1 = paletteForLocalMinute(m1)
        val g0 = localNightGlowFactor(m0)
        val g1 = localNightGlowFactor(m1)
        val e0 = sunElevation(m0)
        val e1 = sunElevation(m1)
        return HorizonSkyColumnSample(
            zenithArgb = lerpArgb(c0.first, c1.first, t),
            midArgb = lerpArgb(c0.second, c1.second, t),
            horizonArgb = lerpArgb(c0.third, c1.third, t),
            nightGlow = g0 + (g1 - g0) * t,
            sunElevation = e0 + (e1 - e0) * t,
            localMinuteOfDay = if (t < 0.5f) m0 else m1,
        )
    }

    /**
     * Periodic 360° circular sky column sampler for wrapped multi-city panoramas: wraps `xFrac`
     * modulo `1.0` and cosine-blends across the `last -> first` wrap boundary so `t = 0.0` and `t =
     * 1.0` match identically with zero vertical seam.
     */
    fun sampleCyclicSkyColumn(
        xFrac: Float,
        utcMinutes: Int,
        stops: List<HorizonTimezoneStop>,
    ): HorizonSkyColumnSample {
        require(stops.isNotEmpty()) { "Timezone stops must not be empty" }
        val rawSorted = stops.sortedBy { it.xFrac }
        val ring =
            when {
                rawSorted.size >= 2 &&
                    rawSorted.first().xFrac <= 0.001f &&
                    rawSorted.last().xFrac >= 0.999f &&
                    rawSorted.last().utcOffsetMinutes == rawSorted.first().utcOffsetMinutes ->
                    rawSorted.dropLast(1)
                rawSorted.size >= 2 &&
                    rawSorted.first().xFrac <= 0.001f &&
                    rawSorted.last().xFrac >= 0.999f ->
                    rawSorted.mapIndexed { idx, s ->
                        s.copy(xFrac = idx.toFloat() / rawSorted.size.toFloat())
                    }
                else ->
                    rawSorted
                        .map { s ->
                            val wx = if (s.xFrac.isFinite()) ((s.xFrac % 1f) + 1f) % 1f else 0f
                            s.copy(xFrac = wx)
                        }
                        .sortedBy { it.xFrac }
            }
        val x = if (xFrac.isFinite()) ((xFrac % 1f) + 1f) % 1f else 0f
        val (s0, s1, t) =
            if (ring.size == 1) {
                Triple(ring[0], ring[0], 0f)
            } else if (x < ring.first().xFrac) {
                val a = ring.last()
                val b = ring.first()
                val span = (b.xFrac + 1f - a.xFrac).coerceAtLeast(0.0001f)
                val raw = ((x + 1f - a.xFrac) / span).coerceIn(0f, 1f)
                Triple(a, b, (1f - cos(raw * PI.toFloat())) * 0.5f)
            } else if (x >= ring.last().xFrac) {
                val a = ring.last()
                val b = ring.first()
                val span = (b.xFrac + 1f - a.xFrac).coerceAtLeast(0.0001f)
                val raw = ((x - a.xFrac) / span).coerceIn(0f, 1f)
                Triple(a, b, (1f - cos(raw * PI.toFloat())) * 0.5f)
            } else {
                val idx = ring.indexOfLast { it.xFrac <= x }.coerceIn(0, ring.lastIndex - 1)
                val a = ring[idx]
                val b = ring[idx + 1]
                val span = (b.xFrac - a.xFrac).coerceAtLeast(0.0001f)
                val raw = ((x - a.xFrac) / span).coerceIn(0f, 1f)
                Triple(a, b, (1f - cos(raw * PI.toFloat())) * 0.5f)
            }
        val m0 = localMinuteOfDay(utcMinutes, s0.utcOffsetMinutes)
        val m1 = localMinuteOfDay(utcMinutes, s1.utcOffsetMinutes)
        val c0 = paletteForLocalMinute(m0)
        val c1 = paletteForLocalMinute(m1)
        val g0 = localNightGlowFactor(m0)
        val g1 = localNightGlowFactor(m1)
        val e0 = sunElevation(m0)
        val e1 = sunElevation(m1)
        return HorizonSkyColumnSample(
            zenithArgb = lerpArgb(c0.first, c1.first, t),
            midArgb = lerpArgb(c0.second, c1.second, t),
            horizonArgb = lerpArgb(c0.third, c1.third, t),
            nightGlow = g0 + (g1 - g0) * t,
            sunElevation = e0 + (e1 - e0) * t,
            localMinuteOfDay = if (t < 0.5f) m0 else m1,
        )
    }

    private fun paletteForLocalMinute(minOfDay: Int): Triple<Long, Long, Long> {
        val h = Math.floorMod(minOfDay, 1440) / 60f
        return when {
            h < 4.5f || h >= 21.0f -> Triple(0xFF1A1730L, 0xFF2E2646L, 0xFF564462L) // Starry Night
            h < 7.5f -> {
                val u = (h - 4.5f) / 3.0f
                Triple(
                    lerpArgb(0xFF1A1730L, 0xFF6B6A94L, u),
                    lerpArgb(0xFF2E2646L, 0xFFD998A0L, u),
                    lerpArgb(0xFF564462L, 0xFFF8D0B4L, u),
                )
            }
            h < 16.0f -> {
                val u = ((h - 7.5f) / 8.5f).coerceIn(0f, 1f)
                Triple(
                    lerpArgb(0xFF6B6A94L, 0xFF6CA4C8L, u.coerceAtMost(0.5f) * 2f),
                    lerpArgb(0xFFD998A0L, 0xFFAAD2E2L, u.coerceAtMost(0.5f) * 2f),
                    lerpArgb(0xFFF8D0B4L, 0xFFEFECE0L, u.coerceAtMost(0.5f) * 2f),
                )
            }
            h < 19.5f -> {
                val u = (h - 16.0f) / 3.5f
                Triple(
                    lerpArgb(0xFF6CA4C8L, 0xFF8C6B82L, u),
                    lerpArgb(0xFFAAD2E2L, 0xFFE49272L, u),
                    lerpArgb(0xFFEFECE0L, 0xFFFAD8A4L, u),
                )
            }
            else -> {
                val u = (h - 19.5f) / 1.5f
                Triple(
                    lerpArgb(0xFF8C6B82L, 0xFF1A1730L, u),
                    lerpArgb(0xFFE49272L, 0xFF2E2646L, u),
                    lerpArgb(0xFFFAD8A4L, 0xFF564462L, u),
                )
            }
        }
    }

    fun lerpArgb(c0: Long, c1: Long, t: Float): Long {
        val u = t.coerceIn(0f, 1f)
        fun ch(shift: Int): Long {
            val a = (c0 ushr shift) and 0xFFL
            val b = (c1 ushr shift) and 0xFFL
            return (a + (b - a) * u).roundToInt().coerceIn(0, 255).toLong()
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
