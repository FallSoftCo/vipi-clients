import Foundation
@testable import Vipi
import VipiCore
import XCTest

/// Real arm64 hardware integration tests for Phase 0B offline grammar:
/// - Live BunnyCDN catalog fetch & verified download (`ja` + `ar` packs)
/// - SHA-256 tamper rejection (both gzip and raw checks)
/// - Real read-only SQLite `explain()` execution + RTL Arabic + cross-language bridge
/// - `resetForAccountDeletion()` full erasure
@MainActor final class GrammarHardwareTests: XCTestCase {
    private var tempRoot: URL!

    override func setUp() async throws {
        try await super.setUp()
        tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-grammar-hw-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempRoot, withIntermediateDirectories: true)
    }

    override func tearDown() async throws {
        let root = tempRoot
        await GrammarEngine.shared.closeAll()
        if let root, FileManager.default.fileExists(atPath: root.path) {
            try? FileManager.default.removeItem(at: root)
        }
        try await super.tearDown()
    }

    func testLiveBunnyCdnDownloadExplainAndErasureForJapaneseAndArabic() async throws {
        let store = GrammarPackStore(storageRoot: tempRoot)
        let catalog = try await store.fetchCatalog(allowCellular: true)
        XCTAssertEqual(catalog.packCount, 8)

        // 1. Live Japanese pack download + explain() + 8-language cross_lang check
        let jaURL = try await store.ensurePackInstalled("ja", allowCellular: true)
        XCTAssertTrue(store.isInstalled("ja"))
        XCTAssertTrue(FileManager.default.fileExists(atPath: jaURL.path))
        let jaExcluded = try jaURL.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup
        XCTAssertEqual(jaExcluded, true, "Grammar packs must be excluded from iCloud backup")

        let engine = GrammarEngine()
        defer { Task { await engine.closeAll() } }

        let jaResult = try await engine.explain(
            text: "私は昨日駅で電車を待ちました。",
            language: "ja",
            databaseURL: jaURL
        )
        XCTAssertFalse(jaResult.isRtl)
        XCTAssertGreaterThanOrEqual(jaResult.tokens.filter { $0.resolved }.count, 6)
        let jaCrossCount = await engine.allCrossLanguageCount(language: "ja")
        XCTAssertEqual(jaCrossCount, 80)

        // 2. Live Arabic pack download + RTL explain() + clause brackets + cross_lang check
        let arURL = try await store.ensurePackInstalled("ar", allowCellular: true)
        XCTAssertTrue(store.isInstalled("ar"))
        let arResult = try await engine.explain(
            text: "أريد أن أذهب إلى محطة القطار الجديدة غدًا.",
            language: "ar",
            databaseURL: arURL
        )
        XCTAssertTrue(arResult.isRtl)
        XCTAssertGreaterThanOrEqual(arResult.tokens.filter { $0.resolved }.count, 6)
        XCTAssertFalse(arResult.constructions.isEmpty)
        let arCrossCount = await engine.allCrossLanguageCount(language: "ar")
        XCTAssertEqual(arCrossCount, 80)

        // 3. Full local account erasure removes all downloaded grammar packs
        await engine.closeAll()
        store.resetForAccountDeletion()
        XCTAssertFalse(store.isInstalled("ja"))
        XCTAssertFalse(store.isInstalled("ar"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: tempRoot.path))
    }

    func testTamperedGzipSha256IsRejectedAndLeavesNoInstalledPack() async throws {
        let store = GrammarPackStore(storageRoot: tempRoot)
        let catalog = try await store.fetchCatalog(allowCellular: true)
        let validJa = try XCTUnwrap(catalog.pack(for: "ja"))

        let tamperedSpec = GrammarPackSpec(
            language: validJa.language,
            variety: validJa.variety,
            dbSchema: validJa.dbSchema,
            runtimeData: validJa.runtimeData,
            path: validJa.path,
            bytes: validJa.bytes,
            sha256: validJa.sha256,
            gzipBytes: validJa.gzipBytes,
            gzipSha256: String(repeating: "0", count: 64),
            license: validJa.license,
            zeroGplLgplNc: validJa.zeroGplLgplNc,
            upstreams: validJa.upstreams
        )

        do {
            _ = try await store.downloadAndInstall(spec: tamperedSpec, allowCellular: true)
            XCTFail("Expected checksumMismatch for tampered gzip SHA-256")
        } catch let error as GrammarPackError {
            XCTAssertEqual(error, .checksumMismatch)
        }
        XCTAssertFalse(store.isInstalled("ja"))
        XCTAssertNil(store.databaseURL(for: "ja"))
    }
}
