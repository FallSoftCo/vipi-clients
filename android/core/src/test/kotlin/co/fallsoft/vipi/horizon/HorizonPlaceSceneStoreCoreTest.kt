package co.fallsoft.vipi.horizon

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.mirror.MirrorPackCodec
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonPlaceSceneStoreCoreTest {
    private fun gzipUtf8(text: String): ByteArray {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return baos.toByteArray()
    }

    private fun sampleShardJson(id: String, name: String): String =
        """{"format":"vipi-horizon-place-scenes-v1","version":1,"viewBoxW":960,"viewBoxH":320,"groundY":232,"layerOrder":["sky_haze"],"scenes":[{"id":"$id","name":"$name","subtitle":"","layers":{"sky_haze":[{"t":"r","x":0,"y":0,"w":10,"h":10,"f":"#FFFFFF"}]}}]}"""

    @Test
    fun defaultStoreMatchesCanonicalManifestVectorsAndRoutesCoreScenes() {
        val store = HorizonPlaceSceneStore.DEFAULT
        val vecFile = File("../../qa/protocol/horizon/place-scenes-manifest-v1-vectors.json")
        assertTrue(vecFile.isFile)
        val root = (CollabJsonValue.parse(vecFile.readText()) as CollabJsonValue.Obj).entries
        assertEquals(
            root["manifest_sha256"]!!.asStringOrNull(),
            HorizonPlaceSceneStore.MANIFEST_V1_SHA256,
        )
        assertEquals(root["total_scenes"]!!.asLongOrNull()?.toInt(), store.allPlaceIds().size)
        val bronx = store.byId("us/nyc/bronx")
        assertNotNull(bronx)
        assertEquals("The Bronx", bronx!!.name)
        assertEquals(1793, bronx.totalPrimitives())
        assertTrue(store.cachedShardIds().isEmpty())
        assertNull(store.byId("unknown/place"))
    }

    @Test
    fun bundledFourShardsLoadAndEvictLruAtCap() {
        val store = HorizonPlaceSceneStore(HorizonPlaceSceneStore.DEFAULT.manifest, maxShards = 2)
        assertEquals("The Bronx", store.byId("us/nyc/bronx")?.name) // core (pinned separately)
        assertEquals("Riverdale", store.byId("us/nyc/bronx/riverdale")?.name) // shard-02
        assertEquals("Val d'Orcia", store.byId("it/tuscany/val_dorcia")?.name) // shard-03
        assertEquals(listOf("shard-02", "shard-03"), store.cachedShardIds())
        // Touch shard-02 so shard-03 becomes LRU and is evicted when shard-04 loads.
        assertEquals("Riverdale", store.byId("us/nyc/bronx/riverdale")?.name)
        assertEquals("Amsterdam", store.byId("nl/amsterdam")?.name) // shard-04
        assertEquals(listOf("shard-02", "shard-04"), store.cachedShardIds())
        // Touch shard-04 so shard-02 becomes LRU and is evicted when shard-05 loads.
        assertEquals("Amsterdam", store.byId("nl/amsterdam")?.name)
        assertEquals("Setagaya", store.byId("jp/tokyo/setagaya")?.name) // shard-05
        assertEquals(listOf("shard-04", "shard-05"), store.cachedShardIds())
    }

    @Test
    fun enforcesShardShaVerificationAndBoundedLruEviction() {
        val payloads = HashMap<String, ByteArray>()
        val metas = HashMap<String, HorizonPlaceSceneShardEntry>()
        val places = HashMap<String, String>()
        for (idx in 1..4) {
            val sid = "s$idx"
            val pid = "test/p$idx"
            val json = sampleShardJson(pid, "Place $idx")
            val gz = gzipUtf8(json)
            val res = "$sid.json.gz"
            payloads[res] = gz
            metas[sid] =
                HorizonPlaceSceneShardEntry(
                    shardId = sid,
                    resource = res,
                    sha256 = MirrorPackCodec.sha256Hex(json),
                    gzipBytes = gz.size,
                    maxGzipBytes = 819_200,
                    sceneCount = 1,
                )
            places[pid] = sid
        }
        val manifest = HorizonPlaceSceneManifest(1, 819_200, metas, places)
        val store =
            HorizonPlaceSceneStore(manifest, maxShards = 2, resourceLoader = { payloads[it] })

        assertEquals("Place 1", store.byId("test/p1")?.name)
        assertEquals("Place 2", store.byId("test/p2")?.name)
        assertEquals(listOf("s1", "s2"), store.cachedShardIds())
        // Touch p1 so s2 becomes LRU and gets evicted when s3 loads.
        assertEquals("Place 1", store.byId("test/p1")?.name)
        assertEquals("Place 3", store.byId("test/p3")?.name)
        assertEquals(listOf("s1", "s3"), store.cachedShardIds())
        // Tamper s4 payload -> must fail closed and NOT evict existing cache!
        payloads["s4.json.gz"] = gzipUtf8(sampleShardJson("test/p4", "Tampered"))
        assertNull(store.byId("test/p4"))
        assertEquals(listOf("s1", "s3"), store.cachedShardIds())
    }

    @Test
    fun rejectsInvalidManifestsPathTraversalAndOversizedOrMismatchedShards() {
        val validManifest =
            """{"format":"vipi-horizon-place-scenes-manifest-v1","version":1,"maxShardGzipBytes":819200,"shards":{"s":{"resource":"ok.gz","sha256":"${"a".repeat(64)}","gzipBytes":10,"maxGzipBytes":100,"sceneCount":1}},"places":{"a":"s"}}"""
        assertNotNull(HorizonPlaceSceneStore.decodeManifestJson(validManifest))
        assertNull(HorizonPlaceSceneStore.decodeManifestJson(validManifest, "0".repeat(64)))
        assertNull(HorizonPlaceSceneStore.loadBundledResource("../secret.json"))
        assertNull(HorizonPlaceSceneStore.loadBundledResource("../mirror/core-pack-v3.json.gz"))
        assertNull(
            HorizonPlaceSceneStore.decodeManifestJson(
                """{"format":"vipi-horizon-place-scenes-manifest-v1","version":1,"maxShardGzipBytes":819200,"shards":{"s":{"resource":"../x.gz","sha256":"${"a".repeat(64)}","gzipBytes":10,"maxGzipBytes":100,"sceneCount":1}},"places":{"a":"s"}}"""
            )
        )
        assertNull(
            HorizonPlaceSceneStore.decodeManifestJson(
                """{"format":"vipi-horizon-place-scenes-manifest-v1","version":1,"maxShardGzipBytes":819200,"shards":{"s":{"resource":"ok.gz","sha256":"${"a".repeat(64)}","gzipBytes":10,"maxGzipBytes":100,"sceneCount":1}},"places":{"a":"missing"}}"""
            )
        )
        // Scene count mismatch inside valid SHA-pinned shard fails closed.
        val json = sampleShardJson("test/p1", "Place 1")
        val gz = gzipUtf8(json)
        val meta =
            HorizonPlaceSceneShardEntry(
                "s1",
                "s1.gz",
                MirrorPackCodec.sha256Hex(json),
                gz.size,
                819_200,
                2,
            )
        val store =
            HorizonPlaceSceneStore(
                HorizonPlaceSceneManifest(
                    1,
                    819_200,
                    mapOf("s1" to meta),
                    mapOf("test/p1" to "s1"),
                ),
                resourceLoader = { gz },
            )
        assertNull(store.byId("test/p1"))
    }
}
