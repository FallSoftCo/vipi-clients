import Foundation
import XCTest

@testable import VipiCore

/// Verifies Mirror v3 full-body per-species-fitted pack integrity, SHA-256 pinning, gzip size
/// budget (`<= 80 KiB`), `speciesFits` resolution & missing-override fallback, per-species
/// `bonePivots` FK, full-body animations, and `portrait` vs `fullBody` framing against shared
/// golden fixture `qa/protocol/mirror/mirror-v3-fullbody-vectors.json`.
final class MirrorV3FullBodyTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let thisFile = URL(fileURLWithPath: #filePath)
        let repoRoot =
            thisFile
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let url = repoRoot.appendingPathComponent("qa/protocol/mirror/mirror-v3-fullbody-vectors.json")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testCorePackV3AuditIntegrityAndTamperRejection() throws {
        let vectors = try loadVectors()
        let audit = try XCTUnwrap(vectors["pack_audit"] as? [String: Any])
        let cat = MirrorV3CatalogCodec.corePackV3

        XCTAssertEqual(cat.species.count, audit["species_count"] as? Int)
        XCTAssertEqual(cat.species.keys.sorted(), audit["species_ids"] as? [String])
        XCTAssertEqual(cat.parts.count, audit["part_count"] as? Int)
        XCTAssertEqual(cat.clips.count, audit["clip_count"] as? Int)
        XCTAssertEqual(cat.skeleton.count, audit["bone_count"] as? Int)
        let gzBytes = try XCTUnwrap(audit["gzip_bytes"] as? Int)
        let maxGz = try XCTUnwrap(audit["max_gzip_bytes"] as? Int)
        XCTAssertLessThanOrEqual(gzBytes, maxGz)
        XCTAssertEqual(MirrorPolicy.corePackV3Sha256, audit["canonical_json_sha256"] as? String)

        // Tamper / wrong SHA-256 must fail closed!
        let url = try XCTUnwrap(
            Bundle.module.url(forResource: "core-pack-v3.json", withExtension: "gz")
                ?? Bundle.module.url(forResource: "core-pack-v3", withExtension: "json.gz")
        )
        let gzData = try Data(contentsOf: url)
        XCTAssertLessThanOrEqual(gzData.count, MirrorPolicy.maxStarterV3GzipBytes)
        let jsonData = try XCTUnwrap(MirrorV3CatalogCodec.gunzip(gzData))
        let jsonText = try XCTUnwrap(String(data: jsonData, encoding: .utf8))
        XCTAssertNotNil(
            MirrorV3CatalogCodec.decodeCatalogJson(
                jsonText, expectedSha256: MirrorPolicy.corePackV3Sha256))
        XCTAssertNil(
            MirrorV3CatalogCodec.decodeCatalogJson(
                jsonText, expectedSha256: String(repeating: "0", count: 64)))
        XCTAssertNil(
            MirrorV3CatalogCodec.decodeCatalogJson(
                jsonText.replacingOccurrences(of: "\"red_fox\"", with: "\"tampered_fox\""),
                expectedSha256: MirrorPolicy.corePackV3Sha256
            )
        )
    }

    func testAllFullBodySpeciesGoldenAnimationVectors() throws {
        let vectors = try loadVectors()
        let cat = MirrorV3CatalogCodec.corePackV3
        let cases = try XCTUnwrap(vectors["animation_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 10)

        for c in cases {
            let name = try XCTUnwrap(c["name"] as? String)
            let sid = try XCTUnwrap(c["species_id"] as? String)
            let cid = try XCTUnwrap(c["clip_id"] as? String)
            let tMs = Int64((c["time_ms"] as? NSNumber)?.int64Value ?? 0)
            let scene = MirrorLayerGraph.compileScene(
                identity: MirrorIdentityDescriptor(revision: 1, speciesId: sid),
                catalog: cat,
                activeClips: [MirrorActiveClipInstance(clipId: cid)],
                timeMs: tMs,
                reduceMotion: false,
                framing: .fullBody
            )
            XCTAssertTrue(scene.valid, "\(name): \(scene.errorReason ?? "")")
            XCTAssertEqual(scene.framing, .fullBody, name)
            XCTAssertEqual(scene.viewBoxWidth, 256.0, name)
            XCTAssertEqual(scene.viewBoxHeight, 340.0, name)

            let expectedBones = try XCTUnwrap(c["expected_bones"] as? [String: [NSNumber]])
            for (bid, nums) in expectedBones {
                let bone = try XCTUnwrap(scene.rig.bones[bid], "Missing bone \(bid) in \(name)")
                let wt = bone.worldTransform
                let act = [wt.a, wt.b, wt.c, wt.d, wt.tx, wt.ty]
                for i in 0..<6 {
                    XCTAssertEqual(act[i], nums[i].doubleValue, accuracy: 1e-4, "\(name) \(bid)[\(i)]")
                }
            }
            let expOverrides = try XCTUnwrap(c["expected_slot_overrides"] as? [String: String])
            XCTAssertEqual(scene.rig.slotPartOverrides, expOverrides, name)
        }
    }

    func testSpeciesFitsHiddenSlotsAndPortraitFramingMatchVectors() throws {
        let vectors = try loadVectors()
        let cat = MirrorV3CatalogCodec.corePackV3
        let fullWardrobe: [String: String] = [
            "headwear": "beanie_knit",
            "glasses": "glasses_round",
            "scarf": "scarf_knit",
            "outfit_base": "hoodie_cozy",
            "outfit_outer": "trench_editorial",
            "bottoms": "jeans_cuffed",
            "shoes": "sneakers_canvas",
            "prop_hand": "coffee_cup"
        ]
        let fitCases = try XCTUnwrap(vectors["species_fit_cases"] as? [[String: Any]])
        for c in fitCases {
            let name = try XCTUnwrap(c["name"] as? String)
            let sid = try XCTUnwrap(c["species_id"] as? String)
            let scene = MirrorLayerGraph.compileScene(
                identity: MirrorIdentityDescriptor(revision: 1, speciesId: sid, parts: fullWardrobe),
                catalog: cat,
                framing: .fullBody
            )
            XCTAssertTrue(scene.valid, "\(name): \(scene.errorReason ?? "")")
            XCTAssertEqual(
                scene.appliedSpeciesFitSlots.keys.sorted(), c["expected_fit_slots"] as? [String], name)
            for hs in (c["expected_hidden_slots"] as? [String]) ?? [] {
                XCTAssertFalse(scene.layers.contains { $0.slot == hs }, "hidden \(hs) in \(name)")
            }
            XCTAssertEqual(scene.layers.count, c["expected_layer_count"] as? Int, name)
            XCTAssertEqual(
                try XCTUnwrap(scene.portraitCrop).centerY,
                (c["expected_portrait_crop_y"] as? NSNumber)?.doubleValue ?? 0,
                accuracy: 1e-6,
                name
            )
            XCTAssertEqual(
                try XCTUnwrap(scene.portraitCrop).size,
                (c["expected_portrait_crop_size"] as? NSNumber)?.doubleValue ?? 0,
                accuracy: 1e-6,
                name
            )
        }

        // Portrait framing must resolve 256x256 and preserve portraitCrop!
        let portrait = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(revision: 1, speciesId: "red_fox"),
            catalog: cat,
            framing: .portrait
        )
        XCTAssertTrue(portrait.valid)
        XCTAssertEqual(portrait.framing, .portrait)
        XCTAssertEqual(portrait.viewBoxWidth, 256.0)
        XCTAssertEqual(portrait.viewBoxHeight, 256.0)
        XCTAssertNotNil(portrait.portraitCrop)

        // Missing speciesFit override falls back cleanly to part.paths!
        let sharedHat = MirrorPartDefinition(
            partId: "test_shared_hat",
            name: "Shared Hat",
            slot: "headwear",
            boneId: "headwear",
            paths: [MirrorVectorPrimitive(d: "M 100 60 L 156 60 L 128 30 Z", fillRole: "accent_primary")],
            speciesFits: [
                "grizzly_bear": MirrorSpeciesFit(
                    paths: [
                        MirrorVectorPrimitive(d: "M 92 60 L 164 60 L 128 24 Z", fillRole: "accent_secondary")
                    ]
                )
            ]
        )
        var nextParts = cat.parts
        nextParts[sharedHat.partId] = sharedHat
        let extCat = MirrorCatalog(
            species: cat.species,
            parts: nextParts,
            clips: cat.clips,
            skeleton: cat.skeleton,
            clipMasks: cat.clipMasks,
            fullBodyViewBox: cat.fullBodyViewBox
        )
        let foxFb = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1, speciesId: "red_fox", parts: ["headwear": "test_shared_hat"]),
            catalog: extCat,
            framing: .fullBody
        )
        XCTAssertTrue(foxFb.valid)
        XCTAssertNil(foxFb.appliedSpeciesFitSlots["headwear"])
        let bearFit = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1, speciesId: "grizzly_bear", parts: ["headwear": "test_shared_hat"]),
            catalog: extCat,
            framing: .fullBody
        )
        XCTAssertTrue(bearFit.valid)
        XCTAssertEqual(bearFit.appliedSpeciesFitSlots["headwear"], "grizzly_bear")

        // Per-species zOffset override must shift compiled effectiveZ with true 3D ear occlusion
        // (red_fox beanie_knit: -88 -> 62 behind ears_front on FRONT, 150 on BACK; bucket_hat: +3 -> 153).
        let foxBeanie = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1,
                speciesId: "red_fox",
                parts: ["headwear": "beanie_knit"]
            ),
            catalog: cat,
            framing: .fullBody
        )
        XCTAssertEqual(foxBeanie.layers.first { $0.slot == "headwear" }?.effectiveZ, 62)
        let foxBeanieBack = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1,
                speciesId: "red_fox",
                parts: ["headwear": "beanie_knit"]
            ),
            catalog: cat,
            framing: .fullBody,
            viewAngle: .back
        )
        XCTAssertEqual(foxBeanieBack.layers.first { $0.slot == "headwear" }?.effectiveZ, 150)
        let foxBucket = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1,
                speciesId: "red_fox",
                parts: ["headwear": "bucket_hat"]
            ),
            catalog: cat,
            framing: .fullBody
        )
        XCTAssertEqual(foxBucket.layers.first { $0.slot == "headwear" }?.effectiveZ, 153)

        // Pre-baked pose anti-ghosting: wave_hi MUST suppress static arm_r trench sleeve sub-layers!
        let waveScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(revision: 1, speciesId: "red_fox"),
            catalog: cat,
            activeClips: [MirrorActiveClipInstance(clipId: "wave_hi")],
            timeMs: 250,
            framing: .fullBody
        )
        XCTAssertTrue(waveScene.valid)
        XCTAssertTrue(waveScene.layers.contains { $0.partId == "pose_wave_1" })
        XCTAssertFalse(waveScene.layers.contains { $0.boneId == "arm_r" })

        // Pre-baked 8-frame walk cycle: stride_4 (500ms) MUST hide static legs/shoes and render pose_stride_4!
        let walkScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(revision: 1, speciesId: "red_fox"),
            catalog: cat,
            activeClips: [MirrorActiveClipInstance(clipId: "walking_stroll")],
            timeMs: 500,
            framing: .fullBody,
            viewAngle: .threeQuarterRight
        )
        XCTAssertTrue(walkScene.valid)
        XCTAssertEqual(walkScene.resolvedViewAngle, .threeQuarterRight)
        XCTAssertFalse(walkScene.mirrorHorizontal)
        XCTAssertTrue(walkScene.layers.contains { $0.partId == "pose_stride_4" })
        XCTAssertFalse(walkScene.layers.contains { $0.slot == "shoes" || $0.slot == "bottoms" })

        // All 10 Mirror v3.2 editorial expressions must compile cleanly on mammal, bird & frog!
        let exprIds = try XCTUnwrap(vectors["expression_ids"] as? [String])
        XCTAssertEqual(exprIds.count, 10)
        for eid in exprIds {
            let expr = try XCTUnwrap(MirrorExpression.fromWireName(eid))
            for sid in ["red_fox", "capybara", "barn_owl", "tree_frog"] {
                let sc = MirrorLayerGraph.compileScene(
                    identity: MirrorIdentityDescriptor(
                        revision: 1, speciesId: sid, parts: expr.slotOverrides),
                    catalog: cat,
                    framing: .portrait
                )
                XCTAssertTrue(sc.valid, "expr \(eid) on \(sid): \(sc.errorReason ?? "")")
                XCTAssertTrue(sc.layers.contains { $0.partId == "expr_eyes_\(eid)" })
                XCTAssertTrue(sc.layers.contains { $0.partId == "expr_brows_\(eid)" })
            }
        }

        // Celebrate pose must swap in front-facing pose_celebrate_legs!
        let celebrateScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(revision: 1, speciesId: "red_panda"),
            catalog: cat,
            activeClips: [MirrorActiveClipInstance(clipId: "celebrate")],
            timeMs: 260,
            framing: .fullBody
        )
        XCTAssertTrue(celebrateScene.valid)
        XCTAssertTrue(celebrateScene.layers.contains { $0.partId == "pose_celebrate_legs" })
        XCTAssertFalse(celebrateScene.layers.contains { $0.slot == "shoes" || $0.slot == "bottoms" })
    }

    func testViewAngleTurnaroundMirrorAndFallbackMatchVectors() throws {
        let vectors = try loadVectors()
        let cat = MirrorV3CatalogCodec.corePackV3
        let cases = try XCTUnwrap(vectors["view_angle_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 8)
        for c in cases {
            let name = try XCTUnwrap(c["name"] as? String)
            let sid = try XCTUnwrap(c["species_id"] as? String)
            let angle = try XCTUnwrap(
                MirrorViewAngle.fromWireName(try XCTUnwrap(c["view_angle"] as? String)))
            let expectedResolved = try XCTUnwrap(
                MirrorViewAngle.fromWireName(try XCTUnwrap(c["expected_resolved_angle"] as? String)))
            let expectedMirror = (c["expected_mirror_horizontal"] as? Bool) ?? false
            let expectedFallback = (c["expected_used_fallback"] as? Bool) ?? false
            let scene = MirrorLayerGraph.compileScene(
                identity: MirrorIdentityDescriptor(revision: 1, speciesId: sid),
                catalog: cat,
                framing: .fullBody,
                viewAngle: angle
            )
            XCTAssertTrue(scene.valid, "\(name): \(scene.errorReason ?? "")")
            XCTAssertEqual(scene.viewAngle, angle, name)
            XCTAssertEqual(scene.resolvedViewAngle, expectedResolved, name)
            XCTAssertEqual(scene.mirrorHorizontal, expectedMirror, name)
            XCTAssertEqual(scene.usedAngleFallback, expectedFallback, name)
            XCTAssertEqual(
                scene.layers.first { $0.slot == "head" }?.partId,
                c["expected_head_part_id"] as? String,
                name
            )
            if let expBottoms = c["expected_bottoms_part_id"] as? String {
                XCTAssertEqual(
                    scene.layers.first { $0.slot == "bottoms" }?.partId,
                    expBottoms,
                    name
                )
            }
        }
        // Explicitly assert missing-angle fallback invariant even when all 36 prod species carry
        // all 5 angles.
        let fox = try XCTUnwrap(cat.species["red_fox"])
        let strippedFox = MirrorSpeciesProfile(
            speciesId: fox.speciesId,
            displayName: fox.displayName,
            defaultParts: fox.defaultParts,
            defaultTints: fox.defaultTints,
            speciesClass: fox.speciesClass,
            fullBody: fox.fullBody,
            portraitCrop: fox.portraitCrop,
            bonePivots: fox.bonePivots,
            defaultPartsByAngle: [:],
            family: fox.family,
            biome: fox.biome
        )
        var strippedSpecies = cat.species
        strippedSpecies[fox.speciesId] = strippedFox
        let strippedCat = MirrorCatalog(
            species: strippedSpecies,
            parts: cat.parts,
            clips: cat.clips,
            skeleton: cat.skeleton,
            clipMasks: cat.clipMasks,
            fullBodyViewBox: cat.fullBodyViewBox
        )
        let fbScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(revision: 1, speciesId: fox.speciesId),
            catalog: strippedCat,
            framing: .fullBody,
            viewAngle: .profileRight
        )
        XCTAssertTrue(fbScene.valid)
        XCTAssertEqual(fbScene.resolvedViewAngle, .front)
        XCTAssertTrue(fbScene.usedAngleFallback)
    }

    func testV4FamilyTaxonomyAndBiomeOutfitsCompileAcrossAll36Species() throws {
        let vectors = try loadVectors()
        let cat = MirrorV3CatalogCodec.corePackV3
        XCTAssertEqual(cat.species.count, 36)
        for c in try XCTUnwrap(vectors["v4_species_family_checks"] as? [[String: Any]]) {
            let sid = try XCTUnwrap(c["species_id"] as? String)
            let expFam = try XCTUnwrap(
                MirrorSpeciesFamily.fromWireName(try XCTUnwrap(c["expected_family"] as? String)))
            let sp = try XCTUnwrap(cat.species[sid], "Missing species \(sid)")
            XCTAssertEqual(sp.family, expFam, sid)
            for angle: MirrorViewAngle in [.front, .threeQuarterRight, .back] {
                let sc = MirrorLayerGraph.compileScene(
                    identity: MirrorIdentityDescriptor(revision: 1, speciesId: sid),
                    catalog: cat,
                    framing: .fullBody,
                    viewAngle: angle
                )
                XCTAssertTrue(sc.valid, "\(sid)@\(angle): \(sc.errorReason ?? "")")
            }
        }
        for c in try XCTUnwrap(vectors["v4_biome_part_checks"] as? [[String: Any]]) {
            let pid = try XCTUnwrap(c["part_id"] as? String)
            let expBiome = try XCTUnwrap(
                MirrorOutfitBiome.fromWireName(try XCTUnwrap(c["expected_biome"] as? String)))
            let part = try XCTUnwrap(cat.parts[pid], "Missing part \(pid)")
            XCTAssertEqual(part.biome, expBiome, pid)
        }
        let famCounts = try XCTUnwrap(vectors["family_counts"] as? [String: Int])
        for (fk, exp) in famCounts {
            let fam = try XCTUnwrap(MirrorSpeciesFamily.fromWireName(fk))
            XCTAssertEqual(cat.species.values.filter { $0.family == fam }.count, exp, fk)
        }
    }

    func testPerAngleGlassesFitsResolveAcrossAllTurnaroundAnglesAndHideOnBack() throws {
        let cat = MirrorV3CatalogCodec.corePackV3
        for (sid, gid) in [("red_fox", "cat_eye_glasses"), ("t_rex", "glasses_round")] {
            let id = MirrorIdentityDescriptor(
                revision: 1, speciesId: sid, parts: ["glasses": gid])
            let front = MirrorLayerGraph.compileScene(
                identity: id, catalog: cat, framing: .fullBody, viewAngle: .front)
            let qRight = MirrorLayerGraph.compileScene(
                identity: id, catalog: cat, framing: .fullBody, viewAngle: .threeQuarterRight)
            let qLeft = MirrorLayerGraph.compileScene(
                identity: id, catalog: cat, framing: .fullBody, viewAngle: .threeQuarterLeft)
            let profile = MirrorLayerGraph.compileScene(
                identity: id, catalog: cat, framing: .fullBody, viewAngle: .profileRight)
            let back = MirrorLayerGraph.compileScene(
                identity: id, catalog: cat, framing: .fullBody, viewAngle: .back)
            XCTAssertTrue(front.valid && qRight.valid && qLeft.valid && profile.valid && back.valid)
            let fCmds = try XCTUnwrap(front.layers.first { $0.slot == "glasses" }).primitives.map(
                \.commands)
            let qCmds = try XCTUnwrap(qRight.layers.first { $0.slot == "glasses" }).primitives.map(
                \.commands)
            let lCmds = try XCTUnwrap(qLeft.layers.first { $0.slot == "glasses" }).primitives.map(
                \.commands)
            let pCmds = try XCTUnwrap(profile.layers.first { $0.slot == "glasses" }).primitives.map(
                \.commands)
            XCTAssertNotEqual(fCmds, qCmds, "\(sid)/\(gid) 3/4 R must use angle-specific fit")
            XCTAssertEqual(qCmds, lCmds, "\(sid)/\(gid) 3/4 L must mirror 3/4 R fit")
            XCTAssertTrue(qLeft.mirrorHorizontal)
            XCTAssertLessThan(pCmds.count, fCmds.count, "\(sid)/\(gid) profile single-lens fit")
            XCTAssertFalse(
                back.layers.contains { $0.slot == "glasses" },
                "\(sid)/\(gid) back must hide glasses")
        }
    }

    func testMultiAngleWardrobePartsAndBackRigSuppression() throws {
        let cat = MirrorV3CatalogCodec.corePackV3
        let equipped = MirrorIdentityDescriptor(
            revision: 1,
            speciesId: "red_fox",
            parts: [
                "outfit_outer": "trench_editorial",
                "headwear": "beret_guava",
                "scarf": "scarf_knit",
                "shoes": "hiking_boots",
                "prop_hand": "open_book"
            ]
        )
        let idle = [MirrorActiveClipInstance(clipId: "idle_breathe", startTimeMs: 0)]
        let front = MirrorLayerGraph.compileScene(
            identity: equipped, catalog: cat, activeClips: idle, timeMs: 0,
            framing: .fullBody, viewAngle: .front)
        let qRight = MirrorLayerGraph.compileScene(
            identity: equipped, catalog: cat, activeClips: idle, timeMs: 0,
            framing: .fullBody, viewAngle: .threeQuarterRight)
        let qLeft = MirrorLayerGraph.compileScene(
            identity: equipped, catalog: cat, activeClips: idle, timeMs: 0,
            framing: .fullBody, viewAngle: .threeQuarterLeft)
        let prof = MirrorLayerGraph.compileScene(
            identity: equipped, catalog: cat, activeClips: idle, timeMs: 0,
            framing: .fullBody, viewAngle: .profileRight)
        let back = MirrorLayerGraph.compileScene(
            identity: equipped, catalog: cat, activeClips: idle, timeMs: 0,
            framing: .fullBody, viewAngle: .back)
        XCTAssertTrue(front.valid && qRight.valid && qLeft.valid && prof.valid && back.valid)
        XCTAssertEqual(
            front.layers.first { $0.slot == "outfit_outer" }?.partId,
            "trench_editorial")
        XCTAssertEqual(
            qRight.layers.first { $0.slot == "outfit_outer" }?.partId,
            "trench_editorial__3q")
        XCTAssertEqual(
            qLeft.layers.first { $0.slot == "outfit_outer" }?.partId,
            "trench_editorial__3q")
        XCTAssertTrue(qLeft.mirrorHorizontal)
        XCTAssertEqual(
            prof.layers.first { $0.slot == "outfit_outer" }?.partId,
            "trench_editorial__prof")
        XCTAssertEqual(
            back.layers.first { $0.slot == "outfit_outer" }?.partId,
            "trench_editorial__back")
        XCTAssertEqual(
            qRight.layers.first { $0.slot == "headwear" }?.partId,
            "beret_guava__3q")
        XCTAssertEqual(
            prof.layers.first { $0.slot == "shoes" }?.partId,
            "hiking_boots__prof")
        XCTAssertEqual(
            back.layers.first { $0.slot == "scarf" }?.partId,
            "scarf_knit__back")
        XCTAssertFalse(back.layers.contains { $0.slot == "prop_hand" })
        XCTAssertFalse(back.layers.contains { $0.slot == "eyes" })
        XCTAssertEqual(
            qRight.layers.first { $0.slot == "eyes" }?.partId,
            "eyes_red_fox_3q")
    }

    func testProfileLeftResolvesToProfileRightMirroredAcrossAll36Species() throws {
        XCTAssertEqual(MirrorViewAngle.profileLeft.rawValue, "profile_left")
        XCTAssertEqual(MirrorViewAngle.fromWireName("profile_left"), .profileLeft)
        XCTAssertTrue(MirrorViewAngle.profileLeft.isMirroredHorizontal)
        XCTAssertTrue(MirrorViewAngle.threeQuarterLeft.isMirroredHorizontal)
        XCTAssertFalse(MirrorViewAngle.profileRight.isMirroredHorizontal)
        XCTAssertEqual(MirrorViewAngle.profileLeft.effectiveAngle(), .profileRight)
        XCTAssertEqual(MirrorViewAngle.threeQuarterLeft.effectiveAngle(), .threeQuarterRight)

        let cat = MirrorV3CatalogCodec.corePackV3
        XCTAssertEqual(cat.species.count, 36)
        XCTAssertEqual(MirrorViewAngle.allCases.count, 6)
        var compiledMatrixCount = 0
        for speciesId in cat.species.keys.sorted() {
            let id = MirrorIdentityDescriptor(
                revision: 1,
                speciesId: speciesId,
                parts: [
                    "outfit_outer": "trench_editorial",
                    "headwear": "beret_guava",
                    "shoes": "hiking_boots",
                    "glasses": "glasses_round"
                ]
            )
            for angle in MirrorViewAngle.allCases {
                let scene = MirrorLayerGraph.compileScene(
                    identity: id, catalog: cat, framing: .fullBody, viewAngle: angle)
                XCTAssertTrue(scene.valid, "\(speciesId)@\(angle): \(scene.errorReason ?? "")")
                XCTAssertEqual(scene.viewAngle, angle, "\(speciesId)@\(angle)")
                XCTAssertEqual(scene.resolvedViewAngle, angle.effectiveAngle(), "\(speciesId)@\(angle)")
                XCTAssertEqual(scene.mirrorHorizontal, angle.isMirroredHorizontal, "\(speciesId)@\(angle)")
                XCTAssertFalse(scene.usedAngleFallback, "\(speciesId)@\(angle)")
                compiledMatrixCount += 1
            }
            let profRight = MirrorLayerGraph.compileScene(
                identity: id, catalog: cat, framing: .fullBody, viewAngle: .profileRight)
            let profLeft = MirrorLayerGraph.compileScene(
                identity: id, catalog: cat, framing: .fullBody, viewAngle: .profileLeft)
            XCTAssertEqual(
                profLeft.layers.map(\.partId),
                profRight.layers.map(\.partId),
                "\(speciesId) profileLeft must match profileRight __prof parts & @profile_right fits"
            )
            XCTAssertEqual(
                profLeft.layers.first { $0.slot == "outfit_outer" }?.partId,
                "trench_editorial__prof",
                speciesId
            )
        }
        XCTAssertEqual(compiledMatrixCount, 216)

        // Explicit user/gift override referencing a 0-path placeholder part must NOT bypass sandbox validation.
        let explicitEmptyOverride = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1,
                speciesId: "emperor_penguin",
                parts: ["bottoms": "bottoms_emperor_penguin_prof"]
            ),
            catalog: cat,
            framing: .fullBody,
            viewAngle: .profileLeft
        )
        XCTAssertFalse(explicitEmptyOverride.valid)
        XCTAssertEqual(explicitEmptyOverride.errorReason, "invalid_path_count")
    }

    func testWaveHiEmitsZeroMismatchedTanPawHexesAcrossAllSpecies() throws {
        let cat = MirrorV3CatalogCodec.corePackV3
        XCTAssertEqual(cat.species.count, 36)
        let bannedTanHexes: Set<String> = ["#DFC49C", "#C4A276", "#A48056", "#E8A4A0"]
        let aquaticAndBirds: Set<String> = [
            "narwhal", "blue_whale", "sea_turtle", "octopus", "axolotl",
            "atlantic_puffin", "kingfisher", "flamingo"
        ]
        var checkedFrames = 0
        for speciesId in cat.species.keys.sorted() {
            let species = try XCTUnwrap(cat.species[speciesId])
            let baseFurPrimary = species.defaultTints["fur_primary"]?.uppercased()
            let baseFurSecondary = species.defaultTints["fur_secondary"]?.uppercased()
            for tMs: Int64 in [0, 120, 240, 360, 480, 600] {
                let scene = MirrorLayerGraph.compileScene(
                    identity: MirrorIdentityDescriptor(revision: 1, speciesId: speciesId),
                    catalog: cat,
                    activeClips: [MirrorActiveClipInstance(clipId: "wave_hi")],
                    timeMs: tMs,
                    reduceMotion: false,
                    framing: .fullBody
                )
                XCTAssertTrue(scene.valid, "\(speciesId) wave_hi @\(tMs): \(scene.errorReason ?? "")")
                let waveLayers = scene.layers.filter { $0.partId.hasPrefix("pose_wave_") }
                guard !waveLayers.isEmpty else { continue }
                checkedFrames += 1
                if scene.appliedSpeciesFitSlots["pose_arms"] != nil { continue }
                for layer in waveLayers {
                    if aquaticAndBirds.contains(speciesId) {
                        XCTAssertEqual(
                            layer.primitives.count,
                            1,
                            "\(speciesId) \(layer.partId) should use single tapered flipper/wing silhouette"
                        )
                        let grad = try XCTUnwrap(
                            layer.primitives.first?.fillGradient,
                            "\(speciesId) \(layer.partId) missing gradient"
                        )
                        XCTAssertEqual(
                            grad.stops.count,
                            3,
                            "\(speciesId) \(layer.partId) should have 3-stop fur_primary gradient"
                        )
                    }
                    for prim in layer.primitives {
                        if let fill = prim.fillHex?.uppercased(),
                            bannedTanHexes.contains(fill),
                            fill != baseFurPrimary, fill != baseFurSecondary
                        {
                            XCTFail("\(speciesId) \(layer.partId) leaked tan paw fill \(fill)")
                        }
                        if let stroke = prim.strokeHex?.uppercased(),
                            bannedTanHexes.contains(stroke),
                            stroke != baseFurPrimary, stroke != baseFurSecondary
                        {
                            XCTFail("\(speciesId) \(layer.partId) leaked tan paw stroke \(stroke)")
                        }
                        if let grad = prim.fillGradient {
                            for stop in grad.stops {
                                let stopHex = stop.hex.uppercased()
                                if bannedTanHexes.contains(stopHex),
                                    stopHex != baseFurPrimary, stopHex != baseFurSecondary
                                {
                                    XCTFail("\(speciesId) \(layer.partId) leaked tan paw gradient stop \(stopHex)")
                                }
                            }
                        }
                    }
                }
            }
        }
        XCTAssertGreaterThan(checkedFrames, 100, "Must exercise wave_hi across all 36 species")
    }
}
