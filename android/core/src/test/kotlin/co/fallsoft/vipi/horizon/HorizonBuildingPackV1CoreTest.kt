package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies Horizon v4.0/v6.2 data-driven building pack integrity, SHA-256 pinning, gzip size budget
 * (`<= 256 KiB`), 70-building category/biome distribution (including 16 `"home"` styles), tamper
 * rejection, and cross-timezone "Flatten the World" solar interpolation against shared canonical
 * fixture `qa/protocol/horizon/buildings-pack-v1-vectors.json`.
 */
class HorizonBuildingPackV1CoreTest {
    private val vectors: CollabJsonValue.Obj by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/horizon/buildings-pack-v1-vectors.json"),
                File("../qa/protocol/horizon/buildings-pack-v1-vectors.json"),
                File("qa/protocol/horizon/buildings-pack-v1-vectors.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing qa/protocol/horizon/buildings-pack-v1-vectors.json")
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun CollabJsonValue.Obj.obj(k: String): CollabJsonValue.Obj =
        entries[k] as CollabJsonValue.Obj

    private fun CollabJsonValue.Obj.arr(k: String): List<CollabJsonValue> =
        (entries[k] as CollabJsonValue.Arr).items

    private fun CollabJsonValue.Obj.str(k: String): String =
        (entries[k] as CollabJsonValue.Str).value

    private fun CollabJsonValue.Obj.long(k: String): Long =
        requireNotNull(entries[k]?.asLongOrNull()) { "Missing long '$k'" }

    private fun CollabJsonValue.Obj.dbl(k: String): Double =
        when (val v = entries[k]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing double '$k'")
        }

    @Test
    fun packAuditIntegrityCountsAndTamperRejectionMatch() {
        val audit = vectors.obj("pack_audit")
        val pack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1
        assertEquals(audit.long("building_count").toInt(), pack.buildings.size)
        assertEquals(
            audit.arr("building_ids").map { it.asStringOrNull()!! },
            pack.buildings.map { it.id }.sorted(),
        )
        val cats = audit.obj("category_counts")
        assertEquals(
            cats.long("common").toInt(),
            pack.byCategory(HorizonBuildingCategory.COMMON).size,
        )
        assertEquals(
            cats.long("regional").toInt(),
            pack.byCategory(HorizonBuildingCategory.REGIONAL).size,
        )
        assertEquals(
            cats.long("landmark").toInt(),
            pack.byCategory(HorizonBuildingCategory.LANDMARK).size,
        )
        assertEquals(
            cats.long("civic").toInt(),
            pack.byCategory(HorizonBuildingCategory.CIVIC).size,
        )
        assertEquals(
            cats.long("sacred").toInt(),
            pack.byCategory(HorizonBuildingCategory.SACRED).size,
        )
        assertEquals(
            cats.long("workplace").toInt(),
            pack.byCategory(HorizonBuildingCategory.WORKPLACE).size,
        )
        assertEquals(
            cats.long("home").toInt(),
            pack.byCategory(HorizonBuildingCategory.HOME).size,
        )
        assertEquals(16, pack.byCategory(HorizonBuildingCategory.HOME).size)
        val biomes = audit.obj("biome_counts")
        assertEquals(
            biomes.long("rural").toInt(),
            pack.forBiome(HorizonStreetscapeDensity.RURAL).size,
        )
        assertEquals(
            biomes.long("suburban").toInt(),
            pack.forBiome(HorizonStreetscapeDensity.SUBURBAN).size,
        )
        assertEquals(
            biomes.long("urban").toInt(),
            pack.forBiome(HorizonStreetscapeDensity.URBAN).size,
        )

        assertEquals(
            audit.str("canonical_json_sha256"),
            HorizonBuildingPackCodec.PACK_V1_SHA256,
        )
        assertTrue(audit.long("gzip_bytes") <= audit.long("max_gzip_bytes"))

        // Every building must have non-empty base primitives, valid lookup by id, and valid biome
        // set
        for (b in pack.buildings) {
            assertTrue("Empty primitives for ${b.id}", b.primitives.isNotEmpty())
            assertTrue("Empty biomes for ${b.id}", b.biomes.isNotEmpty())
            assertEquals(b, pack.byId(b.id))
        }
        assertNull(pack.byId("nonexistent_structure"))
        assertTrue(pack.forRegion("JP").any { it.id == "kyoto_machiya_teahouse" })
        assertTrue(pack.forRegion("US").any { it.id == "neighborhood_bakery" }) // global

        // Tamper & wrong SHA-256 must fail closed
        val gz =
            HorizonBuildingPackCodec::class
                .java
                .getResourceAsStream(HorizonBuildingPackCodec.RESOURCE_PATH)!!
                .use { it.readBytes() }
        assertTrue(gz.size <= HorizonBuildingPackCodec.MAX_PACK_GZIP_BYTES)
        assertEquals(audit.long("gzip_bytes").toInt(), gz.size)
        val json = HorizonBuildingPackCodec.gunzipUtf8(gz)
        assertNotNull(
            HorizonBuildingPackCodec.decodePackJson(json, HorizonBuildingPackCodec.PACK_V1_SHA256)
        )
        assertNull(HorizonBuildingPackCodec.decodePackJson(json, "0".repeat(64)))
        assertNull(
            HorizonBuildingPackCodec.decodePackJson(
                json.replace("neighborhood_bakery", "tampered_bakery"),
                HorizonBuildingPackCodec.PACK_V1_SHA256,
            )
        )
        assertNull(
            HorizonBuildingPackCodec.decodePackJson(
                json.replace("vipi-horizon-buildings-pack-v1", "wrong-format"),
                null,
            )
        )
        assertNull(
            HorizonBuildingPackCodec.decodePackJson(
                json.replace("\"biomes\":[\"suburban\",\"urban\"]", "\"biomes\":[]"),
                null,
            )
        )
    }

    @Test
    fun timezonePanoramaVectorsAndContinuousBlendMatch() {
        val tzVecs = vectors.arr("timezone_vectors")
        assertTrue(tzVecs.size >= 5)
        for (item in tzVecs) {
            val m = item as CollabJsonValue.Obj
            val utc = m.long("utcMinutes").toInt()
            val off = m.long("offsetMinutes").toInt()
            val local = HorizonTimezonePanorama.localMinuteOfDay(utc, off)
            assertEquals(m.str("city"), m.long("expectedLocalMinute").toInt(), local)
            assertEquals(
                m.str("city"),
                m.dbl("expectedNightGlow").toFloat(),
                HorizonTimezonePanorama.localNightGlowFactor(local),
                0.002f,
            )
        }

        // Midnight / noon / dawn / dusk sunElevation signs
        assertEquals(-1f, HorizonTimezonePanorama.sunElevation(0), 0.001f)
        assertEquals(1f, HorizonTimezonePanorama.sunElevation(720), 0.001f)
        assertEquals(0f, HorizonTimezonePanorama.sunElevation(360), 0.001f)
        assertEquals(0f, HorizonTimezonePanorama.sunElevation(1080), 0.001f)

        // Smooth C¹ horizontal blend across SF (golden) -> London (night) -> Tokyo (morning)
        val stops =
            listOf(
                HorizonTimezoneStop(0.0f, -420, "SF"),
                HorizonTimezoneStop(0.5f, 0, "London"),
                HorizonTimezoneStop(1.0f, 540, "Tokyo"),
            )
        val sf = HorizonTimezonePanorama.sampleSkyColumn(0.0f, 100, stops)
        val mid = HorizonTimezonePanorama.sampleSkyColumn(0.25f, 100, stops)
        val lon = HorizonTimezonePanorama.sampleSkyColumn(0.5f, 100, stops)
        val tok = HorizonTimezonePanorama.sampleSkyColumn(1.0f, 100, stops)

        assertTrue("SF should be warmer/brighter than London night", sf.nightGlow < lon.nightGlow)
        assertTrue("Tokyo morning should have zero nightGlow", tok.nightGlow < 0.01f)
        assertTrue(
            "Midpoint nightGlow must interpolate strictly between SF and London",
            mid.nightGlow > sf.nightGlow && mid.nightGlow < lon.nightGlow,
        )
        assertEquals((sf.nightGlow + lon.nightGlow) * 0.5f, mid.nightGlow, 0.002f)

        // Negative wraparound UTC boundary
        assertEquals(1410, HorizonTimezonePanorama.localMinuteOfDay(30, -60))
        assertEquals(0, HorizonTimezonePanorama.localMinuteOfDay(1439, 1))

        // Density wire round-trip
        for (d in HorizonStreetscapeDensity.entries) {
            assertEquals(d, HorizonStreetscapeDensity.fromWire(d.wireName))
        }
        assertNull(HorizonStreetscapeDensity.fromWire("unknown"))
        for (c in HorizonBuildingCategory.entries) {
            assertEquals(c, HorizonBuildingCategory.fromWire(c.wireName))
        }
        assertNull(HorizonBuildingCategory.fromWire("castle"))

        // 8 distinct world biome profiles & ordering invariants
        assertEquals(8, HorizonWorldBiome.entries.size)
        for (biome in HorizonWorldBiome.entries) {
            assertEquals(biome, HorizonWorldBiome.fromWire(biome.wireName))
            assertTrue(biome.profile.minStructures in 1..biome.profile.maxStructures)
            assertTrue(biome.profile.depthLayers >= 1)
            assertTrue(biome.profile.spacingScale > 0.3f)
        }
        assertNull(HorizonWorldBiome.fromWire("moon_base"))
        assertTrue(
            HorizonWorldBiome.RURAL_COUNTRYSIDE.profile.maxStructures <
                HorizonWorldBiome.HISTORIC_OLD_TOWN.profile.minStructures
        )
        assertTrue(
            HorizonWorldBiome.DENSE_METROPOLIS.profile.maxStructures >=
                HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD.profile.maxStructures * 2
        )
        assertTrue(
            HorizonWorldBiome.DENSE_METROPOLIS.profile.spacingScale <
                HorizonWorldBiome.RURAL_COUNTRYSIDE.profile.spacingScale
        )
        assertTrue(HorizonWorldBiome.COASTAL_HARBOR.profile.hasWaterfront)
        assertTrue(HorizonWorldBiome.DESERT_OASIS.profile.hasWaterfront)
        assertTrue(HorizonWorldBiome.TROPICAL_RAINFOREST_VILLAGE.profile.hasWaterfront)
        assertTrue(HorizonWorldBiome.ALPINE_MOUNTAIN.profile.elevationJitterPt > 10f)
        assertEquals(2, HorizonWorldBiome.DENSE_METROPOLIS.profile.depthLayers)
    }
}
