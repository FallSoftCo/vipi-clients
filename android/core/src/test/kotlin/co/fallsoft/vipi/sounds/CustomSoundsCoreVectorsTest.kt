package co.fallsoft.vipi.sounds

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loads `qa/protocol/custom-sounds-vectors-v1.json` and verifies 100% parity with Swift
 * `VipiCoreTests.CustomSoundsVectorTests`, plus real PCM Float32 DSP signal invariants.
 */
class CustomSoundsCoreVectorsTest {
    private val root: CollabJsonValue.Obj by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/custom-sounds-vectors-v1.json"),
                File("../qa/protocol/custom-sounds-vectors-v1.json"),
                File("qa/protocol/custom-sounds-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile } ?: error("Missing custom-sounds-vectors-v1.json")
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private fun CollabJsonValue.Obj.str(k: String): String =
        (entries[k] as CollabJsonValue.Str).value

    private fun CollabJsonValue.Obj.optStr(k: String): String? =
        (entries[k] as? CollabJsonValue.Str)?.value

    private fun CollabJsonValue.Obj.long(k: String): Long = entries[k]!!.asLongOrNull()!!

    private fun CollabJsonValue.Obj.optLong(k: String): Long? = entries[k]?.asLongOrNull()

    private fun CollabJsonValue.Obj.bool(k: String): Boolean =
        (entries[k] as CollabJsonValue.Bool).value

    private fun CollabJsonValue.Obj.optDouble(k: String): Double? =
        when (val v = entries[k]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> null
        }

    private fun CollabJsonValue.Obj.double(k: String): Double = requireNotNull(optDouble(k))

    private fun CollabJsonValue.Obj.arr(k: String): List<CollabJsonValue> =
        (entries[k] as CollabJsonValue.Arr).items

    private fun parseManifest(obj: CollabJsonValue.Obj): CustomSoundManifest =
        CustomSoundManifest(
            version = obj.long("version").toInt(),
            slot = requireNotNull(CustomSoundSlot.fromWireName(obj.str("slot"))),
            mediaId = obj.str("mediaId"),
            sha256 = obj.str("sha256"),
            durationMs = obj.long("durationMs"),
            byteLength = obj.long("byteLength"),
            mimeType = obj.str("mimeType"),
            updatedAtMs = obj.long("updatedAtMs"),
            removed = obj.bool("removed"),
        )

    @Test
    fun goldenVectorCountMeetsMinimum80AndConstantsMatch() {
        val declaredTotal = root.long("total_vector_count").toInt()
        assertTrue(declaredTotal >= 80)
        val sections =
            listOf(
                "policy_and_silencer_cases",
                "container_and_media_cases",
                "manifest_wire_cases",
                "manifest_update_cases",
                "push_privacy_cases",
                "cache_filename_cases",
                "android_channel_cases",
                "dsp_normalization_cases",
            )
        assertEquals(declaredTotal, sections.sumOf { root.arr(it).size })

        val c = root.entries["constants"] as CollabJsonValue.Obj
        assertEquals(c.long("manifest_version").toInt(), CustomSoundsPolicy.MANIFEST_VERSION)
        assertEquals("allow_trusted_friends", c.str("default_global_policy"))
        assertNotEquals("ask_per_friend", CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY.wireName)
        assertEquals(
            c.str("default_global_policy"),
            CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY.wireName,
        )
        assertEquals(c.long("min_duration_ms"), CustomSoundsPolicy.MIN_DURATION_MS)
        assertEquals(c.long("max_duration_ms"), CustomSoundsPolicy.MAX_DURATION_MS)
        assertEquals(c.long("max_payload_bytes"), CustomSoundsPolicy.MAX_PAYLOAD_BYTES)
        assertEquals(c.double("target_loudness_lufs"), CustomSoundsPolicy.TARGET_LOUDNESS_LUFS, 0.0)
        assertEquals(
            c.double("true_peak_ceiling_dbtp"),
            CustomSoundsPolicy.TRUE_PEAK_CEILING_DBTP,
            0.0,
        )
        assertEquals(c.double("max_linear_peak"), CustomSoundsPolicy.MAX_LINEAR_PEAK, 0.0)
        assertEquals(c.double("silence_floor_lufs"), CustomSoundsPolicy.SILENCE_FLOOR_LUFS, 0.0)
        assertEquals(c.long("fade_in_ms").toInt(), CustomSoundsPolicy.FADE_IN_MS)
        assertEquals(c.long("fade_out_ms").toInt(), CustomSoundsPolicy.FADE_OUT_MS)
        assertEquals(c.long("burst_cooldown_ms"), CustomSoundsPolicy.BURST_COOLDOWN_MS)
        assertEquals(c.long("manifest_max_age_ms"), CustomSoundsPolicy.MANIFEST_MAX_AGE_MS)
        assertEquals(c.long("max_filename_length").toInt(), CustomSoundsPolicy.MAX_FILENAME_LENGTH)
        assertEquals(
            c.long("android_max_rotations_per_24h").toInt(),
            CustomSoundsPolicy.ANDROID_MAX_ROTATIONS_PER_24H,
        )
        assertEquals(
            c.long("android_rotation_window_ms"),
            CustomSoundsPolicy.ANDROID_ROTATION_WINDOW_MS,
        )
        assertEquals(
            c.long("android_max_dynamic_channels").toInt(),
            CustomSoundsPolicy.ANDROID_MAX_DYNAMIC_CHANNELS,
        )
        assertEquals(
            c.str("android_default_message_channel_id"),
            CustomSoundsPolicy.ANDROID_DEFAULT_MESSAGE_CHANNEL_ID,
        )
        assertEquals(
            c.str("android_default_call_me_channel_id"),
            CustomSoundsPolicy.ANDROID_DEFAULT_CALL_ME_CHANNEL_ID,
        )
        assertEquals(
            c.str("android_default_group_channel_id"),
            CustomSoundsPolicy.ANDROID_DEFAULT_GROUP_CHANNEL_ID,
        )
        assertEquals(
            c.long("ios_max_cached_sounds").toInt(),
            CustomSoundsPolicy.IOS_MAX_CACHED_SOUNDS,
        )
        assertEquals(c.long("ios_max_cache_bytes"), CustomSoundsPolicy.IOS_MAX_CACHE_BYTES)
    }

    @Test
    fun policyAndHardSafetySilencerMatrixMatchesAllGoldenVectors() {
        val cases = root.arr("policy_and_silencer_cases")
        assertTrue(cases.size >= 25)
        for (raw in cases) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val ctx =
                CustomSoundEvaluationContext(
                    eventSlot = requireNotNull(CustomSoundSlot.fromWireName(o.str("event_slot"))),
                    entityId = o.str("entity_id"),
                    globalPolicy =
                        requireNotNull(
                            CustomSoundGlobalPolicy.fromWireName(o.str("global_policy"))
                        ),
                    peerOverride =
                        requireNotNull(
                            CustomSoundPeerOverride.fromWireName(o.str("peer_override"))
                        ),
                    isSignedIn = o.bool("is_signed_in"),
                    isGuest = o.bool("is_guest"),
                    isTrustedSender = o.bool("is_trusted_sender"),
                    isMessageRequest = o.bool("is_message_request"),
                    isBlocked = o.bool("is_blocked"),
                    hasUnreviewedIdentityChange = o.bool("has_unreviewed_identity_change"),
                    isChatMuted = o.bool("is_chat_muted"),
                    isDowntimeActive = o.bool("is_downtime_active"),
                    isEtiquetteQuietWindow = o.bool("is_etiquette_quiet_window"),
                    isOsDndActive = o.bool("is_os_dnd_active"),
                    nowMs = o.long("now_ms"),
                    lastCustomPlayAtMs = o.optLong("last_custom_play_at_ms"),
                    burstCooldownMs = o.long("burst_cooldown_ms"),
                    manifest =
                        (o.entries["manifest"] as? CollabJsonValue.Obj)?.let(::parseManifest),
                    verifiedBlobSha256 = o.optStr("verified_blob_sha256"),
                    verifiedBlobBytes = o.optLong("verified_blob_bytes"),
                    isLocalAssetReady = o.bool("is_local_asset_ready"),
                )
            val actual = CustomSoundsCore.evaluatePlayback(ctx)
            assertEquals("action '$name'", o.str("expected_action"), actual.action.wireName)
            assertEquals("reason '$name'", o.str("expected_reason"), actual.reason)
            assertEquals("mediaId '$name'", o.optStr("expected_media_id"), actual.resolvedMediaId)
            assertEquals(
                "lastPlay '$name'",
                o.optLong("expected_updated_last_play_ms"),
                actual.updatedLastCustomPlayAtMs,
            )
        }
    }

    @Test
    fun containerAndMediaValidationMatchesAllGoldenVectors() {
        for (raw in root.arr("container_and_media_cases")) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val res =
                CustomSoundsCore.validateSoundContainer(
                    o.str("filename"),
                    o.optStr("declared_mime"),
                    hexToBytes(o.str("header_hex")),
                    o.long("byte_length"),
                    o.long("duration_ms"),
                )
            assertEquals("valid '$name'", o.bool("expected_valid"), res.valid)
            assertEquals("mime '$name'", o.optStr("expected_canonical_mime"), res.canonicalMime)
            assertEquals("ext '$name'", o.optStr("expected_canonical_ext"), res.canonicalExtension)
            assertEquals("reason '$name'", o.optStr("expected_reason"), res.rejectedReason)
        }
    }

    @Test
    fun wireManifestUpdatePushPrivacyAndCacheFilenamesMatchGoldenVectors() {
        for (raw in root.arr("manifest_wire_cases")) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val decoded = CustomSoundsCore.decodeManifestJson(o.str("raw_json"))
            if (o.bool("expected_valid")) {
                assertNotNull("manifest '$name'", decoded.manifest)
                assertNull("error '$name'", decoded.errorReason)
                assertEquals(
                    "json '$name'",
                    o.str("expected_canonical_json"),
                    CustomSoundsCore.encodeManifestJson(decoded.manifest!!),
                )
            } else {
                assertNull("manifest '$name'", decoded.manifest)
                assertEquals("error '$name'", o.str("expected_error"), decoded.errorReason)
            }
        }
        for (raw in root.arr("manifest_update_cases")) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val cur = (o.entries["current"] as? CollabJsonValue.Obj)?.let(::parseManifest)
            val inc = parseManifest(o.entries["incoming"] as CollabJsonValue.Obj)
            val d = CustomSoundsCore.shouldAcceptManifestUpdate(cur, inc, o.long("now_ms"))
            assertEquals("accepted '$name'", o.bool("expected_accepted"), d.accepted)
            assertEquals("reason '$name'", o.str("expected_reason"), d.reason)
        }
        for (raw in root.arr("push_privacy_cases")) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val keys = o.arr("outer_keys").map { (it as CollabJsonValue.Str).value }
            val expected = o.arr("expected_leaked_fields").map { (it as CollabJsonValue.Str).value }
            val r = CustomSoundsCore.validateOuterPushPayload(keys, o.optStr("aps_sound_field"))
            assertEquals("safe '$name'", o.bool("expected_privacy_safe"), r.isPrivacySafe)
            assertEquals("leaked '$name'", expected, r.leakedFields)
            assertEquals("reason '$name'", o.optStr("expected_reason"), r.reason)
        }
        for (raw in root.arr("cache_filename_cases")) {
            val o = raw as CollabJsonValue.Obj
            val actual =
                CustomSoundsCore.localCacheFilename(
                    requireNotNull(CustomSoundSlot.fromWireName(o.str("slot"))),
                    o.str("entity_id"),
                    o.str("sound_sha256"),
                    o.str("platform_ext"),
                )
            assertEquals(o.str("name"), o.optStr("expected_filename"), actual)
        }
    }

    @Test
    fun androidNotificationChannelRotationAndGcMatchAllGoldenVectors() {
        for (raw in root.arr("android_channel_cases")) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val initial =
                o.arr("initial_channels").map { chRaw ->
                    val ch = chRaw as CollabJsonValue.Obj
                    AndroidSoundChannelRecord(
                        ch.str("channel_id"),
                        requireNotNull(CustomSoundSlot.fromWireName(ch.str("slot"))),
                        ch.str("entity_id"),
                        ch.str("sound_sha256"),
                        ch.long("created_at_ms"),
                        ch.long("last_used_at_ms"),
                        ch.bool("user_modified_os_settings"),
                    )
                }
            val hist =
                (o.entries["initial_history"] as CollabJsonValue.Obj).entries.mapValues { (_, v) ->
                    (v as CollabJsonValue.Arr).items.map { it.asLongOrNull()!! }
                }
            val state = AndroidChannelRegistryState(initial, hist)
            val expDel = o.arr("expected_deleted_ids").map { (it as CollabJsonValue.Str).value }
            if (o.str("op") == "resolve") {
                val res =
                    CustomSoundsCore.resolveAndroidNotificationChannel(
                        state,
                        requireNotNull(CustomSoundSlot.fromWireName(o.str("slot"))),
                        o.str("entity_id"),
                        o.str("sound_sha256"),
                        o.long("now_ms"),
                    )
                assertEquals(
                    "resolved '$name'",
                    o.str("expected_resolved_id"),
                    res.resolvedChannelId,
                )
                assertEquals(
                    "fallback '$name'",
                    o.bool("expected_fallback"),
                    res.usedFallbackDefault,
                )
                assertEquals(
                    "created '$name'",
                    o.optStr("expected_created_id"),
                    res.createdChannelId,
                )
                assertEquals("deleted '$name'", expDel, res.deletedChannelIds)
                assertEquals(
                    "rotations '$name'",
                    o.long("expected_rotations_used").toInt(),
                    res.rotationsUsedInWindow,
                )
                assertEquals(
                    "budget '$name'",
                    o.long("expected_remaining_budget").toInt(),
                    res.remainingRotationBudget,
                )
                assertEquals("reason '$name'", o.str("expected_reason"), res.reason)
            } else {
                val gc =
                    CustomSoundsCore.collectGarbageChannels(
                        state,
                        requireNotNull(CustomSoundGcTrigger.fromWireName(o.str("trigger"))),
                        o.optStr("entity_id"),
                        o.optStr("slot")?.let { requireNotNull(CustomSoundSlot.fromWireName(it)) },
                    )
                assertEquals("gc del '$name'", expDel, gc.deletedChannelIds)
                assertEquals(
                    "gc rem '$name'",
                    o.long("expected_remaining_channels").toInt(),
                    gc.updatedState.activeChannels.size,
                )
                assertEquals(
                    "gc hist '$name'",
                    o.bool("expected_history_cleared"),
                    gc.updatedState.rotationHistory.isEmpty(),
                )
            }
        }
    }

    @Test
    fun dspAudioNormalizerMatchesAllGoldenVectorsAndTransientSafetyInvariants() {
        for (raw in root.arr("dsp_normalization_cases")) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val sr = o.long("sample_rate_hz").toInt()
            val pcm =
                synthesizeWaveform(
                    o.str("waveform"),
                    sr,
                    o.long("duration_ms"),
                    o.double("frequency_hz"),
                    o.double("amplitude"),
                )
            val norm = CustomSoundAudioNormalizer.normalize(pcm, sr, channels = 1)
            assertEquals("accepted '$name'", o.bool("expected_accepted"), norm.accepted)
            assertEquals(
                "rejected '$name'",
                o.optStr("expected_rejected_reason"),
                norm.rejectedReason,
            )
            if (norm.accepted) {
                val maxPeak = o.double("expected_max_true_peak")
                assertTrue("samplePeak '$name'", norm.outputSamplePeakLinear <= maxPeak + 1e-5)
                assertTrue("truePeak '$name'", norm.outputTruePeakLinear <= maxPeak + 1e-5)
                assertTrue(
                    "dBTP '$name'",
                    norm.outputTruePeakDbtp <= CustomSoundsPolicy.TRUE_PEAK_CEILING_DBTP + 1e-3,
                )
                assertEquals(
                    "peakLimited '$name'",
                    o.bool("expected_peak_limited"),
                    norm.peakLimited,
                )
                val expLufs = o.optDouble("expected_output_lufs")
                if (expLufs != null)
                    assertEquals(
                        "LUFS '$name'",
                        expLufs,
                        norm.outputLoudnessLufs,
                        o.double("lufs_tolerance"),
                    )
                if (o.bool("verify_50ms_fade_in")) verifyFadeInAndDeclick(name, norm)
            }
        }
    }

    @Test
    fun stereoDownmixEdgeCasesAndChannelExhaustionBranchesCovered() {
        val sr = 24_000
        val stereo =
            FloatArray(sr * 2) { idx -> (0.2 * sin(2.0 * PI * 660.0 * (idx / 2) / sr)).toFloat() }
        val stereoNorm = CustomSoundAudioNormalizer.normalize(stereo, sr, channels = 2)
        assertTrue(stereoNorm.accepted)
        assertEquals(-16.0, stereoNorm.outputLoudnessLufs, 0.15)
        val monoDefault = CustomSoundAudioNormalizer.normalize(stereoNorm.outputSamples, sr)
        assertTrue(monoDefault.accepted)
        assertEquals(
            monoDefault.outputLoudnessLufs,
            CustomSoundAudioNormalizer.measureLoudnessLufs(monoDefault.outputSamples, sr),
            1e-4,
        )
        assertEquals(
            monoDefault.outputTruePeakLinear,
            CustomSoundAudioNormalizer.measureTruePeak(monoDefault.outputSamples),
            1e-5,
        )
        assertEquals(
            "unsupported_sample_format",
            CustomSoundAudioNormalizer.normalize(FloatArray(100), 4_000, 1).rejectedReason,
        )
        assertEquals(
            "unsupported_sample_format",
            CustomSoundAudioNormalizer.normalize(FloatArray(100), 24_000, 3).rejectedReason,
        )
        assertEquals(
            "invalid_duration",
            CustomSoundAudioNormalizer.normalize(FloatArray(101), 24_000, 2).rejectedReason,
        )
        assertEquals(
            "invalid_duration",
            CustomSoundAudioNormalizer.normalize(FloatArray(4), 24_000, 1).rejectedReason,
        )
        assertEquals(
            "non_finite_samples",
            CustomSoundAudioNormalizer.normalize(FloatArray(200) { Float.NaN }, sr, 1)
                .rejectedReason,
        )
        assertEquals(
            "silence_only",
            CustomSoundAudioNormalizer.normalize(FloatArray(sr).also { it[0] = 1f }, sr, 1)
                .rejectedReason,
        )
        assertEquals(
            Double.NEGATIVE_INFINITY,
            CustomSoundAudioNormalizer.measureLoudnessLufs(FloatArray(0), sr),
            0.0,
        )
        assertEquals(0.0, CustomSoundAudioNormalizer.measureTruePeak(FloatArray(0)), 0.0)

        val noManifest =
            CustomSoundsCore.evaluatePlayback(
                CustomSoundEvaluationContext(CustomSoundSlot.MESSAGE, "peer-bob", nowMs = 10_000L)
            )
        assertEquals("no_custom_sound", noManifest.reason)
        val sha = CustomSoundsCore.sha256Hex("blob")
        val m =
            CustomSoundManifest(
                1,
                CustomSoundSlot.MESSAGE,
                "snd_bob_001",
                sha,
                1200L,
                16000L,
                "audio/mp4",
                9_000L,
            )
        val mismatch =
            CustomSoundsCore.evaluatePlayback(
                CustomSoundEvaluationContext(
                    CustomSoundSlot.MESSAGE,
                    "peer-bob",
                    nowMs = 10_000L,
                    manifest = m,
                    verifiedBlobSha256 = sha,
                    verifiedBlobBytes = 15999L,
                    isLocalAssetReady = true,
                )
            )
        assertEquals("size_mismatch", mismatch.reason)
        assertEquals("malformed_json", CustomSoundsCore.decodeManifestJson("{bad").errorReason)
        assertEquals("missing_field", CustomSoundsCore.decodeManifestJson("{}").errorReason)
        assertNull(CustomSoundsCore.encodeManifestJson(m.copy(removed = true)))

        val locked =
            (0 until 16).map { i ->
                val id =
                    CustomSoundsCore.deterministicAndroidChannelId(
                        CustomSoundSlot.MESSAGE,
                        "p-$i",
                        sha,
                    )!!
                AndroidSoundChannelRecord(
                    id,
                    CustomSoundSlot.MESSAGE,
                    "p-$i",
                    sha,
                    1000L + i,
                    1000L + i,
                    true,
                )
            }
        val capRes =
            CustomSoundsCore.resolveAndroidNotificationChannel(
                AndroidChannelRegistryState(locked, emptyMap()),
                CustomSoundSlot.GROUP,
                "grp-x",
                sha,
                50_000L,
            )
        assertEquals("channel_cap_exhausted", capRes.reason)
        assertEquals(
            "invalid_channel_input",
            CustomSoundsCore.resolveAndroidNotificationChannel(
                    AndroidChannelRegistryState(),
                    CustomSoundSlot.MESSAGE,
                    " ",
                    "bad",
                    10L,
                )
                .reason,
        )
        assertTrue(
            CustomSoundsCore.collectGarbageChannels(
                    AndroidChannelRegistryState(locked),
                    CustomSoundGcTrigger.PEER_BLOCKED,
                    "",
                )
                .deletedChannelIds
                .isEmpty()
        )
    }

    private fun verifyFadeInAndDeclick(name: String, norm: CustomSoundNormalizedAudio) {
        val out = norm.outputSamples
        assertEquals("t=0 '$name'", 0.0f, out[0], 1e-6f)
        assertEquals("t=end '$name'", 0.0f, out[out.lastIndex], 1e-6f)
        val n10 = minOf((norm.sampleRateHz * 10) / 1000, out.size)
        val max10 = (0 until n10).maxOf { abs(out[it].toDouble()) }
        assertTrue("10ms fade '$name'", max10 <= norm.outputSamplePeakLinear * 0.11 + 1e-4)
    }

    private fun synthesizeWaveform(
        kind: String,
        sr: Int,
        durMs: Long,
        freq: Double,
        amp: Double,
    ): FloatArray {
        val n = ((sr.toLong() * durMs) / 1000L).toInt()
        if (kind == "empty" || n <= 0) return FloatArray(0)
        val out = FloatArray(n)
        when (kind) {
            "silence" -> Unit
            "sine" -> for (i in 0 until n) out[i] = (amp * sin(2.0 * PI * freq * i / sr)).toFloat()
            "clipped_sine" ->
                for (i in 0 until n) out[i] =
                    (amp * sin(2.0 * PI * freq * i / sr)).coerceIn(-1.0, 1.0).toFloat()
            "step" -> for (i in 0 until n) out[i] = amp.toFloat()
            "cosine_burst" ->
                for (i in 0 until n) out[i] = (amp * cos(2.0 * PI * freq * i / sr)).toFloat()
            "impulse_100ms" -> out[((sr * 100) / 1000).coerceIn(0, n - 1)] = amp.toFloat()
            "intersample_fs4_burst" -> {
                val s = (sr * 100) / 1000
                for (i in s until minOf(n, s + (sr * 10) / 1000)) {
                    out[i] = (amp * cos((2.0 * PI * freq * i / sr) + (PI / 4.0))).toFloat()
                }
            }
            else -> error("Unknown waveform: $kind")
        }
        return out
    }
}
