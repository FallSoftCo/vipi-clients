import Foundation
import VipiCore
import XCTest

/// Verifies every canonical golden vector in `qa/protocol/mirror-avatar-vectors-v1.json`
/// (shared identically with Android `:core:test` `MirrorAvatarVectorsCoreTest`), starter pack
/// `< 40 KB` gzip size & SHA-256 byte-for-byte parity, and `r <= 104` portrait safe-zone geometry.
final class MirrorAvatarVectorTests: XCTestCase {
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
            .appendingPathComponent("mirror-avatar-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private static func commandToWireTuple(_ cmd: MirrorPathCommand) -> (String, [Double]) {
        switch cmd {
        case .moveTo(let x, let y):
            return ("M", [x, y])
        case .lineTo(let x, let y):
            return ("L", [x, y])
        case .quadTo(let x1, let y1, let x, let y):
            return ("Q", [x1, y1, x, y])
        case .cubicTo(let x1, let y1, let x2, let y2, let x, let y):
            return ("C", [x1, y1, x2, y2, x, y])
        case .close:
            return ("Z", [])
        }
    }

    private static func parseActiveClips(_ raw: [[String: Any]]) throws -> [MirrorActiveClipInstance] {
        try raw.map { m in
            MirrorActiveClipInstance(
                clipId: try XCTUnwrap(m["clip_id"] as? String),
                startTimeMs: (m["start_ms"] as? NSNumber)?.int64Value ?? 0,
                weight: (m["weight"] as? NSNumber)?.doubleValue ?? 1.0,
                layerOverride: (m["layer_override"] as? NSNumber)?.intValue,
                priorityOverride: (m["priority_override"] as? NSNumber)?.intValue,
                holdEndFrame: (m["hold_end"] as? Bool) ?? false
            )
        }
    }

    func testGoldenVectorCountConstantsAndStarterPackAuditMatch() throws {
        let root = try Self.loadVectors()
        let declaredTotal = try XCTUnwrap((root["total_vector_count"] as? NSNumber)?.intValue)
        XCTAssertGreaterThanOrEqual(declaredTotal, 80)

        let sections = [
            "path_sandbox_cases",
            "layer_graph_cases",
            "surface_mode_cases",
            "bone_kinematics_cases",
            "animation_rig_cases",
            "pack_envelope_cases",
            "compact_wire_cases",
            "hygiene_cases"
        ]
        var sum = 0
        for key in sections {
            let arr = try XCTUnwrap(root[key] as? [[String: Any]])
            sum += arr.count
        }
        XCTAssertEqual(declaredTotal, sum)

        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(MirrorPolicy.schemaVersion, (c["schema_version"] as? NSNumber)?.intValue)
        XCTAssertEqual(MirrorPolicy.packFormatId, c["pack_format_id"] as? String)
        XCTAssertEqual(MirrorPolicy.packMimeType, c["pack_mime_type"] as? String)
        XCTAssertEqual(MirrorPolicy.packFileExtension, c["pack_file_extension"] as? String)
        XCTAssertEqual(MirrorPolicy.packUti, c["pack_uti"] as? String)
        XCTAssertEqual(MirrorPolicy.viewboxSize, (c["viewbox_size"] as? NSNumber)?.doubleValue)
        XCTAssertEqual(
            MirrorPolicy.safePortraitRadius,
            (c["safe_portrait_radius"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(
            MirrorPolicy.outerMaskRadius,
            (c["outer_mask_radius"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(MirrorPolicy.minCoordinate, (c["min_coordinate"] as? NSNumber)?.doubleValue)
        XCTAssertEqual(MirrorPolicy.maxCoordinate, (c["max_coordinate"] as? NSNumber)?.doubleValue)
        XCTAssertEqual(MirrorPolicy.maxPartBytes, (c["max_part_bytes"] as? NSNumber)?.intValue)
        XCTAssertEqual(MirrorPolicy.maxPathsPerPart, (c["max_paths_per_part"] as? NSNumber)?.intValue)
        XCTAssertEqual(
            MirrorPolicy.maxCommandsPerPart,
            (c["max_commands_per_part"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(MirrorPolicy.maxBoneDepth, (c["max_bone_depth"] as? NSNumber)?.intValue)
        XCTAssertEqual(MirrorPolicy.maxPartsPerPack, (c["max_parts_per_pack"] as? NSNumber)?.intValue)
        XCTAssertEqual(MirrorPolicy.maxPackBytes, (c["max_pack_bytes"] as? NSNumber)?.intValue)
        XCTAssertEqual(
            MirrorPolicy.maxStarterPackGzipBytes,
            (c["max_starter_pack_gzip_bytes"] as? NSNumber)?.intValue
        )

        let rawSlotZ = try XCTUnwrap(c["canonical_slot_z"] as? [String: NSNumber])
        let expSlotZ = rawSlotZ.mapValues(\.intValue)
        XCTAssertEqual(MirrorPolicy.canonicalSlotZ, expSlotZ)
        XCTAssertEqual(
            MirrorPolicy.canonicalTintRoles,
            Set(try XCTUnwrap(c["canonical_tint_roles"] as? [String]))
        )
        XCTAssertEqual(
            MirrorPolicy.localOnlyVaultKinds,
            Set(try XCTUnwrap(c["local_only_vault_kinds"] as? [String]))
        )
        XCTAssertEqual(
            MirrorPolicy.localOnlyVaultKeys,
            try XCTUnwrap(c["local_only_vault_keys"] as? [String])
        )

        let audit = try XCTUnwrap(root["starter_catalog_audit"] as? [String: Any])
        let catalog = MirrorStarterAnimalPack.catalog
        XCTAssertEqual(
            catalog.species.keys.sorted(),
            try XCTUnwrap(audit["species_ids"] as? [String])
        )
        let reqParts =
            try XCTUnwrap(audit["required_headwear_ids"] as? [String])
            + XCTUnwrap(audit["required_outfit_ids"] as? [String])
            + XCTUnwrap(audit["required_prop_ids"] as? [String])
        for req in reqParts {
            XCTAssertNotNil(catalog.parts[req], "Missing starter part \(req)")
        }
        for reqClip in try XCTUnwrap(audit["required_clip_ids"] as? [String]) {
            XCTAssertNotNil(catalog.clips[reqClip], "Missing starter clip \(reqClip)")
        }
        XCTAssertEqual(catalog.parts.count, (audit["part_count"] as? NSNumber)?.intValue)
        XCTAssertEqual(catalog.clips.count, (audit["clip_count"] as? NSNumber)?.intValue)
        XCTAssertEqual(catalog.skeleton.count, (audit["bone_count"] as? NSNumber)?.intValue)

        let canonicalJson = MirrorStarterAnimalPack.exportCanonicalJson()
        XCTAssertEqual(
            MirrorPackCodec.sha256Hex(canonicalJson),
            audit["canonical_json_sha256"] as? String
        )
        let gzipSize = MirrorStarterAnimalPack.gzippedByteSize()
        XCTAssertGreaterThan(gzipSize, 500)
        XCTAssertLessThan(gzipSize, MirrorPolicy.maxStarterPackGzipBytes)
    }

    func testStarterPackEveryVectorCoordinateStaysInsideSafePortraitZone() {
        let catalog = MirrorStarterAnimalPack.catalog
        for part in catalog.parts.values {
            let sandbox = MirrorPathSandbox.validatePart(part)
            XCTAssertTrue(sandbox.valid, "Part \(part.partId) failed sandbox")
            for cmdList in sandbox.parsedPaths {
                for cmd in cmdList {
                    let pt: MirrorPoint?
                    switch cmd {
                    case .moveTo(let x, let y), .lineTo(let x, let y):
                        pt = MirrorPoint(x: x, y: y)
                    case .quadTo(_, _, let x, let y), .cubicTo(_, _, _, _, let x, let y):
                        pt = MirrorPoint(x: x, y: y)
                    case .close:
                        pt = nil
                    }
                    if let pt {
                        XCTAssertLessThanOrEqual(
                            pt.distanceFromOpticalCenter,
                            MirrorPolicy.safePortraitRadius + 1e-6,
                            "Part \(part.partId) endpoint (\(pt.x), \(pt.y)) exceeds r<=104"
                        )
                    }
                }
            }
        }
    }

    func testPathSandboxVectorsMatchAllCases() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["path_sandbox_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 15)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let maxCmds =
                (entry["max_commands"] as? NSNumber)?.intValue ?? MirrorPolicy.maxCommandsPerPart
            let res = MirrorPathSandbox.parsePathData(
                try XCTUnwrap(entry["d"] as? String),
                maxCommands: maxCmds
            )
            let expectedValid = try XCTUnwrap(entry["expected_valid"] as? Bool)
            XCTAssertEqual(res.valid, expectedValid, "valid '\(name)'")
            XCTAssertEqual(res.errorReason, entry["expected_error"] as? String, "error '\(name)'")
            if expectedValid {
                XCTAssertEqual(
                    res.commands.count,
                    (entry["expected_command_count"] as? NSNumber)?.intValue,
                    "cmdCount '\(name)'"
                )
                let expCmds = try XCTUnwrap(entry["expected_commands"] as? [[String: Any]])
                XCTAssertEqual(res.commands.count, expCmds.count)
                for idx in expCmds.indices {
                    let expObj = expCmds[idx]
                    let (actOp, actArgs) = Self.commandToWireTuple(res.commands[idx])
                    XCTAssertEqual(actOp, expObj["op"] as? String, "op[\(idx)] '\(name)'")
                    let expArgs = try XCTUnwrap(expObj["args"] as? [NSNumber]).map(\.doubleValue)
                    XCTAssertEqual(actArgs.count, expArgs.count)
                    for j in expArgs.indices {
                        XCTAssertEqual(
                            actArgs[j],
                            expArgs[j],
                            accuracy: 1e-6,
                            "arg[\(idx)][\(j)] '\(name)'"
                        )
                    }
                }
            }
        }
    }

    func testLayerGraphExtensibilityClipMasksAndTintResolutionMatchAllVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["layer_graph_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 12)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let idRes = MirrorPackCodec.decodeIdentityJson(
                try XCTUnwrap(entry["identity_json"] as? String)
            )
            let identity = try XCTUnwrap(idRes.identity, "identity '\(name)'")
            let appearance = try XCTUnwrap(
                MirrorAppearance.fromWireName(XCTUnwrap(entry["appearance"] as? String))
            )
            var catalog = MirrorStarterAnimalPack.catalog
            if let packJson = entry["custom_parts_pack_json"] as? String {
                let packRes = MirrorPackCodec.validateAndDecodePackJson(packJson)
                XCTAssertTrue(packRes.valid, "pack '\(name)': \(packRes.errorReason ?? "")")
                let env = try XCTUnwrap(packRes.envelope)
                catalog = catalog.mergingPack(env)
            }
            let clips = try Self.parseActiveClips(
                XCTUnwrap(entry["active_clips"] as? [[String: Any]])
            )
            let scene = MirrorLayerGraph.compileScene(
                identity: identity,
                catalog: catalog,
                appearance: appearance,
                activeClips: clips,
                timeMs: try XCTUnwrap((entry["time_ms"] as? NSNumber)?.int64Value),
                reduceMotion: try XCTUnwrap(entry["reduce_motion"] as? Bool)
            )
            let expectedValid = try XCTUnwrap(entry["expected_valid"] as? Bool)
            XCTAssertEqual(scene.valid, expectedValid, "valid '\(name)'")
            XCTAssertEqual(scene.errorReason, entry["expected_error"] as? String, "error '\(name)'")
            if !expectedValid { continue }

            XCTAssertEqual(
                scene.layers.map(\.slot),
                try XCTUnwrap(entry["expected_layer_slots"] as? [String]),
                "slots '\(name)'"
            )
            XCTAssertEqual(
                scene.layers.map(\.partId),
                try XCTUnwrap(entry["expected_layer_part_ids"] as? [String]),
                "parts '\(name)'"
            )
            XCTAssertEqual(
                scene.layers.map(\.effectiveZ),
                try XCTUnwrap(entry["expected_layer_zs"] as? [NSNumber]).map(\.intValue),
                "zs '\(name)'"
            )
            XCTAssertEqual(
                scene.activeClipMaskIds,
                try XCTUnwrap(entry["expected_active_clip_masks"] as? [String]),
                "masks '\(name)'"
            )
            XCTAssertEqual(
                scene.degradedSlots,
                try XCTUnwrap(entry["expected_degraded_slots"] as? [String]),
                "degraded '\(name)'"
            )
            XCTAssertEqual(
                scene.usedFallbackSlots,
                try XCTUnwrap(entry["expected_fallback_slots"] as? [String: String]),
                "fallbacks '\(name)'"
            )

            let expClipped = try XCTUnwrap(entry["expected_clipped_slots"] as? [String: [String]])
            for (slot, maskIds) in expClipped {
                let layer = try XCTUnwrap(scene.layers.first { $0.slot == slot })
                XCTAssertEqual(layer.appliedClipMasks.map(\.maskId), maskIds, "clipped '\(name)'")
            }
            let expFills = try XCTUnwrap(entry["expected_sample_fills"] as? [String: String])
            for (slot, hex) in expFills {
                let layer = try XCTUnwrap(scene.layers.first { $0.slot == slot })
                XCTAssertEqual(layer.primitives.first?.fillHex, hex, "fill[\(slot)] '\(name)'")
            }
        }
    }

    func testSurfaceIdentityModePresentationMatchesAllVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["surface_mode_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 10)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let hasId = try XCTUnwrap(entry["has_identity"] as? Bool)
            let identity: MirrorIdentityDescriptor?
            if hasId {
                let mode = try XCTUnwrap(
                    MirrorIdentityMode.fromWireName(XCTUnwrap(entry["mode"] as? String))
                )
                identity = MirrorIdentityDescriptor(revision: 1, mode: mode, speciesId: "red_fox")
            } else {
                identity = nil
            }
            let surface = try XCTUnwrap(
                MirrorRenderSurface.fromWireName(XCTUnwrap(entry["surface"] as? String))
            )
            let actual = MirrorLayerGraph.resolveSurfacePresentation(
                identity: identity,
                surface: surface,
                hasProfilePhoto: try XCTUnwrap(entry["has_profile_photo"] as? Bool)
            )
            XCTAssertEqual(
                actual.rawValue,
                entry["expected_presentation"] as? String,
                "surface '\(name)'"
            )
        }
    }

    func testBoneKinematicsAndCycleRejectionMatchAllVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["bone_kinematics_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 10)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let rawBones = try XCTUnwrap(entry["custom_bones"] as? [[String: Any]])
            let customBones: [MirrorBoneDefinition] = try rawBones.map { m in
                let piv = try XCTUnwrap(m["pivot"] as? [NSNumber])
                return MirrorBoneDefinition(
                    boneId: try XCTUnwrap(m["boneId"] as? String),
                    parentBoneId: m["parentBoneId"] as? String,
                    pivot: MirrorPoint(x: piv[0].doubleValue, y: piv[1].doubleValue)
                )
            }
            var catalog = MirrorStarterAnimalPack.catalog
            if let cm = entry["custom_clip"] as? [String: Any] {
                let rawKfs = try XCTUnwrap(cm["keyframes"] as? [[String: Any]])
                let kfs: [MirrorKeyframe] = try rawKfs.map { km in
                    MirrorKeyframe(
                        timeMs: try XCTUnwrap((km["t"] as? NSNumber)?.int64Value),
                        value: try XCTUnwrap((km["v"] as? NSNumber)?.doubleValue),
                        easing: try XCTUnwrap(
                            MirrorEasing.fromWireName(XCTUnwrap(km["e"] as? String))
                        )
                    )
                }
                let clipId = try XCTUnwrap(cm["clipId"] as? String)
                let clip = MirrorAnimationClip(
                    clipId: clipId,
                    layer: 1,
                    blendMode: .override,
                    playbackMode: .loop,
                    durationMs: try XCTUnwrap((cm["durationMs"] as? NSNumber)?.int64Value),
                    boneTracks: [
                        MirrorBoneTrack(
                            boneId: try XCTUnwrap(cm["boneId"] as? String),
                            property: try XCTUnwrap(
                                MirrorAnimProperty.fromWireName(XCTUnwrap(cm["property"] as? String))
                            ),
                            keyframes: kfs
                        )
                    ]
                )
                var nextClips = catalog.clips
                nextClips[clipId] = clip
                catalog = MirrorCatalog(
                    species: catalog.species,
                    parts: catalog.parts,
                    clips: nextClips,
                    skeleton: catalog.skeleton,
                    clipMasks: catalog.clipMasks
                )
            }
            let identity = MirrorIdentityDescriptor(revision: 1, speciesId: "red_fox")
            let res = MirrorAnimationRig.evaluateRig(
                identity: identity,
                catalog: catalog,
                customBones: customBones,
                activeClips: try Self.parseActiveClips(
                    XCTUnwrap(entry["active_clips"] as? [[String: Any]])
                ),
                timeMs: try XCTUnwrap((entry["time_ms"] as? NSNumber)?.int64Value),
                reduceMotion: false
            )
            let expectedValid = try XCTUnwrap(entry["expected_valid"] as? Bool)
            XCTAssertEqual(res.valid, expectedValid, "valid '\(name)'")
            XCTAssertEqual(res.errorReason, entry["expected_error"] as? String, "error '\(name)'")
            if !expectedValid { continue }

            let bone = try XCTUnwrap(res.bones[XCTUnwrap(entry["target_bone_id"] as? String)])
            XCTAssertEqual(bone.depth, (entry["expected_depth"] as? NSNumber)?.intValue, "depth '\(name)'")
            XCTAssertEqual(
                bone.worldOpacity,
                try XCTUnwrap((entry["expected_world_opacity"] as? NSNumber)?.doubleValue),
                accuracy: 1e-6,
                "opacity '\(name)'"
            )
            let expMat = try XCTUnwrap(entry["expected_matrix"] as? [NSNumber]).map(\.doubleValue)
            let wt = bone.worldTransform
            let actMat = [wt.a, wt.b, wt.c, wt.d, wt.tx, wt.ty]
            for i in 0..<6 {
                XCTAssertEqual(actMat[i], expMat[i], accuracy: 1e-6, "mat[\(i)] '\(name)'")
            }
            let probe = try XCTUnwrap(entry["probe_point"] as? [NSNumber])
            let transformed = wt.transformPoint(
                MirrorPoint(x: probe[0].doubleValue, y: probe[1].doubleValue)
            )
            let expPt = try XCTUnwrap(entry["expected_transformed_point"] as? [NSNumber])
            XCTAssertEqual(transformed.x, expPt[0].doubleValue, accuracy: 1e-6, "pt.x '\(name)'")
            XCTAssertEqual(transformed.y, expPt[1].doubleValue, accuracy: 1e-6, "pt.y '\(name)'")
        }
    }

    func testAnimationRigMultiLayerBlendingPhaseOffsetsAndReduceMotionMatchAllVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["animation_rig_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 14)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let identity = MirrorIdentityDescriptor(
                revision: 1,
                speciesId: try XCTUnwrap(entry["species_id"] as? String),
                phaseSeed: entry["phase_seed"] as? String
            )
            var catalog = MirrorStarterAnimalPack.catalog
            if (entry["extra_ping_pong_clip"] as? Bool) == true {
                let pp = MirrorAnimationClip(
                    clipId: "ping_pong_test",
                    layer: 1,
                    blendMode: .override,
                    playbackMode: .pingPong,
                    durationMs: 1_000,
                    staticHeroMs: 500,
                    boneTracks: [
                        MirrorBoneTrack(
                            boneId: "head",
                            property: .tx,
                            keyframes: [
                                MirrorKeyframe(timeMs: 0, value: 0.0),
                                MirrorKeyframe(timeMs: 1_000, value: 20.0, easing: .linear)
                            ]
                        )
                    ]
                )
                var nextClips = catalog.clips
                nextClips[pp.clipId] = pp
                catalog = MirrorCatalog(
                    species: catalog.species,
                    parts: catalog.parts,
                    clips: nextClips,
                    skeleton: catalog.skeleton,
                    clipMasks: catalog.clipMasks
                )
            }
            let rig = MirrorAnimationRig.evaluateRig(
                identity: identity,
                catalog: catalog,
                activeClips: try Self.parseActiveClips(
                    XCTUnwrap(entry["active_clips"] as? [[String: Any]])
                ),
                timeMs: try XCTUnwrap((entry["time_ms"] as? NSNumber)?.int64Value),
                reduceMotion: try XCTUnwrap(entry["reduce_motion"] as? Bool)
            )
            XCTAssertTrue(rig.valid, "rig '\(name)'")
            let rawOffsets = try XCTUnwrap(entry["expected_phase_offsets"] as? [String: NSNumber])
            XCTAssertEqual(rig.phaseOffsetsByClip, rawOffsets.mapValues(\.int64Value), "offsets '\(name)'")
            XCTAssertEqual(
                rig.slotPartOverrides,
                try XCTUnwrap(entry["expected_slot_overrides"] as? [String: String]),
                "overrides '\(name)'"
            )
            let bone = try XCTUnwrap(resBone(rig: rig, id: entry["probe_bone_id"] as? String))
            XCTAssertEqual(
                bone.localTx,
                try XCTUnwrap((entry["expected_local_tx"] as? NSNumber)?.doubleValue),
                accuracy: 1e-6,
                "tx '\(name)'"
            )
            XCTAssertEqual(
                bone.localTy,
                try XCTUnwrap((entry["expected_local_ty"] as? NSNumber)?.doubleValue),
                accuracy: 1e-6,
                "ty '\(name)'"
            )
            XCTAssertEqual(
                bone.localRotationDeg,
                try XCTUnwrap((entry["expected_local_rot"] as? NSNumber)?.doubleValue),
                accuracy: 1e-6,
                "rot '\(name)'"
            )
            let expMat = try XCTUnwrap(entry["expected_world_matrix"] as? [NSNumber]).map(\.doubleValue)
            let wt = bone.worldTransform
            let actMat = [wt.a, wt.b, wt.c, wt.d, wt.tx, wt.ty]
            for i in 0..<6 {
                XCTAssertEqual(actMat[i], expMat[i], accuracy: 1e-6, "worldMat[\(i)] '\(name)'")
            }
        }
    }

    private func resBone(rig: MirrorRigEvaluationResult, id: String?) -> MirrorEvaluatedBone? {
        guard let id else { return nil }
        return rig.bones[id]
    }

    func testPackEnvelopeSha256AndTamperRejectionMatchAllVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["pack_envelope_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 10)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let res = MirrorPackCodec.validateAndDecodePackJson(
                try XCTUnwrap(entry["pack_json"] as? String),
                isTrustedSender: try XCTUnwrap(entry["is_trusted_sender"] as? Bool)
            )
            let expectedValid = try XCTUnwrap(entry["expected_valid"] as? Bool)
            XCTAssertEqual(res.valid, expectedValid, "valid '\(name)'")
            XCTAssertEqual(res.errorReason, entry["expected_error"] as? String, "error '\(name)'")
            if expectedValid {
                let env = try XCTUnwrap(res.envelope)
                XCTAssertEqual(env.packId, entry["expected_pack_id"] as? String, "packId '\(name)'")
                XCTAssertEqual(env.kind.rawValue, entry["expected_kind"] as? String, "kind '\(name)'")
                XCTAssertEqual(
                    env.parts.count,
                    (entry["expected_part_count"] as? NSNumber)?.intValue,
                    "parts '\(name)'"
                )
                XCTAssertEqual(
                    res.deduplicatedPartIds,
                    try XCTUnwrap(entry["expected_deduplicated_ids"] as? [String]),
                    "dedup '\(name)'"
                )
            }
        }
    }

    func testCompactWireIdentityRevisionAndRigDeltaMatchAllVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["compact_wire_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 10)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let kind = try XCTUnwrap(entry["kind"] as? String)
            switch kind {
            case "identity_roundtrip":
                let res = MirrorPackCodec.decodeIdentityJson(
                    try XCTUnwrap(entry["raw_json"] as? String)
                )
                let expectedValid = try XCTUnwrap(entry["expected_valid"] as? Bool)
                XCTAssertEqual(res.identity != nil, expectedValid, "valid '\(name)'")
                XCTAssertEqual(res.errorReason, entry["expected_error"] as? String, "error '\(name)'")
                if expectedValid, let identity = res.identity {
                    let encoded = MirrorPackCodec.encodeIdentityJson(identity)
                    XCTAssertEqual(
                        encoded,
                        entry["expected_canonical_json"] as? String,
                        "canonical '\(name)'"
                    )
                    XCTAssertLessThanOrEqual(
                        encoded.utf8.count,
                        try XCTUnwrap((entry["expected_max_bytes"] as? NSNumber)?.intValue)
                    )
                }
            case "identity_revision":
                let current = (entry["current_revision"] as? NSNumber).map {
                    MirrorIdentityDescriptor(revision: $0.int64Value, speciesId: "red_fox")
                }
                let incoming = MirrorIdentityDescriptor(
                    version: (entry["incoming_version"] as? NSNumber)?.intValue ?? 1,
                    revision: try XCTUnwrap((entry["incoming_revision"] as? NSNumber)?.int64Value),
                    speciesId: "red_fox"
                )
                let dec = MirrorPackCodec.shouldAcceptIdentityUpdate(
                    current: current,
                    incoming: incoming
                )
                XCTAssertEqual(
                    dec.accepted,
                    entry["expected_update_accepted"] as? Bool,
                    "accepted '\(name)'"
                )
                XCTAssertEqual(
                    dec.reason,
                    entry["expected_update_reason"] as? String,
                    "reason '\(name)'"
                )
            case "rig_delta":
                let res = MirrorPackCodec.decodeRigDeltaJson(
                    try XCTUnwrap(entry["raw_json"] as? String)
                )
                let expectedValid = try XCTUnwrap(entry["expected_valid"] as? Bool)
                XCTAssertEqual(res.delta != nil, expectedValid, "valid '\(name)'")
                XCTAssertEqual(res.errorReason, entry["expected_error"] as? String, "error '\(name)'")
                if expectedValid, let delta = res.delta {
                    let encoded = MirrorPackCodec.encodeRigDeltaJson(delta)
                    XCTAssertEqual(
                        encoded,
                        entry["expected_canonical_json"] as? String,
                        "canonical '\(name)'"
                    )
                    XCTAssertLessThanOrEqual(
                        encoded.utf8.count,
                        try XCTUnwrap((entry["expected_max_bytes"] as? NSNumber)?.intValue)
                    )
                }
            default:
                XCTFail("Unknown wire case kind \(kind)")
            }
        }
    }

    func testAccountDeletionAndPeerErasureHygieneMatchAllVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["hygiene_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 5)
        let seededState = MirrorLocalVaultState(
            activeIdentity: MirrorIdentityDescriptor(revision: 7, speciesId: "red_fox"),
            peerIdentities: [
                "peer-maya": MirrorIdentityDescriptor(revision: 3, speciesId: "calico_cat"),
                "peer-sam": MirrorIdentityDescriptor(revision: 5, speciesId: "moon_bear")
            ],
            customPartsById: [:],
            installedPackIds: ["vpack1:maya_gift", "vpack1:sam_gift", "vpack1:community"],
            giftSenderByPackId: [
                "vpack1:maya_gift": "peer-maya",
                "vpack1:sam_gift": "peer-sam"
            ]
        )
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let trigger = try XCTUnwrap(
                MirrorErasureTrigger.fromWireName(XCTUnwrap(entry["trigger"] as? String))
            )
            let res = MirrorPackCodec.eraseLocalMirrorState(
                state: seededState,
                trigger: trigger,
                peerId: entry["peer_id"] as? String
            )
            XCTAssertEqual(
                res.wipedVaultKinds,
                try XCTUnwrap(entry["expected_wiped_kinds"] as? [String]),
                "kinds '\(name)'"
            )
            XCTAssertEqual(
                res.wipedVaultKeys,
                try XCTUnwrap(entry["expected_wiped_keys"] as? [String]),
                "keys '\(name)'"
            )
            XCTAssertEqual(
                res.remainingState.activeIdentity == nil,
                entry["expected_active_identity_nil"] as? Bool,
                "activeNil '\(name)'"
            )
            XCTAssertEqual(
                res.remainingState.peerIdentities.keys.sorted(),
                try XCTUnwrap(entry["expected_remaining_peer_ids"] as? [String]),
                "peers '\(name)'"
            )
            XCTAssertEqual(
                res.remainingState.installedPackIds.sorted(),
                try XCTUnwrap(entry["expected_remaining_pack_ids"] as? [String]),
                "packs '\(name)'"
            )
        }
    }

    func testV2GradientsShadowsTemperatureShiftAndPackRoundTripAreStrictlyEnforced() throws {
        let cat = MirrorStarterAnimalPack.catalog
        let foxScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1,
                speciesId: "red_fox",
                parts: ["headwear": "beret"]
            ),
            catalog: cat,
            appearance: .light
        )
        XCTAssertTrue(foxScene.valid)

        let bgGrad = try XCTUnwrap(foxScene.layers.first { $0.slot == "bg_shape" }?.primitives.first?.fillGradient)
        XCTAssertEqual(bgGrad.kind, .radial)
        XCTAssertEqual(bgGrad.stops.map(\.hex), ["#FBDCC0", "#FAD2AF", "#EAC3A4"])

        let headPrim = try XCTUnwrap(foxScene.layers.first { $0.slot == "head" }?.primitives.first)
        XCTAssertEqual(headPrim.fillGradient?.kind, .linear)
        XCTAssertEqual(headPrim.fillGradient?.stops.map(\.hex), ["#E18C67", "#D86E42", "#C0633E"])
        XCTAssertEqual(headPrim.shadow?.hex, "#3B242D")
        XCTAssertEqual(headPrim.shadow?.blur ?? -1.0, 6.0, accuracy: 1e-6)

        let beretPrim = try XCTUnwrap(foxScene.layers.first { $0.slot == "headwear" }?.primitives.first)
        XCTAssertEqual(beretPrim.fillGradient?.stops.map(\.hex), ["#AF7E89", "#8A455A", "#783D50"])
        XCTAssertEqual(beretPrim.shadow?.blur ?? -1.0, 5.5, accuracy: 1e-6)

        let walkScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1,
                speciesId: "red_fox",
                parts: ["bg_shape": MirrorPolicy.removedPartSentinel],
                phaseSeed: "horizon-maya"
            ),
            catalog: cat,
            activeClips: [MirrorActiveClipInstance(clipId: "walking_stroll")],
            timeMs: 275
        )
        XCTAssertTrue(walkScene.valid)
        XCTAssertFalse(walkScene.layers.contains { $0.slot == "bg_shape" })
        XCTAssertGreaterThan(walkScene.rig.phaseOffsetsByClip["walking_stroll"] ?? 0, 0)

        let validGrad = MirrorGradientSpec(
            kind: .linear,
            x0: 0.0,
            y0: 0.0,
            x1: 100.0,
            y1: 100.0,
            stops: [
                MirrorGradientStop(offset: 0.0, colorRef: "fur_primary:+0.20"),
                MirrorGradientStop(offset: 1.0, colorRef: "fur_primary:-0.20")
            ]
        )
        let validSh = MirrorShadowSpec(dx: 0.0, dy: 4.0, blur: 6.0, colorRef: "line_ink", opacity: 0.22)
        let draft = MirrorPartDefinition(
            partId: "vp1:pending",
            name: "Grad Test",
            slot: "headwear",
            paths: [MirrorVectorPrimitive(d: "M 10 10 L 40 40", fillGradient: validGrad, shadow: validSh)]
        )
        let signedPart = MirrorPartDefinition(
            partId: MirrorPackCodec.computeContentAddressedPartId(draft),
            name: draft.name,
            slot: draft.slot,
            paths: draft.paths
        )
        XCTAssertTrue(MirrorPathSandbox.validatePart(signedPart).valid)
        let unsignedPack = MirrorAvatarPackEnvelope(
            packId: "vpack1:pending",
            kind: .singlePartGift,
            title: "Shaded Gift",
            createdAtMs: 1_766_000_000_000,
            parts: [signedPart]
        )
        let signedPack = MirrorAvatarPackEnvelope(
            packId: MirrorPackCodec.computeContentAddressedPackId(unsignedPack),
            kind: unsignedPack.kind,
            title: unsignedPack.title,
            createdAtMs: unsignedPack.createdAtMs,
            parts: unsignedPack.parts
        )
        let encoded = MirrorPackCodec.encodePackJson(signedPack)
        let decoded = MirrorPackCodec.validateAndDecodePackJson(encoded)
        XCTAssertTrue(decoded.valid, decoded.errorReason ?? "")
        XCTAssertEqual(decoded.envelope?.parts.first?.paths.first?.fillGradient, validGrad)
        XCTAssertEqual(decoded.envelope?.parts.first?.paths.first?.shadow, validSh)
        XCTAssertEqual(
            MirrorPackCodec.validateAndDecodePackJson(encoded.replacingOccurrences(of: "\"b\":6", with: "\"b\":7")).errorReason,
            "part_sha256_mismatch"
        )
    }
}
