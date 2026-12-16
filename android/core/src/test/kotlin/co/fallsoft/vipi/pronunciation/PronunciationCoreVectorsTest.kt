package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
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

        // Explicit P0-2 pedagogy guards: never degrade meaning-changing diacritics/prefixes.
        assertEquals(listOf("año"), PronunciationTextNormalizer.lookupCandidates("año", "es"))
        assertFalse("ano" in PronunciationTextNormalizer.lookupCandidates("año", "es"))
        assertEquals(listOf("habló"), PronunciationTextNormalizer.lookupCandidates("habló", "es"))
        assertFalse("hablo" in PronunciationTextNormalizer.lookupCandidates("habló", "es"))
        assertEquals(listOf("papá"), PronunciationTextNormalizer.lookupCandidates("papá", "es"))
        assertFalse("papa" in PronunciationTextNormalizer.lookupCandidates("papá", "es"))
        assertEquals(listOf("schön"), PronunciationTextNormalizer.lookupCandidates("schön", "de"))
        assertFalse("schon" in PronunciationTextNormalizer.lookupCandidates("schön", "de"))
        assertEquals(
            listOf("ninakula"),
            PronunciationTextNormalizer.lookupCandidates("ninakula", "sw"),
        )
        assertFalse("kula" in PronunciationTextNormalizer.lookupCandidates("ninakula", "sw"))
        assertEquals(
            listOf("الكتاب"),
            PronunciationTextNormalizer.lookupCandidates("الكتاب", "ar"),
        )
        assertFalse("كتاب" in PronunciationTextNormalizer.lookupCandidates("الكتاب", "ar"))
        assertEquals(listOf("كتاب"), PronunciationTextNormalizer.lookupCandidates("كِتَاب", "ar"))
    }

    @Test
    fun compoundFallbackVectorsMatchAllGoldenCases() {
        val cases = root.arr("compound_fallback_vectors")
        assertTrue(cases.size >= 10)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val expectedParts = c.arr("expected_parts").map { it.asStringOrNull()!! }
            assertEquals(
                "splitCompoundFallback case=$name",
                expectedParts,
                PronunciationTextNormalizer.splitCompoundFallback(
                    c.str("token"),
                    c.str("language"),
                ),
            )
        }
    }

    @Test
    fun tokenizationAndPunctuationPausesMatchAllGoldenVectors() {
        val cases = root.arr("tokenization_vectors")
        assertTrue(cases.size >= 7)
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

        // Extra P2-4A edge guards: orphan combining marks cannot start tokens, and variation
        // selectors (U+FE00..U+FE0F, U+E0100..U+E01EF) are never absorbed into word tokens.
        val orphanMarkSpans = PronunciationTextNormalizer.tokenize("\u0301hola", "es")
        assertEquals(1, orphanMarkSpans.size)
        assertEquals("hola", orphanMarkSpans[0].token)
        assertEquals(1, orphanMarkSpans[0].startUtf16)
        assertEquals(5, orphanMarkSpans[0].endUtf16)

        val trailingVsSpans = PronunciationTextNormalizer.tokenize("a\uFE0F b\uDB40\uDD00", "es")
        assertEquals(2, trailingVsSpans.size)
        assertEquals("a", trailingVsSpans[0].token)
        assertEquals(0, trailingVsSpans[0].startUtf16)
        assertEquals(1, trailingVsSpans[0].endUtf16)
        assertEquals("b", trailingVsSpans[1].token)
        assertEquals(3, trailingVsSpans[1].startUtf16)
        assertEquals(4, trailingVsSpans[1].endUtf16)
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

        // Non-power-of-2 Bloom golden vectors (P0-5A: catches unsigned 64-bit wraparound bugs!).
        val additional = section.arr("additional_vectors")
        assertTrue("Expected non-power-of-2 Bloom vectors", additional.size >= 2)
        for (rawExtra in additional) {
            val extra = rawExtra as CollabJsonValue.Obj
            val extraName = extra.str("name")
            val extraLang = extra.str("language")
            val extraBitCount = extra.long("bit_count").toInt()
            val extraHashCount = extra.long("hash_count").toInt()
            assertTrue(
                "Expected non-power-of-2 bit_count for '$extraName'",
                (extraBitCount and (extraBitCount - 1)) != 0,
            )
            val extraBlob = decodeHex(extra.str("blob_hex"))
            val extraFilter = VpackBloomFilter.parse(extraBlob)
            assertEquals("bitCount $extraName", extraBitCount, extraFilter.bitCount)
            assertEquals("hashCount $extraName", extraHashCount, extraFilter.hashCount)

            val extraPresent = extra.arr("present_keys").map { it.asStringOrNull()!! }
            for (k in extraPresent) {
                assertTrue(
                    "Expected non-pow2 Bloom hit for '$k' ($extraName)",
                    extraFilter.mightContain(extraLang, k),
                )
            }
            val extraAbsent = extra.arr("absent_keys").map { it.asStringOrNull()!! }
            for (k in extraAbsent) {
                assertFalse(
                    "Expected non-pow2 Bloom miss for '$k' ($extraName)",
                    extraFilter.mightContain(extraLang, k),
                )
            }
            val rebuiltExtra =
                VpackBloomFilter.build(extraLang, extraPresent, extraBitCount, extraHashCount)
            assertArrayEquals(
                "Non-pow2 VBF1 bytes must match golden vector '$extraName' byte-for-byte",
                extraBlob,
                rebuiltExtra.encode(),
            )
        }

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

        // P0-3 boundary guards: 65% threshold for >= 3 words, 100% for 1-2 words, and whole-phrase
        // kept while skipping low-coverage stitched words.
        assertFalse(
            PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(
                PronunciationCapabilities(totalWordCount = 2, matchedHumanWordCount = 1)
            )
        )
        assertTrue(
            PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(
                PronunciationCapabilities(totalWordCount = 2, matchedHumanWordCount = 2)
            )
        )
        assertFalse(
            PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(
                PronunciationCapabilities(totalWordCount = 20, matchedHumanWordCount = 12)
            )
        )
        assertTrue(
            PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(
                PronunciationCapabilities(totalWordCount = 20, matchedHumanWordCount = 13)
            )
        )
        val phraseWithLowWords =
            PronunciationPlaybackCyclePolicy.availableDecisions(
                PronunciationCapabilities(
                    hasHumanPhrase = true,
                    humanPhraseAccent = "es-MX",
                    totalWordCount = 4,
                    matchedHumanWordCount = 1,
                    hasNeuralTts = true,
                )
            )
        assertEquals(
            listOf(
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                PronunciationPlaybackMode.HUMAN_SLOW,
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                PronunciationPlaybackMode.NEURAL_TTS_SLOW,
            ),
            phraseWithLowWords.map { it.mode },
        )
    }

    private class TrackingByteSource(private val delegate: VpackByteSource) : VpackByteSource {
        val touchedRanges = ArrayList<IntRange>()

        override val size: Int
            get() = delegate.size

        private fun record(offset: Int, length: Int) {
            if (length > 0) touchedRanges.add(offset until (offset + length))
        }

        fun anyTouchedIn(range: IntRange): Boolean = touchedRanges.any {
            it.first <= range.last && it.last >= range.first
        }

        override fun getByte(offset: Int): Byte {
            record(offset, 1)
            return delegate.getByte(offset)
        }

        override fun readBytes(offset: Int, length: Int): ByteArray {
            record(offset, length)
            return delegate.readBytes(offset, length)
        }

        override fun readLeU16(offset: Int): Int {
            record(offset, 2)
            return delegate.readLeU16(offset)
        }

        override fun readLeI16(offset: Int): Int {
            record(offset, 2)
            return delegate.readLeI16(offset)
        }

        override fun readLeU32(offset: Int): Long {
            record(offset, 4)
            return delegate.readLeU32(offset)
        }

        override fun readLeU64(offset: Int): ULong {
            record(offset, 8)
            return delegate.readLeU64(offset)
        }

        override fun updateCrc32c(crcInit: Int, offset: Int, length: Int): Int {
            record(offset, length)
            return delegate.updateCrc32c(crcInit, offset, length)
        }
    }

    @Test
    fun openVerifiedMatchesParseZeroCopyAndRejectsCorruptedSlicesOnHit() {
        val fixtures = root.arr("vpack_valid_fixtures")
        assertEquals(2, fixtures.size)

        for (raw in fixtures) {
            val f = raw as CollabJsonValue.Obj
            val name = f.str("name")
            val bytes = decodeHex(f.str("vpack_hex"))

            // 1. Compare parse() vs openVerified(ByteArraySource) vs
            // openVerified(MappedByteBuffer).
            val parsed = VpackReader.parse(bytes)
            val tracking = TrackingByteSource(ByteArraySource(bytes))
            val openedTracking = VpackReader.openVerified(tracking)

            val h = openedTracking.header
            assertEquals("header parity $name", parsed.header, h)
            assertEquals("speakers parity $name", parsed.speakers, openedTracking.speakers)

            // Prove openVerified touched ZERO bytes in term table, clip table, or audio blob!
            val termRange = h.termOffset.toInt() until (h.termOffset.toInt() + h.termCount * 32)
            val clipRange = h.clipOffset.toInt() until (h.clipOffset.toInt() + h.clipCount * 32)
            val blobRange = h.blobOffset.toInt() until h.totalBytes.toInt()
            assertFalse(
                "openVerified must not scan term table ($name)",
                tracking.anyTouchedIn(termRange),
            )
            assertFalse(
                "openVerified must not scan clip table ($name)",
                tracking.anyTouchedIn(clipRange),
            )
            assertFalse(
                "openVerified must not touch audio blob ($name)",
                tracking.anyTouchedIn(blobRange),
            )

            // Real FileChannel.map(READ_ONLY) MappedByteBuffer verification.
            val tmpFile = Files.createTempFile("vpack-mmap-$name-", ".vpack")
            try {
                Files.write(tmpFile, bytes)
                val mapped =
                    FileChannel.open(tmpFile, StandardOpenOption.READ).use { ch ->
                        ch.map(FileChannel.MapMode.READ_ONLY, 0L, bytes.size.toLong())
                    }
                val parsedFromMmap = VpackReader.parse(ByteBufferSource(mapped))
                val openedFromMmap = VpackReader.openVerified(mapped)
                assertEquals("mmap parse header $name", parsed.header, parsedFromMmap.header)
                assertEquals("mmap open header $name", parsed.header, openedFromMmap.header)
                assertEquals("mmap open speakers $name", parsed.speakers, openedFromMmap.speakers)

                for (rawLookup in f.arr("expected_lookups")) {
                    val key = (rawLookup as CollabJsonValue.Obj).str("canonical_key")
                    val pTerm = parsed.lookup(key)!!
                    val oTerm = openedTracking.lookup(key)!!
                    val mTerm = openedFromMmap.lookup(key)!!
                    assertEquals("term parity tracking $name:$key", pTerm, oTerm)
                    assertEquals("term parity mmap $name:$key", pTerm, mTerm)
                    for (i in pTerm.clips.indices) {
                        val pClip = pTerm.clips[i]
                        val oClip = oTerm.clips[i]
                        val mClip = mTerm.clips[i]
                        assertEquals(
                            "speaker parity $name:$key[$i]",
                            parsed.speakerFor(pClip),
                            openedFromMmap.speakerFor(mClip),
                        )
                        assertArrayEquals(
                            "audio parity tracking $name:$key[$i]",
                            parsed.readClipAudio(pClip),
                            openedTracking.readClipAudio(oClip),
                        )
                        assertArrayEquals(
                            "audio parity mmap $name:$key[$i]",
                            parsed.readClipAudio(pClip),
                            openedFromMmap.readClipAudio(mClip),
                        )
                    }
                }
                for (rawMiss in f.arr("expected_misses")) {
                    val missKey = rawMiss.asStringOrNull()!!
                    assertNull("mmap miss $name:$missKey", openedFromMmap.lookup(missKey))
                }
            } finally {
                Files.deleteIfExists(tmpFile)
            }
        }

        // 2. Verify openVerified skips full-file CRC32C on unrelated audio bytes while still
        // rejecting disallowed licenses at open time and bad-magic / out-of-bounds slices on hit!
        val esBytes = decodeHex((fixtures[0] as CollabJsonValue.Obj).str("vpack_hex"))
        val esParsed = VpackReader.parse(esBytes)
        val cafeTerm = esParsed.lookup("cafetería")!!
        val comoTerm = esParsed.lookup("cómo")!!
        val cafeClip0 = cafeTerm.clips[0]

        // 2a. Flipping a byte inside "cafetería" audio body (after OggS) breaks parse() CRC32C,
        // while openVerified opens cleanly and still resolves untouched "cómo"!
        val bodyFlipped = esBytes.copyOf()
        bodyFlipped[cafeClip0.audioAbsoluteOffset + 12] =
            (bodyFlipped[cafeClip0.audioAbsoluteOffset + 12].toInt() xor 0xFF).toByte()
        try {
            VpackReader.parse(bodyFlipped)
            fail("parse() must reject flipped audio body via CRC32C")
        } catch (ex: VpackParseException) {
            assertEquals(VpackErrorCode.CHECKSUM_MISMATCH, ex.code)
        }
        val openedBodyFlipped = VpackReader.openVerified(bodyFlipped)
        assertEquals(comoTerm, openedBodyFlipped.lookup("cómo"))

        // 2b. Corrupting the OggS magic of "cafetería" clip 0 MUST be rejected on hit!
        val badOgg = esBytes.copyOf()
        badOgg[cafeClip0.audioAbsoluteOffset] = 'N'.code.toByte()
        val openedBadOgg = VpackReader.openVerified(badOgg)
        assertNull("lookup() must fail closed on bad OggS magic", openedBadOgg.lookup("cafetería"))
        try {
            openedBadOgg.lookupVerified("cafetería")
            fail("lookupVerified() must throw INVALID_AUDIO_FORMAT on corrupted OggS")
        } catch (ex: VpackParseException) {
            assertEquals(VpackErrorCode.INVALID_AUDIO_FORMAT, ex.code)
        }
        try {
            openedBadOgg.readClipAudio(cafeClip0)
            fail("readClipAudio() must throw INVALID_AUDIO_FORMAT on corrupted OggS")
        } catch (ex: VpackParseException) {
            assertEquals(VpackErrorCode.INVALID_AUDIO_FORMAT, ex.code)
        }

        // 2c. Corrupting clip 0 audio_len out of blob bounds MUST be rejected on hit!
        val badBounds = esBytes.copyOf()
        val clip0RecOff =
            esParsed.header.clipOffset.toInt() + cafeClip0.index * VpackReader.CLIP_RECORD_BYTES
        writeLeU32(badBounds, clip0RecOff + 4, 60_000L)
        val openedBadBounds = VpackReader.openVerified(badBounds)
        assertNull(
            "lookup() must fail closed on out-of-bounds clip",
            openedBadBounds.lookup("cafetería"),
        )
        try {
            openedBadBounds.lookupVerified("cafetería")
            fail("lookupVerified() must throw INVALID_CLIP_BOUNDS on out-of-bounds clip")
        } catch (ex: VpackParseException) {
            assertEquals(VpackErrorCode.INVALID_CLIP_BOUNDS, ex.code)
        }

        // 2d. Corrupting speaker license_id to disallowed 7 MUST be rejected immediately at
        // openVerified!
        val badLicense = esBytes.copyOf()
        badLicense[esParsed.header.speakerOffset.toInt() + 20] = 7.toByte()
        try {
            VpackReader.openVerified(badLicense)
            fail("openVerified() must reject disallowed speaker license_id=7 at open time")
        } catch (ex: VpackParseException) {
            assertEquals(VpackErrorCode.DISALLOWED_LICENSE, ex.code)
        }
    }

    @Test
    fun catalogManifestVectorsValidateAndFailClosedIdentically() {
        val section = root.obj("catalog_manifest_vectors")
        assertEquals(
            PronunciationCatalogParser.SCHEMA_VERSION.toLong(),
            section.long("schema_version"),
        )
        assertEquals(
            PronunciationCatalogParser.DEFAULT_CDN_BASE_URL,
            section.str("default_cdn_base_url"),
        )

        val validCases = section.arr("valid_manifests")
        assertTrue(validCases.size >= 2)
        for (raw in validCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val rawJson = c.str("raw_json")
            val manifest = PronunciationCatalogParser.parse(rawJson)
            val manifestFromBytes =
                PronunciationCatalogParser.parse(rawJson.toByteArray(Charsets.UTF_8))
            assertEquals("bytes==string $name", manifest, manifestFromBytes)
            assertEquals(
                "schemaVersion $name",
                c.long("expected_schema_version").toInt(),
                manifest.schemaVersion,
            )
            assertEquals("cdnBaseUrl $name", c.str("expected_cdn_base_url"), manifest.cdnBaseUrl)

            val expectedLangs = c.arr("expected_languages")
            assertEquals("language count $name", expectedLangs.size, manifest.orderedLanguages.size)
            for (i in expectedLangs.indices) {
                val el = expectedLangs[i] as CollabJsonValue.Obj
                val lang = el.str("lang")
                val entry =
                    assertNotNull("Missing entry $lang in $name", manifest.entry(lang)).let {
                        manifest.entry(lang)!!
                    }
                assertEquals("ordered[$i] $name", entry, manifest.orderedLanguages[i])
                assertEquals("subtag lookup $name:$lang", entry, manifest.entry("$lang-ZZ"))
                assertEquals("packRev $name:$lang", el.long("pack_rev"), entry.packRevision)
                assertEquals(
                    "corePath $name:$lang",
                    el.str("core_pack_path"),
                    entry.corePack.path,
                )
                assertEquals(
                    "coreBytes $name:$lang",
                    el.long("core_pack_bytes"),
                    entry.corePack.bytes,
                )
                assertEquals(
                    "coreSha $name:$lang",
                    el.str("core_pack_sha256"),
                    entry.corePack.sha256,
                )
                assertEquals(
                    "numBuckets $name:$lang",
                    el.long("num_buckets").toInt(),
                    entry.buckets.numBuckets,
                )
                assertEquals(
                    "urlTemplate $name:$lang",
                    el.str("url_template"),
                    entry.buckets.urlTemplate,
                )
                assertEquals(
                    "resolveBucketPath $name:$lang",
                    "v1/$lang/b/1a.vpack",
                    entry.buckets.resolveBucketPath("1A"),
                )
                val hasBloom = el.bool("has_bloom")
                if (hasBloom) {
                    val bloom =
                        assertNotNull("Expected bloom for $name:$lang", entry.bloom).let {
                            entry.bloom!!
                        }
                    assertEquals("bloomPath $name:$lang", el.str("bloom_path"), bloom.path)
                    assertEquals("bloomBytes $name:$lang", el.long("bloom_bytes"), bloom.bytes)
                    assertEquals("bloomSha $name:$lang", el.str("bloom_sha256"), bloom.sha256)
                } else {
                    assertNull("Expected null bloom for $name:$lang", entry.bloom)
                }
                assertEquals("notices $name:$lang", el.optStr("notices"), entry.notices)
            }
            assertNull("unsafe lookup returns null $name", manifest.entry("../es"))
        }

        val invalidCases = section.arr("invalid_manifests")
        assertTrue(invalidCases.size >= 20)
        for (raw in invalidCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val expectedError = c.str("expected_error")
            try {
                PronunciationCatalogParser.parse(c.str("raw_json"))
                fail("Expected PronunciationCatalogParseException($expectedError) for '$name'")
            } catch (ex: PronunciationCatalogParseException) {
                assertEquals("catalog error for '$name'", expectedError, ex.code.wire)
            }
        }

        // Hard 512 KiB catalog cap + loopback HTTP opt-in + invalid UTF-8 checks.
        val oversized =
            ByteArray(PronunciationCatalogParser.MAX_CATALOG_BYTES + 1) { ' '.code.toByte() }
        try {
            PronunciationCatalogParser.parse(oversized)
            fail("Expected payload_too_large for oversized catalog")
        } catch (ex: PronunciationCatalogParseException) {
            assertEquals(PronunciationCatalogErrorCode.PAYLOAD_TOO_LARGE, ex.code)
        }
        try {
            PronunciationCatalogParser.parse(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
            fail("Expected invalid_json for malformed UTF-8")
        } catch (ex: PronunciationCatalogParseException) {
            assertEquals(PronunciationCatalogErrorCode.INVALID_JSON, ex.code)
        }
        val loopbackJson =
            """{"schema_version":1,"cdn_base_url":"http://127.0.0.1:8080/","languages":[]}"""
        try {
            PronunciationCatalogParser.parse(loopbackJson, allowLoopbackHttp = false)
            fail("Expected invalid_cdn_base_url for loopback HTTP when disallowed")
        } catch (ex: PronunciationCatalogParseException) {
            assertEquals(PronunciationCatalogErrorCode.INVALID_CDN_BASE_URL, ex.code)
        }
        val parsedLoopback =
            PronunciationCatalogParser.parse(loopbackJson, allowLoopbackHttp = true)
        assertEquals("http://127.0.0.1:8080", parsedLoopback.cdnBaseUrl)
    }

    @Test
    fun untrustedBucketCountsNeverCrashAndValidatedApisRejectThem() {
        val badCounts = listOf(Int.MIN_VALUE, -1, 0, 3, 100, 300, 65_537, 131_072)
        val fallbackIdx =
            VpackBucketKey.bucketIndex("es", "cafetería", VpackBucketKey.MIN_BUCKET_COUNT)
        val fallbackHex =
            VpackBucketKey.bucketHex("es", "cafetería", VpackBucketKey.MIN_BUCKET_COUNT)
        val fallbackPath =
            VpackBucketKey.bucketPath("es", "cafetería", VpackBucketKey.MIN_BUCKET_COUNT)

        for (bad in badCounts) {
            assertFalse("isValidBucketCount($bad)", VpackBucketKey.isValidBucketCount(bad))
            assertEquals(fallbackIdx, VpackBucketKey.bucketIndex("es", "cafetería", bad))
            assertEquals(fallbackHex, VpackBucketKey.bucketHex("es", "cafetería", bad))
            assertEquals(fallbackPath, VpackBucketKey.bucketPath("es", "cafetería", bad))
            try {
                VpackBucketKey.validatedBucketIndex("es", "cafetería", bad)
                fail("Expected invalid_bucket_count for $bad")
            } catch (ex: PronunciationCatalogParseException) {
                assertEquals(PronunciationCatalogErrorCode.INVALID_BUCKET_COUNT, ex.code)
            }
            try {
                VpackBucketKey.validatedBucketHex("es", "cafetería", bad)
                fail("Expected invalid_bucket_count for $bad")
            } catch (ex: PronunciationCatalogParseException) {
                assertEquals(PronunciationCatalogErrorCode.INVALID_BUCKET_COUNT, ex.code)
            }
            try {
                VpackBucketKey.validatedBucketPath("es", "cafetería", bad)
                fail("Expected invalid_bucket_count for $bad")
            } catch (ex: PronunciationCatalogParseException) {
                assertEquals(PronunciationCatalogErrorCode.INVALID_BUCKET_COUNT, ex.code)
            }
        }
        assertTrue(VpackBucketKey.isValidBucketCount(1))
        assertEquals(0, VpackBucketKey.validatedBucketIndex("es", "cafetería", 1))
        assertEquals("00", VpackBucketKey.validatedBucketHex("es", "cafetería", 1))
        assertEquals("v1/es/b/00.vpack", VpackBucketKey.validatedBucketPath("es", "cafetería", 1))
        assertTrue(VpackBucketKey.isValidBucketCount(65_536))
    }

    @Test
    fun vpackLicenseDeedUrlsAndAttributionUrlNormalizationMatchPolicy() {
        assertEquals(
            "https://creativecommons.org/publicdomain/zero/1.0/",
            VpackLicense.CC0_1_0.deedUrl,
        )
        assertEquals(
            "https://creativecommons.org/publicdomain/mark/1.0/",
            VpackLicense.PUBLIC_DOMAIN.deedUrl,
        )
        assertEquals(
            "https://creativecommons.org/licenses/by/2.0/fr/",
            VpackLicense.CC_BY_2_0_FR.deedUrl,
        )
        assertEquals(
            "https://creativecommons.org/licenses/by/3.0/",
            VpackLicense.CC_BY_3_0.deedUrl,
        )
        assertEquals(
            "https://creativecommons.org/licenses/by/4.0/",
            VpackLicense.CC_BY_4_0.deedUrl,
        )
        assertEquals(
            "https://creativecommons.org/licenses/by-sa/3.0/",
            VpackLicense.CC_BY_SA_3_0.deedUrl,
        )
        assertEquals(
            "https://creativecommons.org/licenses/by-sa/4.0/",
            VpackLicense.CC_BY_SA_4_0.deedUrl,
        )

        assertEquals(
            "https://commons.wikimedia.org/",
            normalizeAttributionBaseUrl("https://commons.wikimedia.org/wiki/File:"),
        )
        assertEquals(
            "https://commons.wikimedia.org/",
            normalizeAttributionBaseUrl("https://commons.wikimedia.org/wiki/File:/"),
        )
        assertEquals(
            "https://commons.wikimedia.org/",
            normalizeAttributionBaseUrl("https://commons.wikimedia.org/wiki/Special:FilePath/"),
        )
        assertEquals(
            "https://lingualibre.org/",
            normalizeAttributionBaseUrl("HTTPS://lingualibre.org/wiki/File:"),
        )
        assertEquals(
            "https://commons.wikimedia.org/wiki/File:De-Hallo.ogg",
            normalizeAttributionBaseUrl("https://commons.wikimedia.org/wiki/File:De-Hallo.ogg"),
        )
        assertEquals(
            "https://lingualibre.org",
            normalizeAttributionBaseUrl("  https://lingualibre.org  "),
        )
        assertEquals(
            "http://127.0.0.1:8080/audio",
            normalizeAttributionBaseUrl("http://127.0.0.1:8080/audio"),
        )
        for (bad in
            listOf(
                "",
                "   ",
                "javascript:alert(1)",
                "file:///etc/passwd",
                "ftp://example.com/clip.ogg",
                "https://",
                "https://user:pass@commons.wikimedia.org/",
                "https://commons.wikimedia.org/bad path",
            )) {
            assertEquals(
                "Expected invalid URL rejected: $bad",
                "",
                normalizeAttributionBaseUrl(bad),
            )
        }
    }
}
