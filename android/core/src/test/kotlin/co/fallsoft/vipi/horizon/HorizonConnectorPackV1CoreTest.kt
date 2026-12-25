package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonConnectorPackV1CoreTest {
    private val pack by lazy { HorizonConnectorPackCodec.CONNECTORS_PACK_V1 }

    @Test
    fun loadsPinnedPackWithinSizeBudgetAndCoversAll72DirectedTransitions() {
        val gz =
            HorizonConnectorPackCodec::class
                .java
                .getResourceAsStream(HorizonConnectorPackCodec.RESOURCE_PATH)!!
                .use { it.readBytes() }
        assertTrue(
            "Connector pack gzip size ${gz.size} exceeds ${HorizonConnectorPackCodec.MAX_PACK_GZIP_BYTES}",
            gz.size <= HorizonConnectorPackCodec.MAX_PACK_GZIP_BYTES,
        )
        assertEquals(9, pack.terrains.size)
        assertEquals(36, pack.connectors.size)
        assertEquals(140f, pack.viewBoxW, 0.01f)
        assertEquals(120f, pack.viewBoxH, 0.01f)
        assertEquals(72f, pack.groundY, 0.01f)

        var directedCount = 0
        for (left in pack.terrains) {
            assertNull("Same terrain $left must return null", pack.resolveConnector(left, left))
            for (right in pack.terrains) {
                if (left == right) continue
                val resolved = pack.resolveConnector(left, right)
                assertNotNull("Missing directed connector $left -> $right", resolved)
                val rev = pack.resolveConnector(right, left)
                assertNotNull("Missing reverse connector $right -> $left", rev)
                assertEquals(resolved!!.connector.id, rev!!.connector.id)
                assertTrue(
                    "Mirror symmetry violated for $left <-> $right",
                    resolved.mirrored != rev.mirrored,
                )
                assertTrue(
                    "Connector ${resolved.connector.id} must have primitives",
                    resolved.connector.primitives.isNotEmpty(),
                )
                assertTrue(
                    "Connector ${resolved.connector.id} must have litPrimitives for twilight glow",
                    resolved.connector.litPrimitives.isNotEmpty(),
                )
                directedCount++
            }
        }
        assertEquals(72, directedCount)
    }

    @Test
    fun matchesCanonicalGoldenVectorsFile() {
        val vecFile = File("../../qa/protocol/horizon/connectors-pack-v1-vectors.json")
        assertTrue("Missing vector file at ${vecFile.absolutePath}", vecFile.isFile)
        val root = (CollabJsonValue.parse(vecFile.readText()) as CollabJsonValue.Obj).entries
        val audit = (root["pack_audit"] as CollabJsonValue.Obj).entries
        assertEquals(
            audit["canonical_json_sha256"]!!.asStringOrNull(),
            HorizonConnectorPackCodec.PACK_V1_SHA256,
        )
        assertEquals(audit["connector_count"]!!.asLongOrNull()?.toInt(), pack.connectors.size)
        assertEquals(audit["terrain_count"]!!.asLongOrNull()?.toInt(), pack.terrains.size)

        val heroes = (root["hero_lookup_vectors"] as CollabJsonValue.Arr).items
        assertTrue(heroes.isNotEmpty())
        for (item in heroes) {
            val m = (item as CollabJsonValue.Obj).entries
            val left = m["left"]!!.asStringOrNull()!!
            val right = m["right"]!!.asStringOrNull()!!
            val expectedId = m["expectedId"]!!.asStringOrNull()!!
            val expectedMirrored = (m["expectedMirrored"] as CollabJsonValue.Bool).value
            val got = pack.resolveConnector(left, right)
            assertNotNull("Expected hero connector for $left -> $right", got)
            assertEquals(expectedId, got!!.connector.id)
            assertEquals(expectedMirrored, got.mirrored)
            assertNotNull("byId failed for $expectedId", pack.byId(expectedId))
        }
    }

    @Test
    fun failsClosedOnTamperedShaWrongFormatAndEmptyPrimitives() {
        val gz =
            HorizonConnectorPackCodec::class
                .java
                .getResourceAsStream(HorizonConnectorPackCodec.RESOURCE_PATH)!!
                .use { it.readBytes() }
        val json = HorizonBuildingPackCodec.gunzipUtf8(gz)
        assertNull(HorizonConnectorPackCodec.decodePackJson(json, "0".repeat(64)))
        assertNull(
            HorizonConnectorPackCodec.decodePackJson(
                json.replace("vipi-horizon-connectors-pack-v1", "bad-format")
            )
        )
        assertNull(HorizonConnectorPackCodec.decodePackJson("{not valid"))

        val singleTerrainJson =
            """{"format":"vipi-horizon-connectors-pack-v1","version":1,"viewBoxW":140,"viewBoxH":120,"groundY":72,"terrains":["only_one"],"connectors":[]}"""
        assertNull(HorizonConnectorPackCodec.decodePackJson(singleTerrainJson))

        val emptyPrimsJson =
            """{"format":"vipi-horizon-connectors-pack-v1","version":1,"viewBoxW":140,"viewBoxH":120,"groundY":72,"terrains":["a","b"],"connectors":[{"id":"a__b","name":"Bad","leftTerrain":"a","rightTerrain":"b","kind":"bridge","primitives":[],"litPrimitives":[]}]}"""
        assertNull(HorizonConnectorPackCodec.decodePackJson(emptyPrimsJson))

        val direct = pack.resolveConnector("irregular_cobbles", "alpine_meadow_stream")!!
        assertFalse(direct.mirrored)
        assertTrue(direct.connector.litPrimitives.isNotEmpty())
        assertNull(pack.resolveConnector("unknown_a", "unknown_b"))
        assertNull(pack.byId("missing__id"))
    }
}
