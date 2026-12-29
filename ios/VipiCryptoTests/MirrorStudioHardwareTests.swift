import CoreGraphics
import Foundation
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

@MainActor
final class MirrorStudioHardwareTests: XCTestCase {
    private final class StubReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
        func requestAuthorization() async throws -> Bool { true }
        func requestAlertAndSoundAuthorization() async throws -> Bool { true }
        func authorizationStatus() async -> UNAuthorizationStatus { .authorized }
        func add(_ request: UNNotificationRequest) async throws {}
        func removePendingRequests(withIdentifiers identifiers: [String]) {}
        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
    }

    private final class StubDeferredAlertCenter: DeferredAlertNotificationCenter, @unchecked Sendable {
        func add(_ request: UNNotificationRequest) async throws {}
        func removePendingRequests(withIdentifiers identifiers: [String]) {}
        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
    }

    private final class StubPronunciationStore: PronunciationStorage {
        func resetForAccountDeletion() {}
        func clearTransientCache() {}
    }

    private func makeIsolatedVault() -> (vault: MirrorLocalVault, root: URL) {
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("mirror-hw-\(UUID().uuidString.lowercased())", isDirectory: true)
        let vaultDir = root.appendingPathComponent("MirrorVaultV1", isDirectory: true)
        let exportDir = root.appendingPathComponent("MirrorGiftExports", isDirectory: true)
        let vault = MirrorLocalVault(vaultDirectory: vaultDir, giftExportDirectory: exportDir)
        addTeardownBlock {
            try? FileManager.default.removeItem(at: root)
        }
        return (vault, root)
    }

    private func makeCustomCrownPart() -> MirrorPartDefinition {
        let draft = MirrorPartDefinition(
            partId: "vp1:pending",
            name: "Autumn Maple Crown",
            slot: "headwear",
            boneId: "headwear",
            anchorPoint: MirrorPoint(x: 128.0, y: 66.0),
            clipMaskIds: ["crop_top_hair"],
            paths: [
                MirrorVectorPrimitive(
                    d: "M 88 76 L 98 52 L 114 66 L 128 48 L 142 66 L 158 52 L 168 76 Z",
                    fillRole: "accent_secondary",
                    strokeRole: "line_ink",
                    strokeWidth: 2.6
                )
            ]
        )
        let id = MirrorPackCodec.computeContentAddressedPartId(draft)
        return MirrorPartDefinition(
            partId: id,
            name: draft.name,
            slot: draft.slot,
            boneId: draft.boneId,
            anchorPoint: draft.anchorPoint,
            clipMaskIds: draft.clipMaskIds,
            paths: draft.paths
        )
    }

    private func makeSignedSinglePartPack(part: MirrorPartDefinition, title: String) -> MirrorAvatarPackEnvelope {
        let unsigned = MirrorAvatarPackEnvelope(
            packId: "vpack1:pending",
            kind: .singlePartGift,
            title: title,
            authorLabel: "Maya",
            createdAtMs: 1_766_000_000_000,
            parts: [part]
        )
        let computedId = MirrorPackCodec.computeContentAddressedPackId(unsigned)
        return MirrorAvatarPackEnvelope(
            packId: computedId,
            kind: unsigned.kind,
            title: unsigned.title,
            authorLabel: unsigned.authorLabel,
            createdAtMs: unsigned.createdAtMs,
            parts: unsigned.parts
        )
    }

    private func readPixelRGBA(_ image: CGImage, x: Int, y: Int) -> (r: UInt8, g: UInt8, b: UInt8, a: UInt8) {
        let w = image.width
        let h = image.height
        var buf = [UInt8](repeating: 0, count: w * h * 4)
        let cs = CGColorSpace(name: CGColorSpace.sRGB) ?? CGColorSpaceCreateDeviceRGB()
        let ctx = CGContext(
            data: &buf,
            width: w,
            height: h,
            bitsPerComponent: 8,
            bytesPerRow: w * 4,
            space: cs,
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        )!
        ctx.draw(image, in: CGRect(x: 0, y: 0, width: w, height: h))
        let idx = (y * w + x) * 4
        return (buf[idx], buf[idx + 1], buf[idx + 2], buf[idx + 3])
    }

    func testVaultPersistenceICloudBackupExclusionTamperQuarantineAndAccountDeletionWipe() async throws {
        let (vault, _) = makeIsolatedVault()
        XCTAssertNil(vault.state.activeIdentity)

        let saved1 = try vault.saveActiveIdentity(
            MirrorIdentityDescriptor(
                revision: 1,
                mode: .avatar,
                speciesId: "calico_cat",
                parts: ["headwear": "beret"],
                tints: ["accent_primary": "#D95B5B"]
            )
        )
        XCTAssertEqual(saved1.revision, 1)
        let saved2 = try vault.saveActiveIdentity(
            MirrorIdentityDescriptor(
                revision: 1,
                mode: .hybrid,
                speciesId: "shiba_inu",
                parts: ["headwear": "sunhat", "prop_hand": "lantern"]
            )
        )
        XCTAssertEqual(saved2.revision, 2)

        // Verify iCloud backup exclusion (`isExcludedFromBackup == true`) on vault dir AND identity file!
        let dirRes = try vault.vaultDirectory.resourceValues(forKeys: [.isExcludedFromBackupKey])
        XCTAssertEqual(dirRes.isExcludedFromBackup, true)
        let idFile = vault.vaultDirectory.appendingPathComponent("mirror-active-identity-v1.json")
        let fileRes = try idFile.resourceValues(forKeys: [.isExcludedFromBackupKey])
        XCTAssertEqual(fileRes.isExcludedFromBackup, true)

        // Install custom vp1: gift pack, verify SHA-256 rejection of tampered JSON, and export gift pack.
        let crown = makeCustomCrownPart()
        let pack = makeSignedSinglePartPack(part: crown, title: "Maple Crown")
        let packJson = MirrorPackCodec.encodePackJson(pack)

        // Tampering ONLY pack envelope metadata must trigger pack_sha256_mismatch.
        let tamperedPackJson = packJson.replacingOccurrences(
            of: "\"title\":\"Maple Crown\"",
            with: "\"title\":\"Fake Crown!\""
        )
        XCTAssertNotEqual(tamperedPackJson, packJson)
        let tamperedPackRes = try vault.installAvatarPack(tamperedPackJson, senderPeerId: "peer-maya")
        XCTAssertFalse(tamperedPackRes.valid)
        XCTAssertEqual(tamperedPackRes.errorReason, "pack_sha256_mismatch")

        // Tampering an inner part payload must trigger part_sha256_mismatch.
        let tamperedPartJson = packJson.replacingOccurrences(
            of: "Autumn Maple Crown",
            with: "Autumn Fake Crown!"
        )
        XCTAssertNotEqual(tamperedPartJson, packJson)
        let tamperedPartRes = try vault.installAvatarPack(tamperedPartJson, senderPeerId: "peer-maya")
        XCTAssertFalse(tamperedPartRes.valid)
        XCTAssertEqual(tamperedPartRes.errorReason, "part_sha256_mismatch")
        let tamperedJson = tamperedPackJson

        let wornRes = try vault.wearAvatarGiftPack(packJson, senderPeerId: "peer-maya")
        XCTAssertTrue(wornRes.valid)
        XCTAssertTrue(vault.state.installedPackIds.contains(pack.packId))
        XCTAssertEqual(vault.loadOrDefaultIdentity().parts["headwear"], crown.partId)

        let exported = try vault.exportFullAvatarGiftPack(
            identity: vault.loadOrDefaultIdentity(),
            title: "Shiba Maple Gift"
        )
        XCTAssertTrue(FileManager.default.fileExists(atPath: exported.packFileURL.path))
        let exportBackup = try exported.packFileURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
        XCTAssertEqual(exportBackup.isExcludedFromBackup, true)

        // Reload in a fresh vault instance to prove durable round-trip.
        let reloadedVault = MirrorLocalVault(
            vaultDirectory: vault.vaultDirectory,
            giftExportDirectory: vault.giftExportDirectory
        )
        XCTAssertEqual(reloadedVault.state.activeIdentity?.speciesId, "shiba_inu")
        XCTAssertTrue(reloadedVault.state.installedPackIds.contains(pack.packId))

        // Corrupt the persisted pack file on disk and verify reloadFromDisk() quarantines & deletes it!
        let packsDir = vault.vaultDirectory.appendingPathComponent("packs", isDirectory: true)
        let onDiskFiles = try FileManager.default.contentsOfDirectory(
            at: packsDir,
            includingPropertiesForKeys: nil
        )
        XCTAssertEqual(onDiskFiles.count, 1)
        try Data(tamperedJson.utf8).write(to: onDiskFiles[0], options: .atomic)
        reloadedVault.reloadFromDisk()
        XCTAssertFalse(FileManager.default.fileExists(atPath: onDiskFiles[0].path))
        XCTAssertTrue(reloadedVault.state.installedPackIds.isEmpty)

        // Seed shared singleton and verify AccountDeletion.eraseLocal wipes MirrorLocalVault.shared!
        _ = try MirrorLocalVault.shared.saveActiveIdentity(
            MirrorIdentityDescriptor(revision: 1, speciesId: "barn_owl")
        )
        XCTAssertNotNil(MirrorLocalVault.shared.state.activeIdentity)
        let deletionRecord = DeletionRecord(
            account: UUID(),
            userID: "user-mirror-wipe-test",
            secret: "receipt-secret",
            createdAt: Date()
        )
        try await AccountDeletion.eraseLocal(
            deletionRecord,
            reminderCenter: StubReminderCenter(),
            deferredAlertCenter: StubDeferredAlertCenter(),
            pronunciationStore: StubPronunciationStore()
        )
        XCTAssertNil(MirrorLocalVault.shared.state.activeIdentity)
        XCTAssertFalse(
            FileManager.default.fileExists(atPath: MirrorLocalVault.shared.vaultDirectory.path)
        )

        // Full erasure on isolated vault leaves 0 files.
        _ = vault.erase(trigger: .accountDeletion)
        XCTAssertFalse(FileManager.default.fileExists(atPath: vault.vaultDirectory.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: vault.giftExportDirectory.path))
    }

    func testCoreGraphicsRenderingAllSixSpeciesClipMasksEvenOddHijabAndReduceMotion() throws {
        let catalog = MirrorStarterAnimalPack.catalog
        XCTAssertEqual(catalog.species.count, 6)

        // 1. Verify CGAffineTransform point mapping matches MirrorTransform2D.aroundPivot 1:1.
        let pivot = MirrorPoint(x: 128.0, y: 126.0)
        let m2d = MirrorTransform2D.aroundPivot(
            pivot: pivot,
            dx: -5.5,
            dy: 3.25,
            rotationDeg: -14.0,
            scaleX: 1.08,
            scaleY: 0.96
        )
        let cgTransform = MirrorVectorGraphics.toCGAffineTransform(m2d)
        let expectedPt = m2d.transformPoint(MirrorPoint(x: 88.0, y: 74.0))
        let actualCgPt = CGPoint(x: 88.0, y: 74.0).applying(cgTransform)
        XCTAssertEqual(expectedPt.x, Double(actualCgPt.x), accuracy: 1e-6)
        XCTAssertEqual(expectedPt.y, Double(actualCgPt.y), accuracy: 1e-6)

        // 2. Rasterize all 6 starter humanoid animals via CGContext and verify real pixel output!
        for speciesId in catalog.species.keys.sorted() {
            let scene = MirrorLayerGraph.compileScene(
                identity: MirrorIdentityDescriptor(revision: 1, speciesId: speciesId),
                catalog: catalog,
                appearance: .light
            )
            XCTAssertTrue(scene.valid, "Scene invalid for \(speciesId)")
            let image = try XCTUnwrap(MirrorVectorGraphics.renderToCGImage(scene: scene, pixelSize: 256))
            XCTAssertEqual(image.width, 256)
            XCTAssertEqual(image.height, 256)

            // Corner (2, 2) outside outerMaskRadius (120) must be completely transparent.
            let corner = readPixelRGBA(image, x: 2, y: 2)
            XCTAssertEqual(corner.a, 0, "Corner pixel outside outerMaskRadius must be transparent")

            // Optical center (128, 128) inside head/face must be fully opaque!
            let center = readPixelRGBA(image, x: 128, y: 128)
            XCTAssertEqual(center.a, 255, "Face center pixel for \(speciesId) must be opaque")
        }

        // 3. Verify EVENODD hijab face cutout on Moon Bear reveals the cream snout (#F3DB99) at (118, 146)
        //    (beside the centered dark philtrum/mouth stroke at x=128) while the draped hijab crown at (128, 60)
        //    stays hijab plum (#873852)!
        let hijabBearScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1,
                speciesId: "moon_bear",
                parts: ["headwear": "hijab"]
            ),
            catalog: catalog,
            appearance: .light
        )
        XCTAssertEqual(hijabBearScene.activeClipMaskIds, ["crop_top_hair", "tuck_collar"])
        let hijabImage = try XCTUnwrap(
            MirrorVectorGraphics.renderToCGImage(scene: hijabBearScene, pixelSize: 256)
        )
        let hijabCrownPixel = readPixelRGBA(hijabImage, x: 128, y: 60)
        XCTAssertLessThan(hijabCrownPixel.g, 120, "Hijab crown must render plum fabric")
        let snoutPixel = readPixelRGBA(hijabImage, x: 118, y: 146)
        // Cream gold snout (#F3DB99 -> R~243, G~219, B~153) has high green (> 190), whereas #873852 has G~56!
        XCTAssertGreaterThan(snoutPixel.g, 190, "EVENODD hijab cutout must expose cream bear snout")

        // 3b. Verify bundled Mirror v4.1 corePackV3 (36 full-body species across 7 families & 6-angle 360° turnaround)
        // rasterizes cleanly on physical iOS hardware including dinosaurs and sea creatures.
        let v3Catalog = MirrorV3CatalogCodec.corePackV3
        XCTAssertEqual(v3Catalog.species.count, 36)
        for speciesId in ["red_fox", "t_rex", "triceratops", "octopus", "sea_turtle"] {
            for angle: MirrorViewAngle in [
                .front, .threeQuarterRight, .threeQuarterLeft, .profileRight, .profileLeft, .back
            ] {
                let v3Scene = MirrorLayerGraph.compileScene(
                    identity: MirrorIdentityDescriptor(revision: 1, speciesId: speciesId),
                    catalog: v3Catalog,
                    appearance: .light,
                    viewAngle: angle
                )
                XCTAssertTrue(v3Scene.valid, "Mirror v4.1 scene invalid for \(speciesId) angle \(angle)")
                let v3Image = try XCTUnwrap(MirrorVectorGraphics.renderToCGImage(scene: v3Scene, pixelSize: 256))
                XCTAssertEqual(v3Image.width, 256)
                XCTAssertEqual(v3Image.height, 256)
            }
        }

        // 4. Verify crop_top_hair clip mask clips a tall hair plume above y=64 when beret is equipped!
        let tallPlume = MirrorPartDefinition(
            partId: "tall_plume_test",
            name: "Tall Plume",
            slot: "hair_front",
            boneId: "head",
            paths: [
                MirrorVectorPrimitive(
                    d: "M 118 30 L 138 30 L 138 82 L 118 82 Z",
                    fillRole: "#22AA55"
                )
            ]
        )
        var extendedParts = catalog.parts
        extendedParts[tallPlume.partId] = tallPlume
        let testCatalog = MirrorCatalog(
            species: catalog.species,
            parts: extendedParts,
            clips: catalog.clips,
            skeleton: catalog.skeleton,
            clipMasks: catalog.clipMasks
        )
        let unclippedScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1,
                speciesId: "red_fox",
                parts: ["hair_front": tallPlume.partId]
            ),
            catalog: testCatalog
        )
        let clippedScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(
                revision: 1,
                speciesId: "red_fox",
                parts: ["hair_front": tallPlume.partId, "headwear": "beret"]
            ),
            catalog: testCatalog
        )
        let unclippedImg = try XCTUnwrap(MirrorVectorGraphics.renderToCGImage(scene: unclippedScene))
        let clippedImg = try XCTUnwrap(MirrorVectorGraphics.renderToCGImage(scene: clippedScene))
        // At (128, 34), above beret & above crop_top_hair (y ~ 70), unclipped has green #22AA55 while clipped does NOT!
        let topUnclipped = readPixelRGBA(unclippedImg, x: 128, y: 34)
        let topClipped = readPixelRGBA(clippedImg, x: 128, y: 34)
        XCTAssertGreaterThan(topUnclipped.g, 150)
        XCTAssertNotEqual(topUnclipped.g, topClipped.g, "crop_top_hair must clip plume above hat crown")

        // 5. Verify Reduce Motion staticHeroMs (800ms for morning_coffee) and tickle_bounce suppression!
        let reducedScene = MirrorLayerGraph.compileScene(
            identity: MirrorIdentityDescriptor(revision: 1, speciesId: "red_fox"),
            catalog: catalog,
            activeClips: [
                MirrorActiveClipInstance(clipId: "morning_coffee"),
                MirrorActiveClipInstance(clipId: "tickle_bounce")
            ],
            timeMs: 160,
            reduceMotion: true
        )
        XCTAssertTrue(reducedScene.rig.reduceMotionApplied)
        XCTAssertEqual(reducedScene.rig.bones["torso"]?.localTy ?? -99.0, 0.0, accuracy: 1e-6)
        XCTAssertEqual(reducedScene.rig.bones["head"]?.localRotationDeg ?? 0.0, 3.5, accuracy: 1e-6)
        XCTAssertEqual(reducedScene.rig.slotPartOverrides["prop_hand"], "matcha_cup")
    }

    func testLiveV3VaultCatalog36Species38WardrobesZ104GlassesAndTurnaround() throws {
        let (vault, _) = makeIsolatedVault()
        let catalog = vault.currentCatalog()
        XCTAssertEqual(catalog.species.count, 36)
        XCTAssertEqual(MirrorStudioCatalog.orderedFamilies.count, 7)
        for family in MirrorStudioCatalog.orderedFamilies {
            XCTAssertFalse(
                MirrorStudioCatalog.speciesInFamily(family, catalog: catalog).isEmpty,
                "Expected species in \(family)"
            )
        }
        XCTAssertEqual(MirrorStudioCatalog.countCustomizableWardrobeItems(catalog: catalog), 38)

        XCTAssertEqual(
            MirrorStudioCatalog.turnaroundRing,
            [.front, .threeQuarterRight, .profileRight, .back, .profileLeft, .threeQuarterLeft]
        )
        var angle: MirrorViewAngle = .front
        var visited: [MirrorViewAngle] = []
        for _ in 0..<6 {
            visited.append(angle)
            angle = MirrorStudioCatalog.stepTurnaroundAngle(angle, delta: 1)
        }
        XCTAssertEqual(angle, .front)
        XCTAssertEqual(visited, MirrorStudioCatalog.turnaroundRing)
        XCTAssertEqual(MirrorStudioCatalog.stepTurnaroundAngle(.front, delta: -1), .threeQuarterLeft)
        XCTAssertEqual(MirrorStudioCatalog.stepTurnaroundAngle(.back, delta: 1), .profileLeft)

        for speciesId in ["red_fox", "triceratops", "octopus", "barn_owl"] {
            let identity = MirrorIdentityDescriptor(
                revision: 1,
                speciesId: speciesId,
                parts: [
                    "glasses": "glasses_round",
                    "headwear": "beret_guava",
                    "outfit_outer": "trench_editorial"
                ]
            )
            for viewAngle: MirrorViewAngle in [.front, .threeQuarterRight, .profileRight] {
                let scene = MirrorLayerGraph.compileScene(
                    identity: identity,
                    catalog: catalog,
                    appearance: .light,
                    framing: .fullBody,
                    viewAngle: viewAngle
                )
                XCTAssertTrue(scene.valid)
                let glassIdx = scene.layers.firstIndex { $0.slot == "glasses" }
                XCTAssertNotNil(glassIdx, "z=104 glasses missing on \(speciesId) @ \(viewAngle)")
                if let gIdx = glassIdx,
                    let mIdx = scene.layers.firstIndex(where: { $0.slot == "nose_muzzle" }),
                    viewAngle != .front
                {
                    XCTAssertLessThan(gIdx, mIdx, "z=104 glasses must sit behind z=110 nose_muzzle")
                }
                let cgImg = try XCTUnwrap(MirrorVectorGraphics.renderToCGImage(scene: scene, pixelSize: 256))
                XCTAssertEqual(cgImg.width, 256)
                XCTAssertEqual(cgImg.height, 256)
            }
            let backScene = MirrorLayerGraph.compileScene(
                identity: identity,
                catalog: catalog,
                appearance: .light,
                framing: .fullBody,
                viewAngle: .back
            )
            XCTAssertTrue(backScene.valid)
            XCTAssertFalse(backScene.layers.contains { $0.slot == "glasses" })
        }

        let legacy = MirrorIdentityDescriptor(
            revision: 1,
            speciesId: "calico_cat",
            parts: ["headwear": "beret", "prop_hand": "matcha_cup"]
        )
        let upgraded = MirrorV3CatalogCodec.upgradeLegacyIdentity(legacy, catalog: catalog)
        XCTAssertEqual(upgraded.speciesId, "tuxedo_cat")
        XCTAssertEqual(upgraded.parts["headwear"], "beret_guava")
        XCTAssertEqual(upgraded.parts["prop_hand"], "coffee_cup")

        // Verify forward-compatible angle-variant deduplication (__3q, __prof, __back),
        // 8-icon MirrorLookCategory taxonomy, optical crop zones, removable clearing,
        // deterministic randomizeLook, and AloneTimeDialGeometry parity.
        XCTAssertTrue(MirrorStudioCatalog.isInternalAngleVariantPart("glasses_round__3q"))
        XCTAssertTrue(MirrorStudioCatalog.isInternalAngleVariantPart("trench_editorial__prof"))
        XCTAssertTrue(MirrorStudioCatalog.isInternalAngleVariantPart("beret_guava__back"))
        XCTAssertFalse(MirrorStudioCatalog.isInternalAngleVariantPart("glasses_round"))

        var partsWithAngleVariants = catalog.parts
        let baseGlass = try XCTUnwrap(catalog.parts["glasses_round"])
        for suffix in ["__3q", "__prof", "__back"] {
            let variantId = "glasses_round\(suffix)"
            partsWithAngleVariants[variantId] = MirrorPartDefinition(
                partId: variantId,
                name: "Round Glasses \(suffix)",
                slot: "glasses",
                boneId: baseGlass.boneId,
                paths: baseGlass.paths
            )
        }
        let augmentedCatalog = MirrorCatalog(
            species: catalog.species,
            parts: partsWithAngleVariants,
            clips: catalog.clips,
            skeleton: catalog.skeleton,
            clipMasks: catalog.clipMasks
        )
        XCTAssertEqual(
            MirrorStudioCatalog.wardrobeParts(for: "glasses", speciesId: "red_fox", catalog: augmentedCatalog).count,
            MirrorStudioCatalog.wardrobeParts(for: "glasses", speciesId: "red_fox", catalog: catalog).count
        )
        XCTAssertEqual(
            MirrorStudioCatalog.countCustomizableWardrobeItems(catalog: augmentedCatalog),
            38
        )

        XCTAssertEqual(MirrorLookCategory.allCases.count, 8)
        let outfitted = MirrorIdentityDescriptor(
            revision: 1,
            speciesId: "red_fox",
            parts: ["glasses": "glasses_round", "outfit_outer": "trench_editorial", "scarf": "scarf_knit"]
        )
        XCTAssertTrue(
            MirrorStudioCatalog.hasRemovableSelection(in: .eyewear, identity: outfitted, catalog: catalog)
        )
        let clearedEyes = MirrorStudioCatalog.clearCategorySelection(.eyewear, from: outfitted)
        XCTAssertFalse(
            MirrorStudioCatalog.hasRemovableSelection(in: .eyewear, identity: clearedEyes, catalog: catalog)
        )
        XCTAssertTrue(
            MirrorStudioCatalog.hasRemovableSelection(in: .outfits, identity: clearedEyes, catalog: catalog)
        )

        let randA = MirrorStudioCatalog.randomizeLook(from: outfitted, catalog: catalog, seed: 7)
        let randB = MirrorStudioCatalog.randomizeLook(from: outfitted, catalog: catalog, seed: 7)
        XCTAssertEqual(randA, randB)
        XCTAssertNotEqual(randA.speciesId, outfitted.speciesId)

        let faceOffset = MirrorPreviewCropZone.face.computeTranslation(in: CGSize(width: 100, height: 100))
        XCTAssertEqual(faceOffset.width, 0, accuracy: 0.001)
        XCTAssertGreaterThan(faceOffset.height, 25.0)
        let feetOffset = MirrorPreviewCropZone.feet.computeTranslation(in: CGSize(width: 100, height: 100))
        XCTAssertLessThan(feetOffset.height, -80.0)

        XCTAssertEqual(AloneTimeDialGeometry.dialDisplayNumerals(for: .minutes45), "45:00")
        XCTAssertEqual(AloneTimeDialGeometry.dialDisplayNumerals(for: .untilMorning), "07:00")
        XCTAssertEqual(AloneTimeDialGeometry.stepNextPreset(.minutes45), .minutes90)
        XCTAssertEqual(AloneTimeDialGeometry.preset(forClockwiseDegrees: 40), .minutes25)
        XCTAssertEqual(AloneTimeDialGeometry.preset(forClockwiseDegrees: 160), .minutes45)
        XCTAssertEqual(AloneTimeDialGeometry.preset(forClockwiseDegrees: 250), .minutes90)
        XCTAssertEqual(AloneTimeDialGeometry.preset(forClockwiseDegrees: 330), .untilMorning)
    }
}
