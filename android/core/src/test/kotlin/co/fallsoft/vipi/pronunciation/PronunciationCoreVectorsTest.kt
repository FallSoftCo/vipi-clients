package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Asserts every canonical vector in `qa/protocol/pronunciation-vectors-v1.json` against the pure
 * JVM Kotlin pronunciation core (`co.fallsoft.vipi.pronunciation`).
 */
class PronunciationCoreVectorsTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) {
            "Failed to parse golden pronunciation fixture at ${file.absolutePath}"
        }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/pronunciation-vectors-v1.json"),
                File("../qa/protocol/pronunciation-vectors-v1.json"),
                File("qa/protocol/pronunciation-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Missing canonical pronunciation-vectors-v1.json (cwd=${File(".").absolutePath})"
            )
    }

    private fun CollabJsonValue.Obj.obj(key: String): CollabJsonValue.Obj =
        requireNotNull(entries[key] as? CollabJsonValue.Obj) { "Missing object key '$key'" }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array key '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string key '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.long(key: String): Long =
        requireNotNull(entries[key]?.asLongOrNull()) { "Missing long key '$key'" }

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    private fun CollabJsonValue.Obj.double(key: String): Double =
        when (val v = entries[key]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing number key '$key'")
        }

    private fun decodeHex(hex: String): ByteArray {
        require(hex.length % 2 == 0)
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun crc32cVectorsMatchCanonicalCastagnoli() {
        val cases = root.arr("crc32c_vectors")
        assertTrue(cases.size >= 4)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val input = decodeHex(c.str("input_hex"))
            assertEquals("crc32c case=$name", c.long("expected_crc32c"), VpackCrc32c.compute(input))
        }
    }

    @Test
    fun normalizationAndCandidatesMatchAllGoldenVectors() {
        val cases = root.arr("normalization_vectors")
        assertTrue(cases.size >= 35)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val lang = c.str("language")
            val input = c.str("input")
            assertEquals(
                "canonicalLanguage case=$name",
                c.str("canonical_language"),
                PronunciationTextNormalizer.canonicalizeLanguage(lang),
            )
            assertEquals(
                "normalize case=$name",
                c.str("expected_canonical"),
                PronunciationTextNormalizer.normalize(input, lang),
            )
            val expectedCandidates = c.arr("expected_candidates").map { it.asStringOrNull()!! }
            assertEquals(
                "lookupCandidates case=$name",
                expectedCandidates,
                PronunciationTextNormalizer.lookupCandidates(input, lang),
            )
        }
    }

    @Test
    fun tokenizationAndPunctuationPausesMatchAllGoldenVectors() {
        val cases = root.arr("tokenization_vectors")
        assertTrue(cases.size >= 6)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val spans = PronunciationTextNormalizer.tokenize(c.str("input"), c.str("language"))
            val expected = c.arr("expected_spans")
            assertEquals("span count case=$name", expected.size, spans.size)
            for (i in expected.indices) {
                val e = expected[i] as CollabJsonValue.Obj
                val actual = spans[i]
                assertEquals("token[$i] case=$name", e.str("token"), actual.token)
                assertEquals(
                    "startUtf16[$i] case=$name",
                    e.long("start_utf16").toInt(),
                    actual.startUtf16,
                )
                assertEquals(
                    "endUtf16[$i] case=$name",
                    e.long("end_utf16").toInt(),
                    actual.endUtf16,
                )
                assertEquals(
                    "utf16Range[$i] case=$name",
                    actual.startUtf16 until actual.endUtf16,
                    actual.utf16Range,
                )
                assertEquals(
                    "canonicalKey[$i] case=$name",
                    e.str("canonical_key"),
                    actual.canonicalKey,
                )
                assertEquals(
                    "punctuationAfter[$i] case=$name",
                    e.str("punctuation_after"),
                    actual.punctuationAfter,
                )
                assertEquals(
                    "pauseNormalMs[$i] case=$name",
                    e.long("pause_normal_ms").toInt(),
                    actual.pauseNormalMs,
                )
                assertEquals(
                    "pauseSlowMs[$i] case=$name",
                    e.long("pause_slow_ms").toInt(),
                    actual.pauseSlowMs,
                )
            }
        }
    }

    @Test
    fun bucketCountAndKeyHashingMatchAllGoldenVectors() {
        val countCases = root.arr("bucket_count_vectors")
        assertTrue(countCases.size >= 6)
        for (raw in countCases) {
            val c = raw as CollabJsonValue.Obj
            assertEquals(
                c.long("expected_bucket_count").toInt(),
                VpackBucketKey.recommendedBucketCount(
                    c.long("catalog_term_count").toInt(),
                    c.long("target_k").toInt(),
                ),
            )
        }

        val keyCases = root.arr("bucket_key_vectors")
        assertTrue(keyCases.size >= 6)
        for (raw in keyCases) {
            val c = raw as CollabJsonValue.Obj
            val lang = c.str("language")
            val key = c.str("canonical_key")
            val bucketCount = c.long("bucket_count").toInt()
            val h64 = VpackBucketKey.termKeyHash64(lang, key)
            assertEquals(c.str("expected_key_hash64_hex"), h64.toString(16).padStart(16, '0'))
            assertEquals(c.str("expected_key_hash64_u64"), h64.toString())
            assertEquals(
                c.long("expected_bucket_index").toInt(),
                VpackBucketKey.bucketIndex(lang, key, bucketCount),
            )
            assertEquals(
                c.str("expected_bucket_hex"),
                VpackBucketKey.bucketHex(lang, key, bucketCount),
            )
            assertEquals(
                c.str("expected_bucket_path"),
                VpackBucketKey.bucketPath(lang, key, bucketCount),
            )
        }
    }

    @Test
    fun bloomFilterParsingProbingEncodingAndNegativeFixturesMatch() {
        val section = root.obj("bloom_filter_vectors")
        val lang = section.str("language")
        val rawBlob = decodeHex(section.str("blob_hex"))
        val filter = VpackBloomFilter.parse(rawBlob)
        assertEquals(section.long("bit_count").toInt(), filter.bitCount)
        assertEquals(section.long("hash_count").toInt(), filter.hashCount)

        val presentKeys = section.arr("present_keys").map { it.asStringOrNull()!! }
        for (k in presentKeys) {
            assertTrue("Expected Bloom hit for '$k'", filter.mightContain(lang, k))
        }
        val absentKeys = section.arr("absent_keys").map { it.asStringOrNull()!! }
        for (k in absentKeys) {
            assertFalse("Expected Bloom miss for '$k'", filter.mightContain(lang, k))
        }

        // Re-building identically from the same keys MUST produce byte-identical VBF1 blob.
        val rebuilt = VpackBloomFilter.build(lang, presentKeys, filter.bitCount, filter.hashCount)
        assertArrayEquals(rawBlob, rebuilt.encode())

        for (rawBad in section.arr("invalid_blobs")) {
            val bad = rawBad as CollabJsonValue.Obj
            val name = bad.str("name")
            try {
                VpackBloomFilter.parse(decodeHex(bad.str("blob_hex")))
                fail("Expected Bloom parse failure for '$name'")
            } catch (_: VpackParseException) {
                // Expected rejection.
            }
        }
    }

    @Test
    fun validVpackFixturesParseLookupAndExtractAudioIdentically() {
        val fixtures = root.arr("vpack_valid_fixtures")
        assertEquals(2, fixtures.size)
        for (raw in fixtures) {
            val f = raw as CollabJsonValue.Obj
            val name = f.str("name")
            val reader = VpackReader.parse(decodeHex(f.str("vpack_hex")))
            assertEquals("lang $name", f.str("expected_language"), reader.header.language)
            assertEquals("kind $name", f.str("expected_pack_kind"), reader.header.packKind.name)
            assertEquals("rev $name", f.long("expected_pack_rev"), reader.header.packRevision)
            assertEquals(
                "terms $name",
                f.long("expected_term_count").toInt(),
                reader.header.termCount,
            )
            assertEquals(
                "clips $name",
                f.long("expected_clip_count").toInt(),
                reader.header.clipCount,
            )
            assertEquals(
                "speakers $name",
                f.long("expected_speaker_count").toInt(),
                reader.header.speakerCount,
            )

            for (rawLookup in f.arr("expected_lookups")) {
                val lk = rawLookup as CollabJsonValue.Obj
                val key = lk.str("canonical_key")
                val term =
                    assertNotNull("Missing term '$key' in $name", reader.lookup(key)).let {
                        reader.lookup(key)!!
                    }
                assertEquals("display $key", lk.str("display"), term.display)
                assertEquals("ipa $key", lk.str("ipa"), term.ipa)
                assertEquals("lemma $key", lk.str("lemma"), term.lemma)
                assertEquals("isPhrase $key", lk.bool("is_phrase"), term.isPhrase)
                assertEquals(
                    "freqRankBucket $key",
                    lk.long("freq_rank_bucket").toInt(),
                    term.freqRankBucket,
                )

                val expectedClips = lk.arr("clips")
                assertEquals("clip count $key", expectedClips.size, term.clips.size)
                for (i in expectedClips.indices) {
                    val ec = expectedClips[i] as CollabJsonValue.Obj
                    val clip = term.clips[i]
                    val spk = reader.speakerFor(clip)
                    assertEquals("accent $key[$i]", ec.str("accent_code"), clip.accentCode)
                    assertEquals("speaker $key[$i]", ec.str("speaker_name"), spk.name)
                    assertEquals("source $key[$i]", ec.str("speaker_source"), spk.source)
                    assertEquals("license $key[$i]", ec.str("license"), spk.license.name)
                    assertEquals(
                        "duration $key[$i]",
                        ec.long("duration_ms").toInt(),
                        clip.durationMs,
                    )
                    assertEquals(
                        "vadStart $key[$i]",
                        ec.long("vad_start_ms").toInt(),
                        clip.vadStartMs,
                    )
                    assertEquals("vadEnd $key[$i]", ec.long("vad_end_ms").toInt(), clip.vadEndMs)
                    assertEquals("lufsQ8 $key[$i]", ec.long("lufs_q8").toInt(), clip.lufsQ8)
                    assertEquals("f0 $key[$i]", ec.long("f0_median_hz").toInt(), clip.f0MedianHz)
                    assertEquals("slug $key[$i]", ec.str("source_slug"), clip.sourceSlug)

                    val audio = reader.readClipAudio(clip)
                    assertEquals("audioLen $key[$i]", ec.long("audio_len").toInt(), audio.size)
                    assertEquals("audioSha256 $key[$i]", ec.str("audio_sha256"), sha256Hex(audio))
                }
            }

            for (rawMiss in f.arr("expected_misses")) {
                val missKey = rawMiss.asStringOrNull()!!
                assertNull("Expected miss for '$missKey' in $name", reader.lookup(missKey))
            }
        }

        // Verify fallback lookup resolves voweled Arabic input against stripped canonical pack key.
        val arFixture = fixtures[1] as CollabJsonValue.Obj
        val arReader = VpackReader.parse(decodeHex(arFixture.str("vpack_hex")))
        val hit = arReader.lookupWithFallback("نَعَم!")
        assertNotNull(hit)
        assertEquals("نعم", hit!!.canonicalKey)
    }

    @Test
    fun invalidVpackFixturesFailClosedWithExactErrorCodes() {
        val fixtures = root.arr("vpack_invalid_fixtures")
        assertTrue(fixtures.size >= 11)
        for (raw in fixtures) {
            val f = raw as CollabJsonValue.Obj
            val name = f.str("name")
            val expectedErr = f.str("expected_error")
            try {
                VpackReader.parse(decodeHex(f.str("vpack_hex")))
                fail("Expected VpackParseException($expectedErr) for negative fixture '$name'")
            } catch (ex: VpackParseException) {
                assertEquals("error code for negative fixture '$name'", expectedErr, ex.code.wire)
            }
        }
    }

    @Test
    fun playbackCyclePolicyMatchesAllGoldenDegradationSequences() {
        val sequences = root.arr("playback_cycle_vectors")
        assertTrue(sequences.size >= 5)
        for (rawSeq in sequences) {
            val seq = rawSeq as CollabJsonValue.Obj
            val name = seq.str("name")
            val policy =
                PronunciationPlaybackCyclePolicy(
                    idleResetWindowMs = seq.long("idle_reset_window_ms")
                )
            val capObj = seq.obj("capabilities")
            val caps =
                PronunciationCapabilities(
                    hasHumanPhrase = capObj.bool("has_human_phrase"),
                    humanPhraseAccent = capObj.optStr("human_phrase_accent"),
                    humanPhraseSpeaker = capObj.optStr("human_phrase_speaker"),
                    alternatePhraseAccent = capObj.optStr("alternate_phrase_accent"),
                    alternatePhraseSpeaker = capObj.optStr("alternate_phrase_speaker"),
                    totalWordCount = capObj.long("total_word_count").toInt(),
                    matchedHumanWordCount = capObj.long("matched_human_word_count").toInt(),
                    anchorWordAccent = capObj.optStr("anchor_word_accent"),
                    anchorWordSpeaker = capObj.optStr("anchor_word_speaker"),
                    alternateWordAccent = capObj.optStr("alternate_word_accent"),
                    alternateWordSpeaker = capObj.optStr("alternate_word_speaker"),
                    hasNeuralTts = capObj.bool("has_neural_tts"),
                )

            val events = seq.arr("events")
            for (idx in events.indices) {
                val ev = events[idx] as CollabJsonValue.Obj
                val targetId = ev.str("target_id")
                val nowMs = ev.long("now_ms")
                when (ev.str("op")) {
                    "end" -> policy.onPlaybackEnded(targetId, nowMs)
                    "tap" -> {
                        val exp = ev.obj("expected")
                        val decision = policy.nextDecision(targetId, caps, nowMs)
                        assertNotNull("Expected decision at $name[$idx]", decision)
                        decision!!
                        assertEquals("mode $name[$idx]", exp.str("mode"), decision.mode.wire)
                        assertEquals(
                            "stepIndex $name[$idx]",
                            exp.long("step_index").toInt(),
                            decision.stepIndex,
                        )
                        assertEquals(
                            "totalSteps $name[$idx]",
                            exp.long("total_steps").toInt(),
                            decision.totalSteps,
                        )
                        assertEquals(
                            "rate $name[$idx]",
                            exp.double("rate"),
                            decision.playbackRate,
                            1e-6,
                        )
                        assertEquals(
                            "wholePhrase $name[$idx]",
                            exp.bool("uses_whole_phrase"),
                            decision.usesWholePhraseClip,
                        )
                        assertEquals(
                            "preferAlt $name[$idx]",
                            exp.bool("prefer_alternate_accent"),
                            decision.preferAlternateAccent,
                        )
                        assertEquals(
                            "badgeKey $name[$idx]",
                            exp.str("badge_key"),
                            decision.badgeKey,
                        )
                        assertEquals(
                            "accent $name[$idx]",
                            exp.optStr("accent"),
                            decision.accentLabel,
                        )
                        assertEquals(
                            "speaker $name[$idx]",
                            exp.optStr("speaker"),
                            decision.speakerLabel,
                        )
                    }
                    else -> fail("Unknown event op in $name[$idx]")
                }
            }
        }

        // Edge case: zero human + zero neural returns null cleanly.
        val emptyPolicy = PronunciationPlaybackCyclePolicy()
        assertNull(
            emptyPolicy.nextDecision(
                "none",
                PronunciationCapabilities(
                    hasHumanPhrase = false,
                    matchedHumanWordCount = 0,
                    hasNeuralTts = false,
                ),
                1000L,
            )
        )
    }
}
