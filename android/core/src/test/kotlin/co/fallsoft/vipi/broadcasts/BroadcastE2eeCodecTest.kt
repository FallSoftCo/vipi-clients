package co.fallsoft.vipi.broadcasts

import java.io.File
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies 100% of valid and invalid cross-platform vectors in `qa/protocol/broadcast-e2ee-v1.json`
 * (shared byte-for-byte with Swift 6).
 */
class BroadcastE2eeCodecTest {
    private val root: BroadcastJson.ObjVal by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/broadcast-e2ee-v1.json"),
                File("../qa/protocol/broadcast-e2ee-v1.json"),
                File("qa/protocol/broadcast-e2ee-v1.json"),
            )
        val file = candidates.firstOrNull { it.isFile } ?: error("Missing broadcast-e2ee-v1.json")
        requireNotNull(BroadcastJson.parse(file.readText(Charsets.UTF_8)) as? BroadcastJson.ObjVal)
    }

    private fun BroadcastJson.ObjVal.str(k: String): String =
        requireNotNull(entries[k]?.strictString())

    private fun BroadcastJson.ObjVal.arr(k: String): List<BroadcastJson> =
        (entries[k] as BroadcastJson.ArrVal).items

    @Test
    fun validVectorsMatchDeterministicEncryptDecryptAndHeaderRoundTrip() {
        val valid = root.arr("valid_vectors")
        assertTrue("Expected at least 2 valid vectors", valid.size >= 2)
        for (raw in valid) {
            val vec = raw as BroadcastJson.ObjVal
            val name = vec.str("name")
            val broadcastId = vec.str("broadcast_id")
            val keyBytes = Base64.getDecoder().decode(vec.str("key_b64"))
            val ivBytes = Base64.getDecoder().decode(vec.str("iv_b64"))
            val plaintext = vec.str("plaintext_utf8")
            val expectedCtB64 = vec.str("ciphertext_b64")
            val headerJson = vec.str("header_json")

            // 1. Deterministic encrypt byte-for-byte parity with golden fixture.
            val actualCtB64 =
                BroadcastE2eeCodec.encryptToBase64(plaintext, broadcastId, keyBytes, ivBytes)
            assertEquals("encrypt mismatch for $name", expectedCtB64, actualCtB64)

            // 2. Decrypt parity (case-insensitive broadcast_id AAD canonicalization).
            assertEquals(
                "decrypt mismatch for $name",
                plaintext,
                BroadcastE2eeCodec.decryptFromBase64(expectedCtB64, broadcastId, keyBytes),
            )
            assertEquals(
                "uppercase broadcast_id AAD must canonicalize to lowercase for $name",
                plaintext,
                BroadcastE2eeCodec.decryptFromBase64(
                    expectedCtB64,
                    broadcastId.uppercase(),
                    keyBytes,
                ),
            )

            // 3. Header JSON decode + re-encode parity.
            val decodedHeader = BroadcastE2eeCodec.decodeHeaderJson(headerJson, broadcastId)
            assertNotNull("header decode failed for $name", decodedHeader)
            requireNotNull(decodedHeader)
            assertEquals(1, decodedHeader.version)
            assertEquals(broadcastId.lowercase(), decodedHeader.broadcastId)
            assertArrayEquals(keyBytes, decodedHeader.keyBytes)
            val reEncoded =
                BroadcastE2eeCodec.encodeHeaderJson(
                    broadcastId = decodedHeader.broadcastId,
                    keyBytes = decodedHeader.keyBytes,
                    senderName = decodedHeader.senderName,
                )
            val reDecoded = BroadcastE2eeCodec.decodeHeaderJson(reEncoded, broadcastId)
            assertEquals(decodedHeader, reDecoded)
        }
    }

    @Test
    fun invalidVectorsAllFailClosed() {
        val invalid = root.arr("invalid_vectors")
        assertTrue("Expected at least 3 invalid vectors", invalid.size >= 3)
        for (raw in invalid) {
            val vec = raw as BroadcastJson.ObjVal
            val name = vec.str("name")
            val broadcastId = vec.str("broadcast_id")
            val keyBytes = Base64.getDecoder().decode(vec.str("key_b64"))
            val ctB64 = vec.str("ciphertext_b64")
            assertNull(
                "invalid vector $name MUST fail decryption",
                BroadcastE2eeCodec.decryptFromBase64(ctB64, broadcastId, keyBytes),
            )
        }
    }

    @Test
    fun headerAndPacketRejectMalformedOrMismatchedInputs() {
        val validId = "4e289f2e-f894-4e4a-951e-14d41db54811"
        val otherId = "9b71c2a0-41fd-4c0c-8d19-2f44b8f19002"
        val key = BroadcastE2eeCodec.generateKey()
        val keyB64 = Base64.getEncoder().encodeToString(key)

        // Wrong broadcast_id in header
        val header = BroadcastE2eeCodec.encodeHeaderJson(validId, key, "Quiet\nOyster")
        assertNull(BroadcastE2eeCodec.decodeHeaderJson(header, otherId))
        val parsed = BroadcastE2eeCodec.decodeHeaderJson(header, validId)
        assertEquals("Quiet Oyster", parsed?.senderName)

        // Wrong version
        val badVer = """{"v":2,"broadcast_id":"$validId","key_b64":"$keyB64"}"""
        assertNull(BroadcastE2eeCodec.decodeHeaderJson(badVer, validId))

        // Wrong key size
        val shortKeyB64 = Base64.getEncoder().encodeToString(ByteArray(16) { 1 })
        val badKey = """{"v":1,"broadcast_id":"$validId","key_b64":"$shortKeyB64"}"""
        assertNull(BroadcastE2eeCodec.decodeHeaderJson(badKey, validId))

        // Truncated packet & wrong key size
        assertNull(BroadcastE2eeCodec.decryptBytes(ByteArray(31), validId, key))
        assertNull(
            BroadcastE2eeCodec.decryptBytes(
                BroadcastE2eeCodec.encryptBytes("hello", validId, key),
                validId,
                ByteArray(16),
            )
        )
    }
}
