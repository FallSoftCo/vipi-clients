package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonPlaceScenePackV1CoreTest {
    private val pack by lazy { HorizonPlaceScenePackCodec.PLACE_SCENES_V1 }

    @Test
    fun loadsPinnedPlaceScenePackWithinBudgetAndAllLayersPresent() {
        val gz =
            HorizonPlaceScenePackCodec::class
                .java
                .getResourceAsStream(HorizonPlaceScenePackCodec.RESOURCE_PATH)!!
                .use { it.readBytes() }
        assertTrue(gz.size <= HorizonPlaceScenePackCodec.MAX_PACK_GZIP_BYTES)
        assertEquals(960f, pack.viewBoxW, 0.01f)
        assertEquals(320f, pack.viewBoxH, 0.01f)
        assertEquals(232f, pack.groundY, 0.01f)
        assertEquals(8, pack.layerOrder.size)

        val wbg = pack.byId("us/nyc/brooklyn/williamsburg")
        assertNotNull(wbg)
        assertEquals("Williamsburg", wbg!!.name)
        assertTrue(wbg.totalPrimitives() >= 300)
        for (layer in pack.layerOrder) {
            assertTrue(
                "Expected non-empty layer $layer for Williamsburg",
                wbg.layerPrimitives(layer).isNotEmpty(),
            )
        }
        assertTrue(wbg.layerPrimitives("nonexistent_layer").isEmpty())
        assertNull(pack.byId("missing/place"))
    }

    @Test
    fun matchesCanonicalGoldenVectorsFile() {
        val vecFile = File("../../qa/protocol/horizon/place-scenes-v1-vectors.json")
        assertTrue(vecFile.isFile)
        val root = (CollabJsonValue.parse(vecFile.readText()) as CollabJsonValue.Obj).entries
        val audit = (root["pack_audit"] as CollabJsonValue.Obj).entries
        assertEquals(
            audit["canonical_json_sha256"]!!.asStringOrNull(),
            HorizonPlaceScenePackCodec.PACK_V1_SHA256,
        )
        assertEquals(audit["scene_count"]!!.asLongOrNull()?.toInt(), pack.scenes.size)

        val vecScenes = (root["scenes"] as CollabJsonValue.Arr).items
        for (item in vecScenes) {
            val m = (item as CollabJsonValue.Obj).entries
            val id = m["id"]!!.asStringOrNull()!!
            val expectedTotal = m["total_primitives"]!!.asLongOrNull()!!.toInt()
            val scene = pack.byId(id)
            assertNotNull("Missing scene $id", scene)
            assertEquals(expectedTotal, scene!!.totalPrimitives())
        }
    }

    @Test
    fun failsClosedOnTamperedShaWrongFormatEmptyScenesOrEmptyLayers() {
        val gz =
            HorizonPlaceScenePackCodec::class
                .java
                .getResourceAsStream(HorizonPlaceScenePackCodec.RESOURCE_PATH)!!
                .use { it.readBytes() }
        val json = HorizonBuildingPackCodec.gunzipUtf8(gz)
        assertNull(HorizonPlaceScenePackCodec.decodePackJson(json, "0".repeat(64)))
        assertNull(
            HorizonPlaceScenePackCodec.decodePackJson(
                json.replace("vipi-horizon-place-scenes-v1", "bad-format")
            )
        )
        assertNull(
            HorizonPlaceScenePackCodec.decodePackJson(
                """{"format":"vipi-horizon-place-scenes-v1","version":1,"viewBoxW":960,"viewBoxH":320,"groundY":232,"layerOrder":[123,"sky_haze"],"scenes":[{"id":"a","name":"A","subtitle":"","layers":{"sky_haze":[{"t":"r","x":0,"y":0,"w":10,"h":10,"f":"#FFFFFF"}]}}]}"""
            )
        )
        assertNull(
            HorizonPlaceScenePackCodec.decodePackJson(
                """{"format":"vipi-horizon-place-scenes-v1","version":1,"viewBoxW":960,"viewBoxH":320,"groundY":232,"layerOrder":["sky_haze"],"scenes":[]}"""
            )
        )
        assertNull(
            HorizonPlaceScenePackCodec.decodePackJson(
                """{"format":"vipi-horizon-place-scenes-v1","version":1,"viewBoxW":960,"viewBoxH":320,"groundY":232,"layerOrder":["sky_haze"],"scenes":[{"id":"a","name":"A","subtitle":"","layers":{"sky_haze":[]}}]}"""
            )
        )
    }
}
