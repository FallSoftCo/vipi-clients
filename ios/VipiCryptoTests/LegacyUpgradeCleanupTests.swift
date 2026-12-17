import Foundation
import XCTest
@testable import Vipi

final class LegacyUpgradeCleanupTests: XCTestCase {
    func testRemovesOrphanedMlkitAndEspeakArtifactsWhilePreservingActiveData() throws {
        let fm = FileManager.default
        let root = fm.temporaryDirectory
            .appendingPathComponent("vipi-legacy-cleanup-\(UUID().uuidString)", isDirectory: true)
            .resolvingSymlinksInPath()
        let appSupport = root.appendingPathComponent("ApplicationSupport", isDirectory: true)
        let caches = root.appendingPathComponent("Caches", isDirectory: true)
        try fm.createDirectory(at: appSupport, withIntermediateDirectories: true)
        try fm.createDirectory(at: caches, withIntermediateDirectories: true)
        defer { try? fm.removeItem(at: root) }

        // Seed orphaned legacy directories (matching real iOS 1.0 (24) artifacts)
        let mlkitDir = appSupport.appendingPathComponent("com.google.mlkit.nl.translate", isDirectory: true)
        try fm.createDirectory(at: mlkitDir, withIntermediateDirectories: true)
        try Data(repeating: 0xAB, count: 4096).write(to: mlkitDir.appendingPathComponent("en_sw.bin"))

        let legacyEspeak = appSupport.appendingPathComponent("espeak-ng-699e7969-sw", isDirectory: true)
        try fm.createDirectory(at: legacyEspeak, withIntermediateDirectories: true)
        try Data([1, 2, 3]).write(to: legacyEspeak.appendingPathComponent("sw_dict"))

        for cacheName in ["CCTClearcutLogger", "PHTPhenotype", "google-sdks-events"] {
            let dir = caches.appendingPathComponent(cacheName, isDirectory: true)
            try fm.createDirectory(at: dir, withIntermediateDirectories: true)
            try Data([4, 5]).write(to: dir.appendingPathComponent("data.db"))
        }

        // Seed active v1.1.1 directories that MUST survive untouched
        let activeAttachments = appSupport.appendingPathComponent("Attachments/file.bin")
        try fm.createDirectory(at: activeAttachments.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data([9, 8, 7]).write(to: activeAttachments)

        let activeBergamot = appSupport.appendingPathComponent("Bergamot/sw/model.bin")
        try fm.createDirectory(at: activeBergamot.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data([6, 5, 4]).write(to: activeBergamot)

        let activeCache = caches.appendingPathComponent("co.fallsoft.vipi/Cache.db")
        try fm.createDirectory(at: activeCache.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data([3, 2, 1]).write(to: activeCache)

        // Seed orphaned legacy UserDefaults keys + active user preferences
        let suiteName = "co.fallsoft.vipi.test.legacy.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }
        defaults.set("abc", forKey: "com.google.firebase.ml.instanceID")
        defaults.set(
            "deadbeef",
            forKey: "com.google.firebase.ml.cloud.co.fallsoft.vipi.__MLKIT_DEFAULT.translate:en_sw:_zip.downloaded_hash"
        )
        defaults.set(["item"], forKey: "com.google.GTMSessionFetcher.downloads")
        defaults.set("1", forKey: "com.google.mlkit.translate.flag")
        defaults.set("es", forKey: "targetLanguage")
        defaults.set("fullMessages", forKey: "immersionMode")

        let first = LegacyUpgradeCleanup.sweepRemovedDependencies(
            applicationSupport: appSupport,
            caches: caches,
            defaults: defaults
        )
        XCTAssertEqual(first.removedDirectories, 5)
        XCTAssertEqual(first.removedDefaultsKeys, 4)

        XCTAssertFalse(fm.fileExists(atPath: mlkitDir.path))
        XCTAssertFalse(fm.fileExists(atPath: legacyEspeak.path))
        XCTAssertFalse(fm.fileExists(atPath: caches.appendingPathComponent("CCTClearcutLogger").path))
        XCTAssertFalse(fm.fileExists(atPath: caches.appendingPathComponent("PHTPhenotype").path))
        XCTAssertFalse(fm.fileExists(atPath: caches.appendingPathComponent("google-sdks-events").path))

        XCTAssertTrue(fm.fileExists(atPath: activeAttachments.path))
        XCTAssertTrue(fm.fileExists(atPath: activeBergamot.path))
        XCTAssertTrue(fm.fileExists(atPath: activeCache.path))
        XCTAssertEqual(defaults.string(forKey: "targetLanguage"), "es")
        XCTAssertEqual(defaults.string(forKey: "immersionMode"), "fullMessages")
        XCTAssertNil(defaults.object(forKey: "com.google.firebase.ml.instanceID"))
        XCTAssertNil(defaults.object(forKey: "com.google.GTMSessionFetcher.downloads"))

        // Idempotent repeat sweep
        let second = LegacyUpgradeCleanup.sweepRemovedDependencies(
            applicationSupport: appSupport,
            caches: caches,
            defaults: defaults
        )
        XCTAssertEqual(second, .init(removedDirectories: 0, removedDefaultsKeys: 0))
    }

    func testRefusesToTraverseSymbolicLinks() throws {
        let fm = FileManager.default
        let root = fm.temporaryDirectory
            .appendingPathComponent("vipi-legacy-symlink-\(UUID().uuidString)", isDirectory: true)
            .resolvingSymlinksInPath()
        let appSupport = root.appendingPathComponent("ApplicationSupport", isDirectory: true)
        let caches = root.appendingPathComponent("Caches", isDirectory: true)
        let outside = root.appendingPathComponent("Outside", isDirectory: true)
        try fm.createDirectory(at: appSupport, withIntermediateDirectories: true)
        try fm.createDirectory(at: caches, withIntermediateDirectories: true)
        try fm.createDirectory(at: outside, withIntermediateDirectories: true)
        defer { try? fm.removeItem(at: root) }

        let sentinel = outside.appendingPathComponent("keep.txt")
        try Data("keep".utf8).write(to: sentinel)
        let link = appSupport.appendingPathComponent("com.google.mlkit.symlink")
        try fm.createSymbolicLink(at: link, withDestinationURL: outside)

        let suiteName = "co.fallsoft.vipi.test.symlink.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let result = LegacyUpgradeCleanup.sweepRemovedDependencies(
            applicationSupport: appSupport,
            caches: caches,
            defaults: defaults
        )
        XCTAssertEqual(result.removedDirectories, 0)
        XCTAssertTrue(fm.fileExists(atPath: sentinel.path))
    }
}
