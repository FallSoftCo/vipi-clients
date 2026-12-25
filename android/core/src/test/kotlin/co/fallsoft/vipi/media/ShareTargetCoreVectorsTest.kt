package co.fallsoft.vipi.media

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loads `qa/protocol/share-target-vectors-v1.json` directly and asserts exact parity with Swift
 * `VipiCoreTests.ShareTargetVectorTests`.
 */
class ShareTargetCoreVectorsTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixture()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) { "Failed to parse ${file.absolutePath}" }
    }

    private fun locateFixture(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/share-target-vectors-v1.json"),
                File("../qa/protocol/share-target-vectors-v1.json"),
                File("qa/protocol/share-target-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate qa/protocol/share-target-vectors-v1.json")
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    @Test
    fun constantsMatchGoldenVectors() {
        val c = root.entries["constants"] as CollabJsonValue.Obj
        assertEquals(
            (c.entries["max_file_bytes"] as CollabJsonValue.IntNum).value,
            ShareTargetPolicy.MAX_FILE_BYTES,
        )
        assertEquals(
            (c.entries["max_items"] as CollabJsonValue.IntNum).value.toInt(),
            ShareTargetPolicy.MAX_ITEMS,
        )
        assertEquals(
            (c.entries["max_custom_sound_duration_ms"] as CollabJsonValue.IntNum).value,
            ShareTargetPolicy.MAX_CUSTOM_SOUND_DURATION_MS,
        )
        assertEquals(
            (c.entries["staged_share_ttl_ms"] as CollabJsonValue.IntNum).value,
            ShareTargetPolicy.STAGED_SHARE_TTL_MS,
        )
        assertEquals(
            (c.entries["max_filename_length"] as CollabJsonValue.IntNum).value.toInt(),
            ShareTargetPolicy.MAX_FILENAME_LENGTH,
        )
        assertEquals(
            (c.entries["share_app_group_id"] as CollabJsonValue.Str).value,
            ShareTargetPolicy.SHARE_APP_GROUP_ID,
        )
        assertEquals(
            (c.entries["share_url_scheme"] as CollabJsonValue.Str).value,
            ShareTargetPolicy.SHARE_URL_SCHEME,
        )
    }

    @Test
    fun filenameSanitizationMatchesAllGoldenVectors() {
        val cases = (root.entries["filename_cases"] as CollabJsonValue.Arr).items
        assertTrue(cases.isNotEmpty())
        for (rawCase in cases) {
            val obj = rawCase as CollabJsonValue.Obj
            val name = (obj.entries["name"] as CollabJsonValue.Str).value
            val input = (obj.entries["input"] as CollabJsonValue.Str).value
            val expected = (obj.entries["expected"] as CollabJsonValue.Str).value
            val actual = ShareTargetCore.sanitizeFilename(input)
            assertEquals("filename case '$name'", expected, actual)
            assertTrue(
                "length <= 120 for '$name'",
                actual.length <= ShareTargetPolicy.MAX_FILENAME_LENGTH,
            )
            assertFalse("no traversal for '$name'", actual.contains(".."))
            assertFalse("no slash for '$name'", actual.contains('/') || actual.contains('\\'))
            assertFalse("no NUL for '$name'", actual.contains('\u0000'))
        }
    }

    @Test
    fun magicByteValidationMatchesAllGoldenVectors() {
        val cases = (root.entries["magic_byte_cases"] as CollabJsonValue.Arr).items
        assertTrue(cases.isNotEmpty())
        for (rawCase in cases) {
            val obj = rawCase as CollabJsonValue.Obj
            val name = (obj.entries["name"] as CollabJsonValue.Str).value
            val filename = (obj.entries["filename"] as CollabJsonValue.Str).value
            val declaredMime = (obj.entries["declared_mime"] as? CollabJsonValue.Str)?.value
            val header = hexToBytes((obj.entries["header_hex"] as CollabJsonValue.Str).value)
            val expectedSniffed =
                (obj.entries["expected_sniffed_mime"] as? CollabJsonValue.Str)?.value
            val expectedEffective =
                (obj.entries["expected_effective_mime"] as CollabJsonValue.Str).value
            val expectedSpoofed = (obj.entries["expected_spoofed"] as CollabJsonValue.Bool).value
            val expectedRejected = (obj.entries["expected_rejected"] as CollabJsonValue.Bool).value

            val actual = ShareTargetCore.inspectMagicBytes(header, filename, declaredMime)
            assertEquals("sniffed '$name'", expectedSniffed, actual.sniffedMime)
            assertEquals("effective '$name'", expectedEffective, actual.effectiveMime)
            assertEquals("spoofed '$name'", expectedSpoofed, actual.spoofedExtension)
            assertEquals("rejected '$name'", expectedRejected, actual.rejected)
        }
    }

    @Test
    fun classifyTextOrUrlMatchesAllGoldenVectors() {
        val cases = (root.entries["classify_text_cases"] as CollabJsonValue.Arr).items
        assertTrue(cases.isNotEmpty())
        for (rawCase in cases) {
            val obj = rawCase as CollabJsonValue.Obj
            val input = (obj.entries["input"] as CollabJsonValue.Str).value
            val expected = (obj.entries["expected_kind"] as CollabJsonValue.Str).value
            assertEquals(input, expected, ShareTargetCore.classifyTextOrUrl(input).wireName)
        }
    }

    @Test
    fun routingMatchesAllGoldenVectors() {
        val cases = (root.entries["routing_cases"] as CollabJsonValue.Arr).items
        assertTrue(cases.isNotEmpty())
        for (rawCase in cases) {
            val obj = rawCase as CollabJsonValue.Obj
            val name = (obj.entries["name"] as CollabJsonValue.Str).value
            val isSignedIn = (obj.entries["is_signed_in"] as CollabJsonValue.Bool).value
            val isGuest = (obj.entries["is_guest"] as CollabJsonValue.Bool).value
            val itemList =
                (obj.entries["items"] as CollabJsonValue.Arr).items.map { entry ->
                    val item = entry as CollabJsonValue.Obj
                    ShareItemDescriptor(
                        kind =
                            requireNotNull(
                                SharePayloadKind.fromWireName(
                                    (item.entries["kind"] as CollabJsonValue.Str).value
                                )
                            ),
                        sizeBytes = (item.entries["size_bytes"] as CollabJsonValue.IntNum).value,
                        durationMs =
                            (item.entries["duration_ms"] as? CollabJsonValue.IntNum)?.value,
                    )
                }
            val expectedPrimary = (obj.entries["expected_primary"] as? CollabJsonValue.Str)?.value
            val expectedAccepted =
                (obj.entries["expected_accepted"] as CollabJsonValue.IntNum).value.toInt()
            val expectedTruncated =
                (obj.entries["expected_truncated"] as CollabJsonValue.IntNum).value.toInt()
            val expectedGuestAllowed =
                (obj.entries["expected_guest_allowed"] as CollabJsonValue.Bool).value
            val expectedReason =
                (obj.entries["expected_rejected_reason"] as? CollabJsonValue.Str)?.value

            val result =
                ShareTargetCore.routeShare(itemList, isGuest = isGuest, isSignedIn = isSignedIn)
            assertEquals("primary '$name'", expectedPrimary, result.primaryDestination?.wireName)
            assertEquals("accepted '$name'", expectedAccepted, result.acceptedItems.size)
            assertEquals("truncated '$name'", expectedTruncated, result.truncatedCount)
            assertEquals("guestAllowed '$name'", expectedGuestAllowed, result.guestAllowed)
            assertEquals("rejectedReason '$name'", expectedReason, result.rejectedReason)
        }
    }

    @Test
    fun ttlSweepMatchesAllGoldenVectors() {
        val cases = (root.entries["ttl_cases"] as CollabJsonValue.Arr).items
        assertTrue(cases.isNotEmpty())
        for (rawCase in cases) {
            val obj = rawCase as CollabJsonValue.Obj
            val name = (obj.entries["name"] as CollabJsonValue.Str).value
            val createdAt = (obj.entries["created_at_ms"] as CollabJsonValue.IntNum).value
            val nowMs = (obj.entries["now_ms"] as CollabJsonValue.IntNum).value
            val expected = (obj.entries["expected_expired"] as CollabJsonValue.Bool).value
            assertEquals(
                "ttl '$name'",
                expected,
                ShareTargetCore.isStagedShareExpired(createdAt, nowMs),
            )
        }
    }
}
