package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies Horizon v5.0 hierarchical offline geo-biome atlas (`221` global places in `11.9 KiB`
 * gz), SHA-256 pinning, 4-tier cascading inheritance (`NYC -> Brooklyn -> Williamsburg`), valid
 * building IDs against `BUILDINGS_PACK_V1`, tamper rejection, and `HorizonBiomeBlender` `C¹` blend
 * weights summing to `1.0`.
 */
class HorizonGeoBiomeAtlasCoreTest {
    private val vectors: CollabJsonValue.Obj by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/horizon/world-geo-biomes-v1-vectors.json"),
                File("../qa/protocol/horizon/world-geo-biomes-v1-vectors.json"),
                File("qa/protocol/horizon/world-geo-biomes-v1-vectors.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing qa/protocol/horizon/world-geo-biomes-v1-vectors.json")
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun CollabJsonValue.Obj.obj(k: String) = entries[k] as CollabJsonValue.Obj

    private fun CollabJsonValue.Obj.arr(k: String) = (entries[k] as CollabJsonValue.Arr).items

    private fun CollabJsonValue.Obj.str(k: String) = (entries[k] as CollabJsonValue.Str).value

    private fun CollabJsonValue.Obj.long(k: String) = requireNotNull(entries[k]?.asLongOrNull())

    private fun CollabJsonValue.Obj.dbl(k: String) =
        when (val v = entries[k]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing double '$k'")
        }

    @Test
    fun atlasIntegrityHierarchyBuildingsAndTamperRejection() {
        val audit = vectors.obj("atlas_audit")
        val atlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1
        val bpack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1

        assertTrue(atlas.nodes.size >= 200)
        assertEquals(audit.long("node_count").toInt(), atlas.nodes.size)
        assertEquals(audit.str("canonical_json_sha256"), HorizonGeoBiomeAtlas.ATLAS_V1_SHA256)
        assertTrue(audit.long("gzip_bytes") <= audit.long("max_gzip_bytes"))

        // Every signature building must exist in BUILDINGS_PACK_V1
        for (node in atlas.nodes) {
            val resolved =
                assertNotNull("Resolve failed for ${node.id}", atlas.resolveById(node.id))
            for (bid in node.signatureBuildings) {
                assertNotNull("Missing building '$bid' in node '${node.id}'", bpack.byId(bid))
            }
            if (node.parentId != null) {
                assertNotNull("Orphan parentId in ${node.id}", atlas.nodeById(node.parentId))
            }
        }
        assertNull(atlas.resolveById("mars/olympus_mons"))

        // Shared golden reverse-geocoding vectors
        for (item in vectors.arr("resolve_vectors")) {
            val m = item as CollabJsonValue.Obj
            val resolved = atlas.resolve(m.dbl("lat"), m.dbl("lon"))
            assertEquals(m.str("expectedId"), resolved.id)
            assertEquals(
                m.arr("expectedBreadcrumb").map { it.asStringOrNull()!! },
                resolved.breadcrumb,
            )
        }

        // Williamsburg must inherit NYC utcOffset (-240) and Brooklyn lineage
        val wburg = atlas.resolveById("us/nyc/brooklyn/williamsburg")!!
        val midtown = atlas.resolveById("us/nyc/manhattan/midtown")!!
        assertEquals(-240, wburg.utcOffsetMinutes)
        assertEquals(listOf("New York City", "Brooklyn", "Williamsburg"), wburg.breadcrumb)
        assertTrue(midtown.effectiveDensity > wburg.effectiveDensity)

        // Distant ocean coordinate falls back safely to nearest real-world place
        val ocean = atlas.resolve(0.0, -160.0)
        assertTrue(ocean.breadcrumb.isNotEmpty())

        // Tamper rejection
        val gz =
            HorizonGeoBiomeAtlas::class
                .java
                .getResourceAsStream(HorizonGeoBiomeAtlas.RESOURCE_PATH)!!
                .use { it.readBytes() }
        assertEquals(audit.long("gzip_bytes").toInt(), gz.size)
        val json = HorizonBuildingPackCodec.gunzipUtf8(gz)
        assertNotNull(
            HorizonGeoBiomeAtlas.decodeAtlasJson(json, HorizonGeoBiomeAtlas.ATLAS_V1_SHA256)
        )
        assertNull(HorizonGeoBiomeAtlas.decodeAtlasJson(json, "0".repeat(64)))
        assertNull(
            HorizonGeoBiomeAtlas.decodeAtlasJson(
                json.replace("Williamsburg", "Tamperedburg"),
                HorizonGeoBiomeAtlas.ATLAS_V1_SHA256,
            )
        )
        assertNull(
            HorizonGeoBiomeAtlas.decodeAtlasJson(
                json.replace("vipi-horizon-world-geo-biomes-v1", "wrong-format"),
                null,
            )
        )
    }

    @Test
    fun biomeBlenderWeightsNormalizeAndTransitionSmoothly() {
        val atlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1
        val zones =
            listOf(
                HorizonBiomeBlendZone(0.05f, atlas.resolveById("us/nyc/brooklyn/williamsburg")!!),
                HorizonBiomeBlendZone(
                    0.50f,
                    atlas.resolveById("ch/bernese_oberland/lauterbrunnen")!!,
                ),
                HorizonBiomeBlendZone(0.95f, atlas.resolveById("au/sydney/manly/beachfront")!!),
            )
        for (step in 0..20) {
            val x = step / 20f
            val s = HorizonBiomeBlender.sample(x, zones)
            val sum = s.weights.sum()
            assertEquals("Weights must sum to 1.0 at x=$x", 1f, sum, 0.001f)
            assertTrue(s.effectiveDensity in 0.1f..1.0f)
        }
        val left = HorizonBiomeBlender.sample(0.05f, zones)
        val mid = HorizonBiomeBlender.sample(0.275f, zones)
        val center = HorizonBiomeBlender.sample(0.50f, zones)
        assertEquals(0, left.dominantIndex)
        assertEquals(1, center.dominantIndex)
        assertEquals(0.5f, mid.weights[0], 0.01f)
        assertEquals(0.5f, mid.weights[1], 0.01f)
        assertTrue(
            mid.effectiveDensity < left.effectiveDensity &&
                mid.effectiveDensity > center.effectiveDensity
        )
    }
}
