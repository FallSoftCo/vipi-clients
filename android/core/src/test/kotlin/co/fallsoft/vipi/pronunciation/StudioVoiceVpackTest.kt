package co.fallsoft.vipi.pronunciation

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Real binary & catalog parity tests for disjoint Studio Voice `.vpack` v2 packs. */
class StudioVoiceVpackTest {
    private val fakeOggSlice1 = byteArrayOf(0x4F, 0x67, 0x67, 0x53, 0x00, 0x02, 0x01, 0x02)
    private val fakeOggSlice2 = byteArrayOf(0x4F, 0x67, 0x67, 0x53, 0x00, 0x02, 0x03, 0x04)
    private val fakeOggSlice3 = byteArrayOf(0x4F, 0x67, 0x67, 0x53, 0x00, 0x02, 0x05, 0x06)

    @Test
    fun humanReaderHardRejectsStudioV2AndLicense7() {
        val studioPack = buildVpack(version = 2, licenseId = 7, packKind = VpackPackKind.CORE)
        assertThrowsCode(VpackErrorCode.UNSUPPORTED_VERSION) { VpackReader.parse(studioPack) }
        assertThrowsCode(VpackErrorCode.UNSUPPORTED_VERSION) {
            VpackReader.openVerified(studioPack)
        }

        val v1WithLic7 = buildVpack(version = 1, licenseId = 7, packKind = VpackPackKind.CORE)
        assertThrowsCode(VpackErrorCode.DISALLOWED_LICENSE) { VpackReader.parse(v1WithLic7) }
        assertThrowsCode(VpackErrorCode.DISALLOWED_LICENSE) {
            VpackReader.openVerified(v1WithLic7)
        }
        assertNull(VpackLicense.fromId(7))
        assertEquals(VpackLicense.STUDIO_VOICE, VpackLicense.fromId(7, allowStudio = true))
        assertEquals(7, VpackLicense.humanLicenses.size)
        assertFalse(VpackLicense.humanLicenses.contains(VpackLicense.STUDIO_VOICE))
    }

    @Test
    fun studioReaderParsesMultiVoiceV2AndRejectsHumanV1AndBadLicenseOrCrc() {
        val studioBucket = buildVpack(version = 2, licenseId = 7, packKind = VpackPackKind.BUCKET)
        val parsed = VpackReader.parseStudio(studioBucket)
        assertTrue(parsed.isStudioPack)
        assertEquals(VpackPackKind.BUCKET, parsed.header.packKind)
        assertEquals("es", parsed.header.language)
        assertEquals(3, parsed.speakers.size)
        parsed.speakers.forEach {
            assertEquals(VpackLicense.STUDIO_VOICE, it.license)
            assertEquals("Studio Voice", it.license.spdxLabel)
        }

        val term = parsed.lookup("hola")
        assertNotNull(term)
        assertEquals(3, term!!.clips.size)
        assertEquals("es-419", term.clips[0].accentCode)
        assertEquals("es-419", term.clips[1].accentCode)
        assertEquals("es-ES", term.clips[2].accentCode)
        assertArrayEquals(fakeOggSlice1, parsed.readClipAudio(term.clips[0]))
        assertArrayEquals(fakeOggSlice2, parsed.readClipAudio(term.clips[1]))
        assertArrayEquals(fakeOggSlice3, parsed.readClipAudio(term.clips[2]))

        val runtime = VpackReader.openVerifiedStudio(studioBucket)
        assertTrue(runtime.isStudioPack)
        assertEquals(3, runtime.lookup("hola")!!.clips.size)

        // Cross-load rejection: human v1 pack MUST fail inside parseStudio / openVerifiedStudio.
        val humanV1 = buildVpack(version = 1, licenseId = 4, packKind = VpackPackKind.BUCKET)
        assertThrowsCode(VpackErrorCode.UNSUPPORTED_VERSION) { VpackReader.parseStudio(humanV1) }
        assertThrowsCode(VpackErrorCode.UNSUPPORTED_VERSION) {
            VpackReader.openVerifiedStudio(humanV1)
        }

        // Unknown license_id=8 rejected even in Studio mode.
        val badLic = buildVpack(version = 2, licenseId = 8, packKind = VpackPackKind.BUCKET)
        assertThrowsCode(VpackErrorCode.DISALLOWED_LICENSE) { VpackReader.parseStudio(badLic) }

        // Corrupted CRC32C rejected by parseStudio.
        val corrupt = studioBucket.copyOf()
        corrupt[corrupt.lastIndex] = (corrupt[corrupt.lastIndex].toInt() xor 0xFF).toByte()
        assertThrowsCode(VpackErrorCode.CHECKSUM_MISMATCH) { VpackReader.parseStudio(corrupt) }
    }

    @Test
    fun catalogParserDistinguishesStudioFromHumanCatalog() {
        val sha = "a".repeat(64)
        val studioJson =
            """
            {
              "schema_version": 1,
              "pack_kind": "studio_tts",
              "vpack_version": 2,
              "source_id": "gemini_3_8_flash_tts",
              "license_id": 7,
              "cdn_base_url": "https://voices.mambovipi.app",
              "languages": [
                {
                  "lang": "es",
                  "pack_rev": 1,
                  "core_pack": {
                    "path": "studio-v1/es/es-core-v1-aaaaaaaa.vpack",
                    "bytes": 1024,
                    "sha256": "$sha",
                    "terms": 1,
                    "clips": 1,
                    "speakers": 1
                  },
                  "buckets": {
                    "num_buckets": 64,
                    "url_template": "studio-v1/es/b/{bucket_hex}.vpack"
                  }
                }
              ]
            }
            """
                .trimIndent()
        val studio = PronunciationCatalogParser.parse(studioJson)
        assertTrue(studio.isStudioCatalog)
        assertEquals("studio_tts", studio.packKind)
        assertEquals(2, studio.vpackVersion)
        assertEquals(7, studio.licenseId)
        assertEquals(
            "studio-v1/es/b/0a.vpack",
            studio.entry("es")!!.buckets.resolveBucketPath("0a"),
        )

        val humanJson =
            """
            {
              "schema_version": 1,
              "cdn_base_url": "https://voices.mambovipi.app",
              "languages": [
                {
                  "lang": "es",
                  "pack_rev": 1,
                  "core_pack": {
                    "path": "v1/es/es-core-v1-aaaaaaaa.vpack",
                    "bytes": 1024,
                    "sha256": "$sha"
                  },
                  "buckets": {
                    "num_buckets": 64,
                    "url_template": "v1/es/b/{bucket_hex}.vpack"
                  }
                }
              ]
            }
            """
                .trimIndent()
        val human = PronunciationCatalogParser.parse(humanJson)
        assertFalse(human.isStudioCatalog)
        assertEquals(1, human.vpackVersion)

        // Reject boolean type confusion on vpack_version.
        val badType = studioJson.replace("\"vpack_version\": 2", "\"vpack_version\": true")
        try {
            PronunciationCatalogParser.parse(badType)
            fail("Expected invalid JSON on boolean vpack_version")
        } catch (e: PronunciationCatalogParseException) {
            assertEquals(PronunciationCatalogErrorCode.INVALID_JSON, e.code)
        }
    }

    @Test
    fun cyclePolicyMixesHumanStudioAndHonestFallbackModes() {
        // Case A: Both Human and Studio (3 voices, 2 regional accents) -> user can cycle all!
        val bothCaps =
            PronunciationCapabilities(
                hasHumanPhrase = true,
                humanPhraseAccent = "es-MX",
                humanPhraseSpeaker = "carlos",
                totalWordCount = 1,
                matchedHumanWordCount = 1,
                hasNeuralTts = true,
                hasStudioPhrase = true,
                studioPhraseAccent = "es-419",
                studioPhraseSpeaker = "es-419-advisor-1",
                alternateStudioPhraseAccent = "es-ES",
                alternateStudioPhraseSpeaker = "es-es-techagent-5",
                matchedStudioWordCount = 1,
                matchedMixedWordCount = 1,
            )
        val bothSteps = PronunciationPlaybackCyclePolicy.availableDecisions(bothCaps)
        assertEquals(
            listOf(
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                PronunciationPlaybackMode.HUMAN_SLOW,
                PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                PronunciationPlaybackMode.STUDIO_VOICE_SLOW,
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                PronunciationPlaybackMode.NEURAL_TTS_SLOW,
            ),
            bothSteps.map { it.mode },
        )
        assertEquals("es-419", bothSteps[2].accentLabel)
        assertEquals("es-ES", bothSteps[3].accentLabel)
        assertTrue(bothSteps[3].preferAlternateAccent)

        // Case B: Studio-only expansion word with same-accent voices rotates to v2 speaker on slow.
        val studioOnlyCaps =
            PronunciationCapabilities(
                totalWordCount = 1,
                matchedHumanWordCount = 0,
                hasNeuralTts = true,
                hasStudioPhrase = true,
                studioPhraseAccent = "af",
                studioPhraseSpeaker = "kore",
                alternateStudioPhraseAccent = "af",
                alternateStudioPhraseSpeaker = "charon",
                matchedStudioWordCount = 1,
                matchedMixedWordCount = 1,
            )
        val studioOnlySteps = PronunciationPlaybackCyclePolicy.availableDecisions(studioOnlyCaps)
        assertEquals(
            listOf(
                PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                PronunciationPlaybackMode.STUDIO_VOICE_SLOW,
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                PronunciationPlaybackMode.NEURAL_TTS_SLOW,
            ),
            studioOnlySteps.map { it.mode },
        )
        assertEquals("kore", studioOnlySteps[0].speakerLabel)
        assertEquals("charon", studioOnlySteps[1].speakerLabel)
        assertTrue(studioOnlySteps[1].preferAlternateAccent)

        // Case C: Partial Human + Studio sentence gap-fill passes mixed threshold cleanly.
        val mixedSentenceCaps =
            PronunciationCapabilities(
                totalWordCount = 4,
                matchedHumanWordCount = 2,
                matchedStudioWordCount = 2,
                matchedMixedWordCount = 4,
                hasNeuralTts = true,
            )
        assertFalse(
            PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(mixedSentenceCaps)
        )
        assertTrue(
            PronunciationPlaybackCyclePolicy.meetsMixedWordCoverageThreshold(mixedSentenceCaps)
        )
        val mixedSteps = PronunciationPlaybackCyclePolicy.availableDecisions(mixedSentenceCaps)
        assertEquals(PronunciationPlaybackMode.STUDIO_VOICE_NORMAL, mixedSteps[0].mode)
        assertFalse(mixedSteps[0].usesWholePhraseClip)
    }

    @Test
    fun isStudioCatalogRequiresExactTriadPackKindVersionAndLicense7() {
        val base =
            VpackCatalogManifest(
                schemaVersion = 1,
                cdnBaseUrl = "https://voices.mambovipi.app",
                languages = emptyMap(),
                orderedLanguages = emptyList(),
                packKind = PronunciationCatalogParser.STUDIO_PACK_KIND,
                vpackVersion = VpackReader.STUDIO_FORMAT_VERSION,
                sourceId = "gemini_3_8_flash_tts",
                licenseId = VpackLicense.STUDIO_VOICE.id,
            )
        assertTrue(base.isStudioCatalog)
        assertFalse(
            "studio_tts + v2 with human license_id=2 must not be treated as a studio catalog",
            base.copy(licenseId = VpackLicense.CC_BY_4_0.id).isStudioCatalog,
        )
        assertFalse(base.copy(licenseId = null).isStudioCatalog)
        assertFalse(base.copy(vpackVersion = VpackReader.FORMAT_VERSION).isStudioCatalog)
        assertFalse(base.copy(packKind = "human").isStudioCatalog)
    }

    @Test
    fun studioPhrasesCatalogEligibilityRoutingAndCyclePrioritization() {
        assertEquals(
            "studio-phrases-v1/catalog-v1.json",
            PronunciationCatalogParser.STUDIO_PHRASES_CATALOG_PATH,
        )
        assertEquals(
            "https://voices.mambovipi.app/studio-phrases-v1/catalog-v1.json",
            PronunciationCatalogParser.STUDIO_PHRASES_CATALOG_URL,
        )

        val sha = "b".repeat(64)
        val phrasesJson =
            """
            {
              "schema_version": 1,
              "pack_kind": "studio_tts",
              "vpack_version": 2,
              "source_id": "gemini_3_8_flash_tts",
              "license_id": 7,
              "cdn_base_url": "https://voices.mambovipi.app",
              "languages": [
                {
                  "lang": "en",
                  "pack_rev": 1,
                  "core_pack": {
                    "path": "studio-phrases-v1/en/en-core-v1-7e8bc63d.vpack",
                    "bytes": 19495721,
                    "sha256": "$sha",
                    "terms": 5000,
                    "clips": 5000,
                    "speakers": 1
                  },
                  "buckets": {
                    "num_buckets": 64,
                    "emitted_buckets": 64,
                    "terms": 5000,
                    "clips": 10000,
                    "url_template": "studio-phrases-v1/en/b/{bucket_hex}.vpack"
                  },
                  "bloom": {
                    "path": "studio-phrases-v1/en/bloom-v1-b1cfb4bb.bin",
                    "bytes": 6297,
                    "sha256": "$sha"
                  }
                }
              ]
            }
            """
                .trimIndent()
        val parsed = PronunciationCatalogParser.parse(phrasesJson)
        assertTrue(parsed.isStudioCatalog)
        assertTrue(parsed.isStudioPhrasesCatalog)
        val en = parsed.entry("en")!!
        assertEquals(64, en.buckets.numBuckets)
        // Canonical high-bits bucket routing for verified live studio-phrases-v1 sample phrases:
        val enKey = PronunciationTextNormalizer.normalize("Have you seen it?", "en")
        assertEquals("have you seen it", enKey)
        assertEquals("00", VpackBucketKey.bucketHex("en", enKey, en.buckets.numBuckets))
        assertEquals(
            "studio-phrases-v1/en/b/00.vpack",
            en.buckets.resolveBucketPath(
                VpackBucketKey.bucketHex("en", enKey, en.buckets.numBuckets)
            ),
        )
        val esKey = PronunciationTextNormalizer.normalize("¿Eso está muy bien?", "es")
        assertEquals("eso está muy bien", esKey)
        assertEquals("00", VpackBucketKey.bucketHex("es", esKey, 64))

        // Studio words (`studio-v1/`) must NOT match `isStudioPhrasesCatalog`.
        val wordsJson = phrasesJson.replace("studio-phrases-v1/", "studio-v1/")
        val parsedWords = PronunciationCatalogParser.parse(wordsJson)
        assertTrue(parsedWords.isStudioCatalog)
        assertFalse(parsedWords.isStudioPhrasesCatalog)

        // Strict 2..6 word phrase eligibility (single words & 7+ words excluded).
        assertFalse(PronunciationTextNormalizer.isEligibleStudioPhrase("", "en"))
        assertFalse(PronunciationTextNormalizer.isEligibleStudioPhrase("???", "en"))
        assertFalse(PronunciationTextNormalizer.isEligibleStudioPhrase("hola", "es"))
        assertFalse(PronunciationTextNormalizer.isEligibleStudioPhrase("hello!", "en"))
        assertTrue(PronunciationTextNormalizer.isEligibleStudioPhrase("¿Cómo estás?", "es"))
        assertTrue(PronunciationTextNormalizer.isEligibleStudioPhrase("Have you seen it?", "en"))
        assertTrue(
            PronunciationTextNormalizer.isEligibleStudioPhrase(
                "Can you think of something better?",
                "en",
            )
        )
        assertFalse(
            PronunciationTextNormalizer.isEligibleStudioPhrase(
                "Can you think of something much better?",
                "en",
            )
        )

        // Whole-phrase Studio Voice (v1 -> v2) takes priority BEFORE word-by-word and Neural TTS
        // for 2..6 word phrases when no real human whole-phrase exists.
        val phraseCaps =
            PronunciationCapabilities(
                hasHumanPhrase = false,
                totalWordCount = 4,
                matchedHumanWordCount = 4,
                anchorWordAccent = "en-US",
                anchorWordSpeaker = "human1",
                hasNeuralTts = true,
                hasStudioPhrase = true,
                studioPhraseAccent = "en-US",
                studioPhraseSpeaker = "despina",
                alternateStudioPhraseAccent = "en-US",
                alternateStudioPhraseSpeaker = "algieba",
                matchedStudioWordCount = 0,
                matchedMixedWordCount = 4,
            )
        val phraseSteps = PronunciationPlaybackCyclePolicy.availableDecisions(phraseCaps)
        assertEquals(
            listOf(
                PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                PronunciationPlaybackMode.STUDIO_VOICE_SLOW,
                PronunciationPlaybackMode.HUMAN_WORDS_NORMAL,
                PronunciationPlaybackMode.HUMAN_SLOW,
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                PronunciationPlaybackMode.NEURAL_TTS_SLOW,
            ),
            phraseSteps.map { it.mode },
        )
        assertTrue(phraseSteps[0].usesWholePhraseClip)
        assertEquals("despina", phraseSteps[0].speakerLabel)
        assertFalse(phraseSteps[0].preferAlternateAccent)
        assertTrue(phraseSteps[1].usesWholePhraseClip)
        assertEquals("algieba", phraseSteps[1].speakerLabel)
        assertTrue(phraseSteps[1].preferAlternateAccent)
        assertFalse(phraseSteps[2].usesWholePhraseClip)

        // When a real human whole-phrase DOES exist, human whole-phrase stays first.
        val humanPhraseCaps =
            phraseCaps.copy(
                hasHumanPhrase = true,
                humanPhraseAccent = "en-GB",
                humanPhraseSpeaker = "alice",
            )
        val humanFirstSteps = PronunciationPlaybackCyclePolicy.availableDecisions(humanPhraseCaps)
        assertEquals(PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL, humanFirstSteps.first().mode)
    }

    private fun assertThrowsCode(expected: VpackErrorCode, block: () -> Unit) {
        try {
            block()
            fail("Expected VpackErrorCode.$expected")
        } catch (e: VpackParseException) {
            assertEquals(expected, e.code)
        }
    }

    private fun buildVpack(version: Int, licenseId: Int, packKind: VpackPackKind): ByteArray {
        val pool = ArrayList<Byte>()
        fun intern(s: String): Pair<Int, Int> {
            val bytes = s.toByteArray(Charsets.UTF_8)
            val off = pool.size
            bytes.forEach { pool.add(it) }
            pool.add(0)
            return off to bytes.size
        }

        val voices =
            listOf(
                Triple("es-419-advisor-1", "es-419", fakeOggSlice1),
                Triple("es-419-advisor-10", "es-419", fakeOggSlice2),
                Triple("es-es-techagent-5", "es-ES", fakeOggSlice3),
            )
        val srcStr = intern("gemini_3_8_flash_tts")
        val urlStr = intern("https://ai.google.dev/gemini-api/docs/speech-generation")
        val speakerBuf = ByteBuffer.allocate(voices.size * 24).order(ByteOrder.LITTLE_ENDIAN)
        val clipBuf = ByteBuffer.allocate(voices.size * 32).order(ByteOrder.LITTLE_ENDIAN)
        val blob = ArrayList<Byte>()

        voices.forEachIndexed { idx, (name, accent, audio) ->
            val nameStr = intern(name)
            speakerBuf.putInt(nameStr.first)
            speakerBuf.putInt(srcStr.first)
            speakerBuf.putInt(urlStr.first)
            speakerBuf.putShort(nameStr.second.toShort())
            speakerBuf.putShort(srcStr.second.toShort())
            speakerBuf.putShort(urlStr.second.toShort())
            speakerBuf.putShort(200.toShort())
            speakerBuf.put(licenseId.toByte())
            speakerBuf.put(2.toByte())
            speakerBuf.putShort(0)

            val slugStr = intern("v${idx + 1}:$name")
            val audioRel = blob.size
            audio.forEach { blob.add(it) }
            clipBuf.putInt(audioRel)
            clipBuf.putInt(audio.size)
            clipBuf.putInt(slugStr.first)
            clipBuf.putShort(idx.toShort())
            clipBuf.putShort(600.toShort())
            clipBuf.putShort(70.toShort())
            clipBuf.putShort(530.toShort())
            clipBuf.putShort((-4891).toShort())
            clipBuf.putShort(200.toShort())
            clipBuf.put(slugStr.second.toByte())
            clipBuf.put((if (idx == 0) 1 else 0).toByte())
            val accentBytes = accent.toByteArray(Charsets.US_ASCII).copyOf(6)
            clipBuf.put(accentBytes)
        }

        val keyStr = intern("hola")
        val metaStr = intern("hola\u001f\u001fhola")
        val termHash =
            MessageDigest.getInstance("SHA-256").digest("es:hola".toByteArray(Charsets.UTF_8)).let {
                ByteBuffer.wrap(it, 0, 8).order(ByteOrder.BIG_ENDIAN).long
            }
        val termBuf =
            ByteBuffer.allocate(32)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putLong(termHash)
                .putInt(keyStr.first)
                .putShort(keyStr.second.toShort())
                .putShort(voices.size.toShort())
                .putInt(0)
                .putInt(metaStr.first)
                .putShort(metaStr.second.toShort())
                .putShort(0)
                .putInt(0)

        val strBytes = pool.toByteArray()
        val pad = (4 - (strBytes.size and 3)) and 3
        val termOff = 64
        val clipOff = termOff + 32
        val spkOff = clipOff + voices.size * 32
        val strOff = spkOff + voices.size * 24
        val blobOff = strOff + strBytes.size + pad
        val blobBytes = blob.toByteArray()
        val total = blobOff + blobBytes.size

        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.put(byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A))
        out.putShort(version.toShort())
        out.putShort(packKind.wireValue.toShort())
        out.put("es".toByteArray(Charsets.US_ASCII).copyOf(8))
        out.putInt(1)
        out.putInt(1)
        out.putInt(voices.size)
        out.putInt(voices.size)
        out.putInt(termOff)
        out.putInt(clipOff)
        out.putInt(spkOff)
        out.putInt(strOff)
        out.putInt(blobOff)
        out.putInt(total)
        out.putInt(0)
        out.put(termBuf.array())
        out.put(clipBuf.array())
        out.put(speakerBuf.array())
        out.put(strBytes)
        repeat(pad) { out.put(0) }
        out.put(blobBytes)

        val arr = out.array()
        var crc = VpackCrc32c.update(0xFFFFFFFF.toInt(), arr, 0, 60)
        crc = VpackCrc32c.update(crc, arr, 64, arr.size - 64)
        ByteBuffer.wrap(arr, 60, 4)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(VpackCrc32c.finalize(crc).toInt())
        return arr
    }

    @Test
    fun formatRegionalAccentLabelCoversAll29ShippedAndNewAccents() {
        val expected =
            listOf(
                "es-MX" to "Mexico",
                "es-AR" to "Argentina",
                "es-CO" to "Colombia",
                "es-ES" to "Spain",
                "es-419" to "Latin America",
                "ar-EG" to "Egypt",
                "ar-LB" to "Lebanon",
                "ar-MA" to "Morocco",
                "ar-SA" to "Saudi Arabia",
                "ar-001" to "Modern Standard",
                "nl-BE" to "Belgium",
                "nl-NL" to "Netherlands",
                "zh-TW" to "Taiwan",
                "zh-CN" to "China",
                "de-AT" to "Austria",
                "de-CH" to "Switzerland",
                "de-DE" to "Germany",
                "fr-CA" to "Canada",
                "fr-FR" to "France",
                "pt-PT" to "Portugal",
                "pt-BR" to "Brazil",
                "en-US" to "US",
                "en-GB" to "UK",
                "en-AU" to "Australia",
                "en-IN" to "India",
                "en-CA" to "Canada",
                "en-IE" to "Ireland",
                "en-NZ" to "New Zealand",
                "en-ZA" to "South Africa",
            )
        for ((tag, label) in expected) {
            assertEquals(
                "Unexpected regional label for $tag",
                label,
                PronunciationTextNormalizer.formatRegionalAccentLabel(tag),
            )
        }
        assertEquals("Morocco", PronunciationTextNormalizer.formatRegionalAccentLabel("ar_MA"))
        assertEquals("Taiwan", PronunciationTextNormalizer.formatRegionalAccentLabel("zh-Hant-TW"))
        assertEquals("Chile", PronunciationTextNormalizer.formatRegionalAccentLabel("es-CL"))
        assertNull(PronunciationTextNormalizer.formatRegionalAccentLabel("es"))
        assertNull(PronunciationTextNormalizer.formatRegionalAccentLabel("en"))
        assertNull(PronunciationTextNormalizer.formatRegionalAccentLabel(""))
        assertNull(PronunciationTextNormalizer.formatRegionalAccentLabel(null))
    }
}
