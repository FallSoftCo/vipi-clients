import Foundation
import VipiCore
import XCTest

/// Verifies every canonical golden vector in `qa/protocol/custom-sounds-vectors-v1.json`
/// (shared identically with Android `:core:test` `CustomSoundsCoreVectorsTest`) plus real PCM DSP
/// signal invariants.
final class CustomSoundsVectorTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        let fileURL = URL(fileURLWithPath: #filePath)
        let repoRoot =
            fileURL
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let fixtureURL =
            repoRoot
            .appendingPathComponent("qa")
            .appendingPathComponent("protocol")
            .appendingPathComponent("custom-sounds-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private static func hexToData(_ hex: String) -> Data {
        var bytes: [UInt8] = []
        bytes.reserveCapacity(hex.count / 2)
        var idx = hex.startIndex
        while idx < hex.endIndex {
            let next = hex.index(idx, offsetBy: 2)
            bytes.append(UInt8(hex[idx..<next], radix: 16)!)
            idx = next
        }
        return Data(bytes)
    }

    private static func parseManifest(_ dict: [String: Any]) throws -> CustomSoundManifest {
        let version = try XCTUnwrap((dict["version"] as? NSNumber)?.intValue)
        let slotRaw = try XCTUnwrap(dict["slot"] as? String)
        let slot = try XCTUnwrap(CustomSoundSlot.fromWireName(slotRaw))
        let mediaId = try XCTUnwrap(dict["mediaId"] as? String)
        let sha256 = try XCTUnwrap(dict["sha256"] as? String)
        let durationMs = try XCTUnwrap((dict["durationMs"] as? NSNumber)?.int64Value)
        let byteLength = try XCTUnwrap((dict["byteLength"] as? NSNumber)?.int64Value)
        let mimeType = try XCTUnwrap(dict["mimeType"] as? String)
        let updatedAtMs = try XCTUnwrap((dict["updatedAtMs"] as? NSNumber)?.int64Value)
        let removed = try XCTUnwrap(dict["removed"] as? Bool)
        return CustomSoundManifest(
            version: version,
            slot: slot,
            mediaId: mediaId,
            sha256: sha256,
            durationMs: durationMs,
            byteLength: byteLength,
            mimeType: mimeType,
            updatedAtMs: updatedAtMs,
            removed: removed
        )
    }

    func testGoldenVectorCountAndConstantsMatch() throws {
        let root = try Self.loadVectors()
        let declaredTotal = try XCTUnwrap((root["total_vector_count"] as? NSNumber)?.intValue)
        XCTAssertGreaterThanOrEqual(declaredTotal, 80)

        let sections = [
            "policy_and_silencer_cases",
            "container_and_media_cases",
            "manifest_wire_cases",
            "manifest_update_cases",
            "push_privacy_cases",
            "cache_filename_cases",
            "android_channel_cases",
            "dsp_normalization_cases"
        ]
        var sum = 0
        for key in sections {
            let arr = try XCTUnwrap(root[key] as? [[String: Any]])
            sum += arr.count
        }
        XCTAssertEqual(declaredTotal, sum)

        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(CustomSoundsPolicy.manifestVersion, (c["manifest_version"] as? NSNumber)?.intValue)
        XCTAssertEqual(c["default_global_policy"] as? String, "allow_trusted_friends")
        XCTAssertNotEqual(CustomSoundsPolicy.defaultGlobalPolicy.rawValue, "ask_per_friend")
        XCTAssertEqual(
            CustomSoundsPolicy.defaultGlobalPolicy.rawValue,
            c["default_global_policy"] as? String
        )
        XCTAssertEqual(CustomSoundsPolicy.minDurationMs, (c["min_duration_ms"] as? NSNumber)?.int64Value)
        XCTAssertEqual(CustomSoundsPolicy.maxDurationMs, (c["max_duration_ms"] as? NSNumber)?.int64Value)
        XCTAssertEqual(CustomSoundsPolicy.maxPayloadBytes, (c["max_payload_bytes"] as? NSNumber)?.int64Value)
        XCTAssertEqual(
            CustomSoundsPolicy.targetLoudnessLufs,
            (c["target_loudness_lufs"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(
            CustomSoundsPolicy.truePeakCeilingDbtp,
            (c["true_peak_ceiling_dbtp"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(CustomSoundsPolicy.maxLinearPeak, (c["max_linear_peak"] as? NSNumber)?.doubleValue)
        XCTAssertEqual(
            CustomSoundsPolicy.silenceFloorLufs,
            (c["silence_floor_lufs"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(CustomSoundsPolicy.fadeInMs, (c["fade_in_ms"] as? NSNumber)?.intValue)
        XCTAssertEqual(CustomSoundsPolicy.fadeOutMs, (c["fade_out_ms"] as? NSNumber)?.intValue)
        XCTAssertEqual(CustomSoundsPolicy.burstCooldownMs, (c["burst_cooldown_ms"] as? NSNumber)?.int64Value)
        XCTAssertEqual(
            CustomSoundsPolicy.manifestMaxAgeMs,
            (c["manifest_max_age_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertEqual(
            CustomSoundsPolicy.maxFilenameLength,
            (c["max_filename_length"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            CustomSoundsPolicy.androidMaxRotationsPer24h,
            (c["android_max_rotations_per_24h"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            CustomSoundsPolicy.androidRotationWindowMs,
            (c["android_rotation_window_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertEqual(
            CustomSoundsPolicy.androidMaxDynamicChannels,
            (c["android_max_dynamic_channels"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            CustomSoundsPolicy.androidDefaultMessageChannelId,
            c["android_default_message_channel_id"] as? String
        )
        XCTAssertEqual(
            CustomSoundsPolicy.androidDefaultCallMeChannelId,
            c["android_default_call_me_channel_id"] as? String
        )
        XCTAssertEqual(
            CustomSoundsPolicy.androidDefaultGroupChannelId,
            c["android_default_group_channel_id"] as? String
        )
        XCTAssertEqual(
            CustomSoundsPolicy.iosMaxCachedSounds,
            (c["ios_max_cached_sounds"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            CustomSoundsPolicy.iosMaxCacheBytes,
            (c["ios_max_cache_bytes"] as? NSNumber)?.int64Value
        )
    }

    func testPolicyAndHardSafetySilencerMatrixMatchesAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["policy_and_silencer_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 25)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let eventSlot = try XCTUnwrap(
                CustomSoundSlot.fromWireName(XCTUnwrap(entry["event_slot"] as? String)))
            let globalPolicy = try XCTUnwrap(
                CustomSoundGlobalPolicy.fromWireName(XCTUnwrap(entry["global_policy"] as? String)))
            let peerOverride = try XCTUnwrap(
                CustomSoundPeerOverride.fromWireName(XCTUnwrap(entry["peer_override"] as? String)))
            let manifestDict = entry["manifest"] as? [String: Any]
            let manifest = try manifestDict.map(Self.parseManifest)
            let ctx = CustomSoundEvaluationContext(
                eventSlot: eventSlot,
                entityId: try XCTUnwrap(entry["entity_id"] as? String),
                globalPolicy: globalPolicy,
                peerOverride: peerOverride,
                isSignedIn: try XCTUnwrap(entry["is_signed_in"] as? Bool),
                isGuest: try XCTUnwrap(entry["is_guest"] as? Bool),
                isTrustedSender: try XCTUnwrap(entry["is_trusted_sender"] as? Bool),
                isMessageRequest: try XCTUnwrap(entry["is_message_request"] as? Bool),
                isBlocked: try XCTUnwrap(entry["is_blocked"] as? Bool),
                hasUnreviewedIdentityChange: try XCTUnwrap(
                    entry["has_unreviewed_identity_change"] as? Bool),
                isChatMuted: try XCTUnwrap(entry["is_chat_muted"] as? Bool),
                isDowntimeActive: try XCTUnwrap(entry["is_downtime_active"] as? Bool),
                isEtiquetteQuietWindow: try XCTUnwrap(entry["is_etiquette_quiet_window"] as? Bool),
                isOsDndActive: try XCTUnwrap(entry["is_os_dnd_active"] as? Bool),
                nowMs: try XCTUnwrap((entry["now_ms"] as? NSNumber)?.int64Value),
                lastCustomPlayAtMs: (entry["last_custom_play_at_ms"] as? NSNumber)?.int64Value,
                burstCooldownMs: try XCTUnwrap((entry["burst_cooldown_ms"] as? NSNumber)?.int64Value),
                manifest: manifest,
                verifiedBlobSha256: entry["verified_blob_sha256"] as? String,
                verifiedBlobBytes: (entry["verified_blob_bytes"] as? NSNumber)?.int64Value,
                isLocalAssetReady: try XCTUnwrap(entry["is_local_asset_ready"] as? Bool)
            )
            let actual = CustomSoundsCore.evaluatePlayback(ctx)
            XCTAssertEqual(actual.action.rawValue, entry["expected_action"] as? String, "action '\(name)'")
            XCTAssertEqual(actual.reason, entry["expected_reason"] as? String, "reason '\(name)'")
            XCTAssertEqual(
                actual.resolvedMediaId,
                entry["expected_media_id"] as? String,
                "mediaId '\(name)'"
            )
            XCTAssertEqual(
                actual.updatedLastCustomPlayAtMs,
                (entry["expected_updated_last_play_ms"] as? NSNumber)?.int64Value,
                "updatedLastPlay '\(name)'"
            )
        }
    }

    func testContainerAndMediaValidationMatchesAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["container_and_media_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 20)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let res = CustomSoundsCore.validateSoundContainer(
                filename: try XCTUnwrap(entry["filename"] as? String),
                declaredMime: entry["declared_mime"] as? String,
                headerBytes: Self.hexToData(try XCTUnwrap(entry["header_hex"] as? String)),
                byteLength: try XCTUnwrap((entry["byte_length"] as? NSNumber)?.int64Value),
                durationMs: try XCTUnwrap((entry["duration_ms"] as? NSNumber)?.int64Value)
            )
            XCTAssertEqual(res.valid, entry["expected_valid"] as? Bool, "valid '\(name)'")
            XCTAssertEqual(
                res.canonicalMime,
                entry["expected_canonical_mime"] as? String,
                "mime '\(name)'"
            )
            XCTAssertEqual(
                res.canonicalExtension,
                entry["expected_canonical_ext"] as? String,
                "ext '\(name)'"
            )
            XCTAssertEqual(
                res.rejectedReason,
                entry["expected_reason"] as? String,
                "reason '\(name)'"
            )
        }
    }

    func testWireManifestUpdatePushPrivacyAndCacheFilenamesMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let wireCases = try XCTUnwrap(root["manifest_wire_cases"] as? [[String: Any]])
        for entry in wireCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let rawJson = try XCTUnwrap(entry["raw_json"] as? String)
            let expectedValid = try XCTUnwrap(entry["expected_valid"] as? Bool)
            let decoded = CustomSoundsCore.decodeManifestJson(rawJson)
            if expectedValid {
                let manifest = try XCTUnwrap(decoded.manifest, "manifest '\(name)'")
                XCTAssertNil(decoded.errorReason, "error '\(name)'")
                let reencoded = CustomSoundsCore.encodeManifestJson(manifest)
                XCTAssertEqual(
                    reencoded,
                    entry["expected_canonical_json"] as? String,
                    "canonical json '\(name)'"
                )
            } else {
                XCTAssertNil(decoded.manifest, "manifest '\(name)'")
                XCTAssertEqual(decoded.errorReason, entry["expected_error"] as? String, "error '\(name)'")
            }
        }

        let updateCases = try XCTUnwrap(root["manifest_update_cases"] as? [[String: Any]])
        for entry in updateCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let currentDict = entry["current"] as? [String: Any]
            let current = try currentDict.map(Self.parseManifest)
            let incoming = try Self.parseManifest(XCTUnwrap(entry["incoming"] as? [String: Any]))
            let nowMs = try XCTUnwrap((entry["now_ms"] as? NSNumber)?.int64Value)
            let decision = CustomSoundsCore.shouldAcceptManifestUpdate(
                current: current, incoming: incoming, nowMs: nowMs)
            XCTAssertEqual(
                decision.accepted,
                entry["expected_accepted"] as? Bool,
                "accepted '\(name)'"
            )
            XCTAssertEqual(decision.reason, entry["expected_reason"] as? String, "reason '\(name)'")
        }

        let privacyCases = try XCTUnwrap(root["push_privacy_cases"] as? [[String: Any]])
        for entry in privacyCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let keys = try XCTUnwrap(entry["outer_keys"] as? [String])
            let expectedLeaked = try XCTUnwrap(entry["expected_leaked_fields"] as? [String])
            let res = CustomSoundsCore.validateOuterPushPayload(
                outerKeys: keys,
                apsSoundField: entry["aps_sound_field"] as? String
            )
            XCTAssertEqual(
                res.isPrivacySafe,
                entry["expected_privacy_safe"] as? Bool,
                "safe '\(name)'"
            )
            XCTAssertEqual(res.leakedFields, expectedLeaked, "leaked '\(name)'")
            XCTAssertEqual(res.reason, entry["expected_reason"] as? String, "reason '\(name)'")
        }

        let filenameCases = try XCTUnwrap(root["cache_filename_cases"] as? [[String: Any]])
        for entry in filenameCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let slot = try XCTUnwrap(
                CustomSoundSlot.fromWireName(XCTUnwrap(entry["slot"] as? String)))
            let actual = CustomSoundsCore.localCacheFilename(
                slot: slot,
                entityId: try XCTUnwrap(entry["entity_id"] as? String),
                soundSha256: try XCTUnwrap(entry["sound_sha256"] as? String),
                platformExtension: try XCTUnwrap(entry["platform_ext"] as? String)
            )
            XCTAssertEqual(actual, entry["expected_filename"] as? String, "filename '\(name)'")
        }
    }

    func testAndroidNotificationChannelRotationAndGcMatchAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["android_channel_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 15)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let rawChannels = try XCTUnwrap(entry["initial_channels"] as? [[String: Any]])
            let initialChannels: [AndroidSoundChannelRecord] = try rawChannels.map { ch in
                AndroidSoundChannelRecord(
                    channelId: try XCTUnwrap(ch["channel_id"] as? String),
                    slot: try XCTUnwrap(
                        CustomSoundSlot.fromWireName(XCTUnwrap(ch["slot"] as? String))),
                    entityId: try XCTUnwrap(ch["entity_id"] as? String),
                    soundSha256: try XCTUnwrap(ch["sound_sha256"] as? String),
                    createdAtMs: try XCTUnwrap((ch["created_at_ms"] as? NSNumber)?.int64Value),
                    lastUsedAtMs: try XCTUnwrap((ch["last_used_at_ms"] as? NSNumber)?.int64Value),
                    userModifiedOsSettings: try XCTUnwrap(ch["user_modified_os_settings"] as? Bool)
                )
            }
            let rawHist = try XCTUnwrap(entry["initial_history"] as? [String: [NSNumber]])
            var initialHistory: [String: [Int64]] = [:]
            for (k, v) in rawHist {
                initialHistory[k] = v.map(\.int64Value)
            }
            let state = AndroidChannelRegistryState(
                activeChannels: initialChannels,
                rotationHistory: initialHistory
            )
            let expectedDeleted = try XCTUnwrap(entry["expected_deleted_ids"] as? [String])
            let op = try XCTUnwrap(entry["op"] as? String)

            if op == "resolve" {
                let slot = try XCTUnwrap(
                    CustomSoundSlot.fromWireName(XCTUnwrap(entry["slot"] as? String)))
                let res = CustomSoundsCore.resolveAndroidNotificationChannel(
                    state: state,
                    slot: slot,
                    entityId: try XCTUnwrap(entry["entity_id"] as? String),
                    soundSha256: try XCTUnwrap(entry["sound_sha256"] as? String),
                    nowMs: try XCTUnwrap((entry["now_ms"] as? NSNumber)?.int64Value)
                )
                XCTAssertEqual(
                    res.resolvedChannelId,
                    entry["expected_resolved_id"] as? String,
                    "resolved '\(name)'"
                )
                XCTAssertEqual(
                    res.usedFallbackDefault,
                    entry["expected_fallback"] as? Bool,
                    "fallback '\(name)'"
                )
                XCTAssertEqual(
                    res.createdChannelId,
                    entry["expected_created_id"] as? String,
                    "created '\(name)'"
                )
                XCTAssertEqual(res.deletedChannelIds, expectedDeleted, "deleted '\(name)'")
                XCTAssertEqual(
                    res.rotationsUsedInWindow,
                    (entry["expected_rotations_used"] as? NSNumber)?.intValue,
                    "rotations '\(name)'"
                )
                XCTAssertEqual(
                    res.remainingRotationBudget,
                    (entry["expected_remaining_budget"] as? NSNumber)?.intValue,
                    "budget '\(name)'"
                )
                XCTAssertEqual(res.reason, entry["expected_reason"] as? String, "reason '\(name)'")
            } else {
                let trigger = try XCTUnwrap(
                    CustomSoundGcTrigger.fromWireName(XCTUnwrap(entry["trigger"] as? String)))
                let slot = (entry["slot"] as? String).flatMap(CustomSoundSlot.fromWireName)
                let gc = CustomSoundsCore.collectGarbageChannels(
                    state: state,
                    trigger: trigger,
                    entityId: entry["entity_id"] as? String,
                    slot: slot
                )
                XCTAssertEqual(gc.deletedChannelIds, expectedDeleted, "gc deleted '\(name)'")
                XCTAssertEqual(
                    gc.updatedState.activeChannels.count,
                    (entry["expected_remaining_channels"] as? NSNumber)?.intValue,
                    "gc remaining '\(name)'"
                )
                XCTAssertEqual(
                    gc.updatedState.rotationHistory.isEmpty,
                    entry["expected_history_cleared"] as? Bool,
                    "gc history cleared '\(name)'"
                )
            }
        }
    }

    func testDspAudioNormalizerMatchesAllGoldenVectorsAndTransientSafetyInvariants() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["dsp_normalization_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 12)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let sr = try XCTUnwrap((entry["sample_rate_hz"] as? NSNumber)?.intValue)
            let durMs = try XCTUnwrap((entry["duration_ms"] as? NSNumber)?.int64Value)
            let samples = Self.synthesizeParametricWaveform(
                kind: try XCTUnwrap(entry["waveform"] as? String),
                sampleRateHz: sr,
                durationMs: durMs,
                frequencyHz: try XCTUnwrap((entry["frequency_hz"] as? NSNumber)?.doubleValue),
                amplitude: try XCTUnwrap((entry["amplitude"] as? NSNumber)?.doubleValue)
            )
            let norm = CustomSoundAudioNormalizer.normalize(
                samples: samples, sampleRateHz: sr, channels: 1)
            let expectedAccepted = try XCTUnwrap(entry["expected_accepted"] as? Bool)
            XCTAssertEqual(norm.accepted, expectedAccepted, "accepted '\(name)'")
            XCTAssertEqual(
                norm.rejectedReason,
                entry["expected_rejected_reason"] as? String,
                "rejectedReason '\(name)'"
            )
            if expectedAccepted {
                let maxPeak = try XCTUnwrap((entry["expected_max_true_peak"] as? NSNumber)?.doubleValue)
                XCTAssertLessThanOrEqual(norm.outputSamplePeakLinear, maxPeak + 1e-5, "samplePeak '\(name)'")
                XCTAssertLessThanOrEqual(norm.outputTruePeakLinear, maxPeak + 1e-5, "truePeak '\(name)'")
                XCTAssertLessThanOrEqual(
                    norm.outputTruePeakDbtp,
                    CustomSoundsPolicy.truePeakCeilingDbtp + 1e-3,
                    "dBTP '\(name)'"
                )
                XCTAssertEqual(
                    norm.peakLimited,
                    entry["expected_peak_limited"] as? Bool,
                    "peakLimited '\(name)'"
                )
                if let expectedLufs = (entry["expected_output_lufs"] as? NSNumber)?.doubleValue,
                    let tol = (entry["lufs_tolerance"] as? NSNumber)?.doubleValue
                {
                    XCTAssertEqual(norm.outputLoudnessLufs, expectedLufs, accuracy: tol, "LUFS '\(name)'")
                }
                if (entry["verify_50ms_fade_in"] as? Bool) == true {
                    Self.verifyFadeInAndDeclick(name: name, norm: norm)
                }
            }
        }
    }

    func testStereoDownmixAndEdgeBranchesCovered() {
        let sr = 24_000
        var stereo = [Float](repeating: 0.0, count: sr * 2)
        for idx in 0..<sr {
            let s = Float(0.2 * sin(2.0 * .pi * 660.0 * Double(idx) / Double(sr)))
            stereo[idx * 2] = s
            stereo[idx * 2 + 1] = s
        }
        let stereoNorm = CustomSoundAudioNormalizer.normalize(
            samples: stereo, sampleRateHz: sr, channels: 2)
        XCTAssertTrue(stereoNorm.accepted)
        XCTAssertEqual(stereoNorm.outputLoudnessLufs, -16.0, accuracy: 0.15)
        XCTAssertEqual(stereoNorm.outputSamples.count, sr)
        let monoDefault = CustomSoundAudioNormalizer.normalize(
            samples: stereoNorm.outputSamples, sampleRateHz: sr)
        XCTAssertEqual(
            monoDefault.outputLoudnessLufs,
            CustomSoundAudioNormalizer.measureLoudnessLufs(
                samples: monoDefault.outputSamples, sampleRateHz: sr),
            accuracy: 1e-4
        )
        XCTAssertEqual(
            monoDefault.outputTruePeakLinear,
            CustomSoundAudioNormalizer.measureTruePeak(samples: monoDefault.outputSamples),
            accuracy: 1e-5
        )

        let nanNorm = CustomSoundAudioNormalizer.normalize(
            samples: [Float](repeating: .nan, count: 1_000), sampleRateHz: sr, channels: 1)
        XCTAssertEqual(nanNorm.rejectedReason, "non_finite_samples")
    }

    private static func verifyFadeInAndDeclick(name: String, norm: CustomSoundNormalizedAudio) {
        let out = norm.outputSamples
        XCTAssertFalse(out.isEmpty, name)
        guard !out.isEmpty else { return }
        XCTAssertEqual(out[0], 0.0, accuracy: 1e-6, "first sample '\(name)'")
        XCTAssertEqual(out[out.count - 1], 0.0, accuracy: 1e-6, "final sample '\(name)'")
        let samples10ms = (norm.sampleRateHz * 10) / 1_000
        var maxFirst10ms = 0.0
        for idx in 0..<min(samples10ms, out.count) {
            let a = abs(Double(out[idx]))
            if a > maxFirst10ms { maxFirst10ms = a }
        }
        XCTAssertLessThanOrEqual(
            maxFirst10ms,
            norm.outputSamplePeakLinear * 0.11 + 1e-4,
            "first 10ms fade attenuation '\(name)'"
        )
    }

    private static func synthesizeParametricWaveform(
        kind: String,
        sampleRateHz: Int,
        durationMs: Int64,
        frequencyHz: Double,
        amplitude: Double
    ) -> [Float] {
        let count = Int((Int64(sampleRateHz) * durationMs) / 1_000)
        if kind == "empty" || count <= 0 { return [] }
        var out = [Float](repeating: 0.0, count: count)
        switch kind {
        case "silence":
            break
        case "sine":
            for idx in 0..<count {
                let t = Double(idx) / Double(sampleRateHz)
                out[idx] = Float(amplitude * sin(2.0 * .pi * frequencyHz * t))
            }
        case "clipped_sine":
            for idx in 0..<count {
                let t = Double(idx) / Double(sampleRateHz)
                let v = min(1.0, max(-1.0, amplitude * sin(2.0 * .pi * frequencyHz * t)))
                out[idx] = Float(v)
            }
        case "step":
            let v = Float(amplitude)
            for idx in 0..<count { out[idx] = v }
        case "cosine_burst":
            for idx in 0..<count {
                let t = Double(idx) / Double(sampleRateHz)
                out[idx] = Float(amplitude * cos(2.0 * .pi * frequencyHz * t))
            }
        case "impulse_100ms":
            let idx = min(count - 1, max(0, (sampleRateHz * 100) / 1_000))
            out[idx] = Float(amplitude)
        case "intersample_fs4_burst":
            let start = (sampleRateHz * 100) / 1_000
            let burstLen = (sampleRateHz * 10) / 1_000
            for idx in start..<min(count, start + burstLen) {
                let phase = (2.0 * .pi * frequencyHz * Double(idx) / Double(sampleRateHz)) + (.pi / 4.0)
                out[idx] = Float(amplitude * cos(phase))
            }
        default:
            XCTFail("Unknown waveform kind: \(kind)")
        }
        return out
    }
}
