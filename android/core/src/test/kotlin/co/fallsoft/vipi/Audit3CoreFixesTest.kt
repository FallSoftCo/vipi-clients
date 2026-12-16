package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.groups.CompactGroupControl
import co.fallsoft.vipi.groups.CompactGroupControlAction
import co.fallsoft.vipi.groups.CompactGroupControlDelta
import co.fallsoft.vipi.groups.GroupsV2ControlValidator
import co.fallsoft.vipi.groups.GroupsV2Member
import co.fallsoft.vipi.groups.GroupsV2Role
import co.fallsoft.vipi.groups.GroupsV2RoleChange
import co.fallsoft.vipi.groups.GroupsV2Roster
import co.fallsoft.vipi.groups.GroupsV2RosterHash
import co.fallsoft.vipi.groups.GroupsV2ValidationError
import co.fallsoft.vipi.groups.GroupsV2ValidationException
import co.fallsoft.vipi.pronunciation.PronunciationCatalogErrorCode
import co.fallsoft.vipi.pronunciation.PronunciationCatalogParseException
import co.fallsoft.vipi.pronunciation.PronunciationCatalogParser
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Pure-JVM regression tests covering Round-3 Audit `:core` security & parity fixes:
 * - A-P0-1: Groups v2 non-admin title-key lock & epoch binding (`INVALID_TITLE_KEY`,
 *   `INVALID_EPOCH`)
 * - A-P2-7: CollabJsonCodec lone UTF-16 surrogate rejection & Unicode scalar key ordering
 * - F-P0-2 / F-P1-1 / F-P1-3 / F-P2-1: 3-way PronunciationTextNormalizer parity & ISO aliases
 * - F-P1-2: Legacy & content-hashed CDN pack/bloom catalog URL validation
 */
class Audit3CoreFixesTest {
    private val groupId = "11111111-1111-4111-8111-111111111111"
    private val ownerId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    private val memberId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"

    private fun baseRoster(): GroupsV2Roster =
        GroupsV2Roster(
            groupId = groupId,
            epoch = 2,
            revision = 1,
            members =
                listOf(
                    GroupsV2Member(ownerId, GroupsV2Role.OWNER),
                    GroupsV2Member(memberId, GroupsV2Role.MEMBER),
                ),
            maxMembers = 500,
        )

    private fun validTitleKeyB64(): String =
        Base64.getEncoder().encodeToString(ByteArray(32) { (it + 7).toByte() })

    @Test
    fun aP0_1_nonAdminSelfRemoveCannotOverwriteTitleKeyOrForgeEpoch() {
        val roster = baseRoster()
        val prevHash = GroupsV2RosterHash.compute(roster)
        val afterRemoveMembers = listOf(GroupsV2Member(ownerId, GroupsV2Role.OWNER))
        val afterRemoveHash = GroupsV2RosterHash.compute(groupId, 2, afterRemoveMembers)
        val afterPromoteMembers =
            listOf(
                GroupsV2Member(ownerId, GroupsV2Role.OWNER),
                GroupsV2Member(memberId, GroupsV2Role.ADMIN),
            )
        val afterPromoteHash = GroupsV2RosterHash.compute(groupId, 2, afterPromoteMembers)
        val sameMembersNextRevHash = GroupsV2RosterHash.compute(groupId, 2, roster.members)

        // 1. Non-admin self-REMOVE carrying title_key_b64 MUST fail with INVALID_TITLE_KEY.
        val maliciousTitleKey =
            CompactGroupControl(
                groupId = groupId,
                action = CompactGroupControlAction.REMOVE,
                epoch = 2,
                fromRevision = 1,
                toRevision = 2,
                prevRosterHash = prevHash,
                nextRosterHash = afterRemoveHash,
                delta = CompactGroupControlDelta(removed = listOf(memberId)),
                actorId = memberId,
                titleKeyB64 = validTitleKeyB64(),
                rotateSenderKey = true,
            )
        try {
            GroupsV2ControlValidator.applyCompactControl(
                roster,
                maliciousTitleKey,
                authenticatedSender = memberId,
                envelopeEpoch = 2,
            )
            fail("Expected INVALID_TITLE_KEY for non-admin self-REMOVE with titleKeyB64")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals(GroupsV2ValidationError.INVALID_TITLE_KEY, ex.code)
            assertEquals("invalid_title_key", ex.code.wire)
        }

        // 2. Even OWNER/ADMIN REMOVE or ROLE_CHANGED carrying title_key_b64 MUST fail.
        val adminRemoveWithKey =
            CompactGroupControl(
                groupId = groupId,
                action = CompactGroupControlAction.REMOVE,
                epoch = 3,
                fromRevision = 1,
                toRevision = 2,
                prevRosterHash = prevHash,
                nextRosterHash = afterRemoveHash,
                delta = CompactGroupControlDelta(removed = listOf(memberId)),
                actorId = ownerId,
                titleKeyB64 = validTitleKeyB64(),
                rotateSenderKey = true,
            )
        try {
            GroupsV2ControlValidator.applyCompactControl(
                roster,
                adminRemoveWithKey,
                authenticatedSender = ownerId,
                envelopeEpoch = 3,
            )
            fail("Expected INVALID_TITLE_KEY for admin REMOVE with titleKeyB64")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals(GroupsV2ValidationError.INVALID_TITLE_KEY, ex.code)
        }

        val adminRoleWithKey =
            CompactGroupControl(
                groupId = groupId,
                action = CompactGroupControlAction.ROLE_CHANGED,
                epoch = 2,
                fromRevision = 1,
                toRevision = 2,
                prevRosterHash = prevHash,
                nextRosterHash = afterPromoteHash,
                delta =
                    CompactGroupControlDelta(
                        roleChanges = listOf(GroupsV2RoleChange(memberId, GroupsV2Role.ADMIN))
                    ),
                actorId = ownerId,
                titleKeyB64 = validTitleKeyB64(),
            )
        try {
            GroupsV2ControlValidator.applyCompactControl(
                roster,
                adminRoleWithKey,
                authenticatedSender = ownerId,
                envelopeEpoch = 2,
            )
            fail("Expected INVALID_TITLE_KEY for admin ROLE_CHANGED with titleKeyB64")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals(GroupsV2ValidationError.INVALID_TITLE_KEY, ex.code)
        }

        // 3. Forged control.epoch = Int.MAX_VALUE vs server-authenticated envelopeEpoch = 2 MUST
        // fail.
        val forgedEpochLeave =
            CompactGroupControl(
                groupId = groupId,
                action = CompactGroupControlAction.REMOVE,
                epoch = Int.MAX_VALUE,
                fromRevision = 1,
                toRevision = 2,
                prevRosterHash = prevHash,
                nextRosterHash = afterRemoveHash,
                delta = CompactGroupControlDelta(removed = listOf(memberId)),
                actorId = memberId,
                rotateSenderKey = true,
            )
        try {
            GroupsV2ControlValidator.applyCompactControl(
                roster,
                forgedEpochLeave,
                authenticatedSender = memberId,
                envelopeEpoch = 2,
            )
            fail("Expected INVALID_EPOCH when control.epoch != envelopeEpoch")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals(GroupsV2ValidationError.INVALID_EPOCH, ex.code)
            assertEquals("invalid_epoch", ex.code.wire)
        }

        // 4. Legitimate non-admin self-REMOVE without titleKeyB64 and matching envelopeEpoch
        // succeeds.
        val validLeave =
            CompactGroupControl(
                groupId = groupId,
                action = CompactGroupControlAction.REMOVE,
                epoch = 2,
                fromRevision = 1,
                toRevision = 2,
                prevRosterHash = prevHash,
                nextRosterHash = afterRemoveHash,
                delta = CompactGroupControlDelta(removed = listOf(memberId)),
                actorId = memberId,
                rotateSenderKey = true,
            )
        val afterLeave =
            GroupsV2ControlValidator.applyCompactControl(
                roster,
                validLeave,
                authenticatedSender = memberId,
                envelopeEpoch = 2,
            )
        assertEquals(2, afterLeave.epoch)
        assertNull(afterLeave.roleOf(memberId))

        // 5. Legitimate OWNER TITLE_ROTATED with titleKeyB64 and matching envelopeEpoch succeeds.
        val validRotation =
            CompactGroupControl(
                groupId = groupId,
                action = CompactGroupControlAction.TITLE_ROTATED,
                epoch = 2,
                fromRevision = 1,
                toRevision = 2,
                prevRosterHash = prevHash,
                nextRosterHash = sameMembersNextRevHash,
                delta = CompactGroupControlDelta(titleRotated = true),
                actorId = ownerId,
                titleKeyB64 = validTitleKeyB64(),
            )
        val afterRot =
            GroupsV2ControlValidator.applyCompactControl(
                roster,
                validRotation,
                authenticatedSender = ownerId,
                envelopeEpoch = 2,
            )
        assertEquals(2, afterRot.revision)
    }

    @Test
    fun aP2_7_collabJsonRejectsLoneSurrogatesAndSortsKeysByUnicodeScalarCodePoint() {
        // Unpaired high/low/reversed surrogates rejected in JSON parser.
        assertNull(CollabJsonValue.parse("\"\\uD800\""))
        assertNull(CollabJsonValue.parse("\"\\uDC00\""))
        assertNull(CollabJsonValue.parse("\"\\uDC00\\uD800\""))
        assertNull(CollabJsonValue.parse("\"abc\\uD83Dxyz\""))
        assertNull(CollabJsonValue.parse("\"\uD800\""))

        // Valid supplementary pair parses and round-trips cleanly.
        val emoji = "\uD83D\uDE00" // U+1F600
        val parsedEmoji = CollabJsonValue.parse("\"\\uD83D\\uDE00\"")
        assertEquals(CollabJsonValue.Str(emoji), parsedEmoji)

        // Serializer rejects unpaired surrogates.
        try {
            CollabJsonValue.Str("bad\uD800surrogate").toCanonicalJson()
            fail("Expected IllegalArgumentException for lone high surrogate")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        try {
            CollabJsonValue.Str("bad\uDC00surrogate").toCanonicalJson()
            fail("Expected IllegalArgumentException for lone low surrogate")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        // Unicode scalar ordering: U+E000 (57344) MUST sort BEFORE U+1F600 (128512), matching
        // Swift.
        val bmpPua = "\uE000"
        val obj =
            CollabJsonValue.Obj(
                linkedMapOf(
                    emoji to CollabJsonValue.IntNum(2),
                    bmpPua to CollabJsonValue.IntNum(1),
                )
            )
        val canonical = obj.toCanonicalJson()
        val puaPos = canonical.indexOf(bmpPua)
        val emojiPos = canonical.indexOf(emoji)
        assertTrue(
            "Expected U+E000 ($puaPos) before U+1F600 ($emojiPos) in $canonical",
            puaPos in 0 until emojiPos,
        )
    }

    @Test
    fun fP0_2_and_fP1_1_and_fP1_3_and_fP2_1_threeWayNormalizerParity() {
        // F-P2-1: Language aliases
        assertEquals("he", PronunciationTextNormalizer.canonicalizeLanguage("iw"))
        assertEquals("he", PronunciationTextNormalizer.canonicalizeLanguage("iw-IL"))
        assertEquals("id", PronunciationTextNormalizer.canonicalizeLanguage("in"))
        assertEquals("no", PronunciationTextNormalizer.canonicalizeLanguage("nb"))
        assertEquals("no", PronunciationTextNormalizer.canonicalizeLanguage("nn-NO"))
        assertEquals("tl", PronunciationTextNormalizer.canonicalizeLanguage("fil"))
        assertEquals("ro", PronunciationTextNormalizer.canonicalizeLanguage("mo"))
        assertEquals("zh", PronunciationTextNormalizer.canonicalizeLanguage("cmn-Hans"))
        assertEquals("zh", PronunciationTextNormalizer.canonicalizeLanguage("yue-HK"))
        assertEquals("zh", PronunciationTextNormalizer.canonicalizeLanguage("wuu"))
        assertEquals("tr", PronunciationTextNormalizer.canonicalizeLanguage("tur"))
        assertEquals("el", PronunciationTextNormalizer.canonicalizeLanguage("ell"))
        assertEquals("ml", PronunciationTextNormalizer.canonicalizeLanguage("mal"))

        // F-P0-2: Turkish & Azerbaijani İ / I case folding + minimal pair preservation
        assertEquals("istanbul", PronunciationTextNormalizer.normalize("İstanbul", "tr"))
        assertEquals("istanbul", PronunciationTextNormalizer.normalize("I\u0307stanbul", "tr"))
        assertEquals("istanbul", PronunciationTextNormalizer.normalize("i\u0307stanbul", "tr"))
        assertEquals("ılık", PronunciationTextNormalizer.normalize("Ilık", "tr"))
        assertEquals("ilik", PronunciationTextNormalizer.normalize("İlik", "tr"))
        assertNotEquals(
            PronunciationTextNormalizer.normalize("Ilık", "tr"),
            PronunciationTextNormalizer.normalize("İlik", "tr"),
        )
        assertEquals("insan", PronunciationTextNormalizer.normalize("İnsan", "az"))
        assertEquals("ışıq", PronunciationTextNormalizer.normalize("Işıq", "az"))

        // F-P1-1: Greek final sigma (including ALL-CAPS, lowercase, hyphenated, standalone, lunate)
        assertEquals("κοσμος", PronunciationTextNormalizer.normalize("ΚΟΣΜΟΣ", "el"))
        assertEquals("κοσμος", PronunciationTextNormalizer.normalize("κοσμοσ", "el"))
        assertEquals("κοσμος-α", PronunciationTextNormalizer.normalize("ΚΟΣΜΟΣ-Α", "el"))
        assertEquals("σος", PronunciationTextNormalizer.normalize("ΣΟΣ", "el"))
        assertEquals("σ", PronunciationTextNormalizer.normalize("Σ", "el"))
        assertEquals("σ", PronunciationTextNormalizer.normalize("\u03F9", "el"))
        assertEquals("κος", PronunciationTextNormalizer.normalize("ΚΟ\u03F9", "el"))

        // F-P1-3: Hebrew niqqud & word-internal geresh / gershayim
        assertEquals("שלום", PronunciationTextNormalizer.normalize("שָׁלוֹם", "he"))
        assertEquals("שלום", PronunciationTextNormalizer.normalize("שָׁלוֹם", "iw"))
        assertEquals("צ׳יפס", PronunciationTextNormalizer.normalize("צ׳יפס", "he"))
        assertEquals(1, PronunciationTextNormalizer.tokenize("צ׳יפס", "he").size)
        assertEquals("צה״ל", PronunciationTextNormalizer.normalize("צה״ל", "he"))
        assertEquals(1, PronunciationTextNormalizer.tokenize("צה״ל", "he").size)

        // F-P1-3: Cyrillic Slavic stress accent
        assertEquals("молоко", PronunciationTextNormalizer.normalize("молоко\u0301", "ru"))
        assertEquals("замок", PronunciationTextNormalizer.normalize("за\u0301мок", "uk"))
        assertEquals("ѓ", PronunciationTextNormalizer.normalize("ѓ", "mk"))

        // F-P1-3: Persian & Urdu ZWNJ, diacritics/tatweel, Arabic Yeh/Kaf folding
        assertEquals("می\u200cروم", PronunciationTextNormalizer.normalize("می\u200cروم", "fa"))
        assertEquals(1, PronunciationTextNormalizer.tokenize("می\u200cروم", "fa").size)
        assertEquals("آن\u200cها", PronunciationTextNormalizer.normalize("آن\u200cها", "fa"))
        assertEquals("کتاب", PronunciationTextNormalizer.normalize("كتاب", "fa"))
        assertEquals("سلام", PronunciationTextNormalizer.normalize("سَـلام", "fa"))
        assertEquals("پانی", PronunciationTextNormalizer.normalize("پاني", "ur"))
        assertEquals("می", PronunciationTextNormalizer.normalize("\u200cمی\u200c", "fa"))

        // F-P1-3 + 3-Way Parity Spec Alignment: Malayalam / Indic virama+ZWJ preservation
        assertEquals("അവന്\u200d", PronunciationTextNormalizer.normalize("അവന്\u200d", "ml"))
        assertEquals(
            "അവന്\u200dറെ",
            PronunciationTextNormalizer.normalize("അവന്\u200dറെ", "ml"),
        )
        assertEquals(1, PronunciationTextNormalizer.tokenize("അവന്\u200dറെ", "ml").size)
        assertEquals("അവ", PronunciationTextNormalizer.normalize("അവ\u200d", "ml"))
        assertEquals("അവ", PronunciationTextNormalizer.normalize("\u200dഅവ", "ml"))
        assertEquals("അവന്\u200d", PronunciationTextNormalizer.normalize("അവന്\u200d\u200d", "ml"))
    }

    @Test
    fun fP1_2_catalogParserAcceptsLegacyAndContentHashedPackAndBloomPaths() {
        val shaA = "a".repeat(64)
        val shaB = "b".repeat(64)
        val json =
            """
            {
              "schema_version": 1,
              "cdn_base_url": "https://voices.mambovipi.app",
              "languages": [
                {
                  "lang": "es",
                  "pack_rev": 4,
                  "core_pack": {
                    "path": "v1/es/es-core-v1-a1b2c3d4.vpack",
                    "bytes": 102400,
                    "sha256": "$shaA"
                  },
                  "buckets": { "num_buckets": 128 },
                  "bloom": {
                    "path": "v1/es/bloom-v1-deadbeef.bin",
                    "bytes": 1024,
                    "sha256": "$shaB"
                  }
                },
                {
                  "lang": "fr",
                  "pack_rev": 1,
                  "core_pack": {
                    "path": "v1/fr/fr-core-v1.vpack",
                    "bytes": 65536,
                    "sha256": "$shaA"
                  },
                  "buckets": { "num_buckets": 64 },
                  "bloom": {
                    "path": "v1/fr/bloom-v1.bin",
                    "bytes": 512,
                    "sha256": "$shaB"
                  }
                }
              ]
            }
            """
                .trimIndent()
        val manifest = PronunciationCatalogParser.parse(json)
        assertEquals("v1/es/es-core-v1-a1b2c3d4.vpack", manifest.entry("es")!!.corePack.path)
        assertEquals("v1/es/bloom-v1-deadbeef.bin", manifest.entry("es")!!.bloom!!.path)
        assertEquals("v1/fr/fr-core-v1.vpack", manifest.entry("fr")!!.corePack.path)
        assertEquals("v1/fr/bloom-v1.bin", manifest.entry("fr")!!.bloom!!.path)

        val badPathJson =
            """
            {
              "schema_version": 1,
              "languages": [
                {
                  "lang": "es",
                  "pack_rev": 1,
                  "core_pack": {
                    "path": "v1/es/es-core-v1-NOTHEX!!.vpack",
                    "bytes": 1024,
                    "sha256": "$shaA"
                  },
                  "buckets": { "num_buckets": 64 }
                }
              ]
            }
            """
                .trimIndent()
        try {
            PronunciationCatalogParser.parse(badPathJson)
            fail("Expected UNSAFE_PATH for non-hex core pack hash suffix")
        } catch (ex: PronunciationCatalogParseException) {
            assertEquals(PronunciationCatalogErrorCode.UNSAFE_PATH, ex.code)
        }
    }
}
