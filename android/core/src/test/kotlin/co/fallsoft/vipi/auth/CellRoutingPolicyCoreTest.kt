package co.fallsoft.vipi.auth

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Loads `qa/protocol/cell-routing-vectors-v1.json` directly and asserts exact parity with Swift
 * `VipiCoreTests.CellRoutingPolicyTests`.
 */
class CellRoutingPolicyCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixture()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) { "Failed to parse ${file.absolutePath}" }
    }

    private fun locateFixture(): File =
        listOf(
                File("../../qa/protocol/cell-routing-vectors-v1.json"),
                File("../qa/protocol/cell-routing-vectors-v1.json"),
                File("qa/protocol/cell-routing-vectors-v1.json"),
            )
            .firstOrNull { it.isFile }
            ?: error("Could not locate qa/protocol/cell-routing-vectors-v1.json")

    private fun CollabJsonValue?.asNullableString(): String? =
        when (this) {
            null,
            CollabJsonValue.Null -> null
            is CollabJsonValue.Str -> value
            else -> error("Expected JSON string or null, got $this")
        }

    @Test
    fun allResolveVectorsMatchCanonicalFixture() {
        val vectors = root.entries["vectors"] as CollabJsonValue.Arr
        for (entry in vectors.items) {
            val obj = entry as CollabJsonValue.Obj
            val id = (obj.entries["id"] as CollabJsonValue.Str).value
            val bootstrap = (obj.entries["bootstrap_base_url"] as CollabJsonValue.Str).value
            val candidate = obj.entries["candidate"].asNullableString()
            val expected = obj.entries["expected"].asNullableString()
            val actual = CellRoutingPolicy.resolvePinnedHomeCellUrl(candidate, bootstrap)
            assertEquals("vector '$id' failed", expected, actual)
        }
    }

    @Test
    fun allTrustedHostVectorsMatchCanonicalFixture() {
        val vectors = root.entries["trusted_host_vectors"] as CollabJsonValue.Arr
        for (entry in vectors.items) {
            val obj = entry as CollabJsonValue.Obj
            val bootstrap = (obj.entries["bootstrap_base_url"] as CollabJsonValue.Str).value
            val host = (obj.entries["host"] as CollabJsonValue.Str).value
            val expected = (obj.entries["expected"] as CollabJsonValue.Bool).value
            val actual = CellRoutingPolicy.isTrustedApiHost(host, bootstrap)
            assertEquals("trusted host '$host' for '$bootstrap'", expected, actual)
        }
    }

    @Test
    fun effectiveApiBaseUrlFallsBackToBootstrapWhenInvalid() {
        assertEquals(
            "https://api.mambovipi.app",
            CellRoutingPolicy.effectiveApiBaseUrl(
                bootstrapBaseUrl = "https://api.mambovipi.app",
                pinnedHomeCellUrl = "https://evil.com",
            ),
        )
        assertEquals(
            "https://eu.api.mambovipi.app",
            CellRoutingPolicy.effectiveApiBaseUrl(
                bootstrapBaseUrl = "https://api.mambovipi.app",
                pinnedHomeCellUrl = "https://EU.api.mambovipi.app/",
            ),
        )
        assertEquals(
            "https://api.mambovipi.app",
            CellRoutingPolicy.effectiveApiBaseUrl(
                bootstrapBaseUrl = "https://api.mambovipi.app",
                pinnedHomeCellUrl = null,
            ),
        )
    }

    @Test
    fun bootstrapBaseUrlHelperSwitchesBetweenDefaultAndMesh() {
        assertEquals("https://api.mambovipi.app", CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL)
        assertEquals("https://mesh.api.mambovipi.app", CellRoutingPolicy.MESH_BOOTSTRAP_BASE_URL)
        assertEquals(
            "https://api.mambovipi.app",
            CellRoutingPolicy.bootstrapBaseUrl(useMeshBootstrap = false),
        )
        assertEquals(
            "https://mesh.api.mambovipi.app",
            CellRoutingPolicy.bootstrapBaseUrl(useMeshBootstrap = true),
        )
        assertEquals(
            "https://eu.api.mambovipi.app",
            CellRoutingPolicy.resolvePinnedHomeCellUrl(
                candidate = "https://eu.api.mambovipi.app/",
                bootstrapBaseUrl = CellRoutingPolicy.MESH_BOOTSTRAP_BASE_URL,
            ),
        )
        assertEquals(
            true,
            CellRoutingPolicy.isTrustedApiHost(
                "mesh.api.mambovipi.app",
                CellRoutingPolicy.MESH_BOOTSTRAP_BASE_URL,
            ),
        )
        assertEquals(
            true,
            CellRoutingPolicy.isTrustedApiHost(
                "ash.api.mambovipi.app",
                CellRoutingPolicy.MESH_BOOTSTRAP_BASE_URL,
            ),
        )
        assertEquals(
            false,
            CellRoutingPolicy.isTrustedApiHost(
                "sandbox.api.mambovipi.app",
                CellRoutingPolicy.MESH_BOOTSTRAP_BASE_URL,
            ),
        )
    }
}
