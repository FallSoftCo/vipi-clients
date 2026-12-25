import CryptoKit
import Foundation
import Network
import os
import SQLite3
import SwiftUI
import VipiCore
import XCTest
import zlib
@testable import Vipi

private final class GrammarLoopbackServer: @unchecked Sendable {
    private let listener: NWListener
    private let queue = DispatchQueue(label: "co.fallsoft.vipi.grammar-loopback")
    private let state = OSAllocatedUnfairLock(initialState: ServerState())

    private struct Route {
        let status: Int
        let contentType: String
        let location: String?
        let body: Data
    }

    private struct ServerState {
        var routes: [String: Route] = [:]
        var activeConnections: [NWConnection] = []
        var started = false
    }

    init() throws {
        listener = try NWListener(using: .tcp, on: .any)
    }

    func setRoute(
        _ path: String,
        status: Int = 200,
        contentType: String = "application/octet-stream",
        location: String? = nil,
        body: Data = Data()
    ) {
        state.withLock {
            $0.routes[path] = Route(status: status, contentType: contentType, location: location, body: body)
        }
    }

    func start() async throws -> URL {
        let port: UInt16 = try await withCheckedThrowingContinuation { cont in
            listener.stateUpdateHandler = { [weak self] newState in
                guard let self else { return }
                switch newState {
                case .ready:
                    let resume = self.state.withLock { s -> Bool in
                        guard !s.started else { return false }
                        s.started = true
                        return true
                    }
                    if resume, let p = self.listener.port?.rawValue {
                        cont.resume(returning: p)
                    }
                case .failed(let err):
                    let resume = self.state.withLock { s -> Bool in
                        guard !s.started else { return false }
                        s.started = true
                        return true
                    }
                    if resume { cont.resume(throwing: err) }
                default:
                    break
                }
            }
            listener.newConnectionHandler = { [weak self] conn in
                self?.handle(conn)
            }
            listener.start(queue: queue)
        }
        return URL(string: "http://127.0.0.1:\(port)/")!
    }

    func stop() {
        let conns = state.withLock { s -> [NWConnection] in
            let list = s.activeConnections
            s.activeConnections.removeAll()
            return list
        }
        for c in conns { c.cancel() }
        listener.cancel()
    }

    private func handle(_ conn: NWConnection) {
        state.withLock { $0.activeConnections.append(conn) }
        conn.start(queue: queue)
        conn.receive(minimumIncompleteLength: 1, maximumLength: 8192) { [weak self] data, _, _, _ in
            guard let self else {
                conn.cancel()
                return
            }
            let firstLine =
                String(decoding: data ?? Data(), as: UTF8.self)
                .split(separator: "\r\n", maxSplits: 1).first.map(String.init) ?? ""
            let parts = firstLine.split(separator: " ")
            let reqPath = parts.count >= 2 ? String(parts[1]) : ""
            let route = self.state.withLock { $0.routes[reqPath] }
            let payload: Data
            if let route {
                var headers = "HTTP/1.1 \(route.status) OK\r\n"
                headers += "Content-Type: \(route.contentType)\r\n"
                headers += "Content-Length: \(route.body.count)\r\n"
                if let loc = route.location {
                    headers += "Location: \(loc)\r\n"
                }
                headers += "Connection: close\r\n\r\n"
                payload = Data(headers.utf8) + route.body
            } else {
                let notFound = "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                payload = Data(notFound.utf8)
            }
            conn.send(
                content: payload,
                completion: .contentProcessed { _ in
                    conn.cancel()
                }
            )
        }
    }
}

/// Real arm64 hardware integration tests for Phase 0B offline grammar:
/// - Live BunnyCDN catalog fetch & verified download (`ja` + `ar` packs)
/// - Bundled SHA-256 catalog pinning (`[P0-6]`), redirect disallow, and `closePack` on `removePack` (`[P1-6]`)
/// - Non-BMP (`𠮷`, `𠮟`) + NFD (`か\u{3099}`) exact UTF-16 offsets (`[P1-8]`)
/// - RTL Arabic `GrammarFlowLayout` physical coordinate ordering (`[P1-7]`)
/// - Styled `AttributedString` inline markdown/concept links (`[P2-3]`), language detector (`[P2-4]`),
///   and gzip trailing-byte rejection (`[P2-5]`)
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

    private static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private static func gzipCompress(_ payload: Data) throws -> Data {
        var stream = z_stream()
        let initCode = deflateInit2_(
            &stream, Z_DEFAULT_COMPRESSION, Z_DEFLATED, 16 + MAX_WBITS, 8,
            Z_DEFAULT_STRATEGY, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size)
        )
        guard initCode == Z_OK else { throw GrammarError.invalidGzipStream }
        defer { deflateEnd(&stream) }
        var output = Data()
        let chunkSize = 16_384
        var outBuf = [UInt8](repeating: 0, count: chunkSize)
        try payload.withUnsafeBytes { rawIn in
            stream.next_in = UnsafeMutablePointer(mutating: rawIn.bindMemory(to: Bytef.self).baseAddress)
            stream.avail_in = uInt(payload.count)
            var status: Int32 = Z_OK
            while status != Z_STREAM_END {
                let produced: Int = outBuf.withUnsafeMutableBytes { rawOut in
                    stream.next_out = rawOut.bindMemory(to: Bytef.self).baseAddress
                    stream.avail_out = uInt(chunkSize)
                    status = deflate(&stream, Z_FINISH)
                    return chunkSize - Int(stream.avail_out)
                }
                guard status == Z_OK || status == Z_STREAM_END else { throw GrammarError.invalidGzipStream }
                if produced > 0 { output.append(contentsOf: outBuf[0..<produced]) }
            }
        }
        return output
    }

    private static func buildMiniV2Database(
        at dbURL: URL,
        entries: [(surf: String, reading: String, pos: String, lemma: String, gloss: String)]
    ) throws {
        var db: OpaquePointer?
        guard sqlite3_open(dbURL.path, &db) == SQLITE_OK, let handle = db else {
            if let db { sqlite3_close(db) }
            throw GrammarError.databaseOpenFailed(path: dbURL.path, code: -1)
        }
        defer { sqlite3_close(handle) }
        let sql = """
            CREATE TABLE concepts (
                concept_id TEXT PRIMARY KEY, lang TEXT, title TEXT, local_term TEXT,
                level INTEGER, plain_def TEXT, example TEXT, extra_note TEXT
            );
            CREATE TABLE concept_edges (from_id TEXT, rel TEXT, to_id TEXT);
            CREATE TABLE concept_cross_lang (concept_id TEXT, lang TEXT, form TEXT, gloss TEXT, note TEXT);
            CREATE TABLE grammar_cards (
                card_id TEXT PRIMARY KEY, category TEXT, code TEXT, local_form TEXT,
                title TEXT, explanation TEXT, example TEXT
            );
            CREATE TABLE chat_phrases (
                phrase_id TEXT, pattern_norm TEXT, display_form TEXT, meaning TEXT, explanation TEXT
            );
            CREATE TABLE register_markers (
                marker_norm TEXT, variety TEXT, local_form TEXT, std_equiv TEXT, note TEXT
            );
            CREATE TABLE morph_rules (kind TEXT, surface TEXT, gloss TEXT, card_id TEXT, priority INTEGER);
            CREATE TABLE lexicon (
                surf TEXT, surf_norm TEXT, reading TEXT, pos TEXT, subpos TEXT,
                lemma TEXT, short_gloss TEXT, senses TEXT, etymology TEXT,
                example_text TEXT, register TEXT, extra_json TEXT, freq_rank INTEGER,
                usage_notes TEXT NOT NULL DEFAULT ''
            );
            CREATE TABLE inflections (surf TEXT, surf_norm TEXT, lemma TEXT, pos TEXT, features TEXT);
            CREATE TABLE char_info (
                ch TEXT PRIMARY KEY, reading TEXT, meaning TEXT,
                radical TEXT, strokes INTEGER, grade TEXT, reading_alt TEXT
            );
            """
        guard sqlite3_exec(handle, sql, nil, nil, nil) == SQLITE_OK else {
            throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
        }
        var stmt: OpaquePointer?
        let insertSQL = "INSERT INTO lexicon VALUES (?, ?, ?, ?, '', ?, ?, ?, '', '', '', '{}', 10, '')"
        guard sqlite3_prepare_v2(handle, insertSQL, -1, &stmt, nil) == SQLITE_OK, let ins = stmt else {
            throw GrammarError.databaseQueryFailed(code: -1)
        }
        defer { sqlite3_finalize(ins) }
        let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)
        for row in entries {
            sqlite3_reset(ins)
            sqlite3_bind_text(ins, 1, row.surf, -1, transient)
            sqlite3_bind_text(ins, 2, row.surf, -1, transient)
            sqlite3_bind_text(ins, 3, row.reading, -1, transient)
            sqlite3_bind_text(ins, 4, row.pos, -1, transient)
            sqlite3_bind_text(ins, 5, row.lemma, -1, transient)
            sqlite3_bind_text(ins, 6, row.gloss, -1, transient)
            sqlite3_bind_text(ins, 7, row.gloss, -1, transient)
            guard sqlite3_step(ins) == SQLITE_DONE else {
                throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
            }
        }
    }

    func testLiveBunnyCdnDownloadExplainAndErasureForJapaneseAndArabic() async throws {
        let store = GrammarPackStore(storageRoot: tempRoot)
        XCTAssertEqual(store.redirectPolicy, .disallow)
        let bundled = try XCTUnwrap(GrammarPackStore.loadBundledCatalog())
        XCTAssertEqual(bundled.packCount, 65)
        let catalog = try await store.fetchCatalog(allowCellular: true)
        XCTAssertTrue(
            [8, 10, 16, 26, 39, 52, 65].contains(catalog.packCount),
            "Expected 8, 10, 16, 26, 39, 52, or 65 live CDN packs, got \(catalog.packCount)"
        )
        XCTAssertTrue(
            Set(catalog.packs.map(\.language)).isSubset(of: Set(bundled.packs.map(\.language)))
        )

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

        // 3. Full local account erasure closes SQLite handles FIRST and removes all downloaded packs
        await engine.closeAll()
        await store.resetForAccountDeletion()
        XCTAssertFalse(store.isInstalled("ja"))
        XCTAssertFalse(store.isInstalled("ar"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: tempRoot.path))
    }

    func testTamperedGzipSha256IsRejectedAndLeavesNoInstalledPack() async throws {
        let store = GrammarPackStore(storageRoot: tempRoot)
        let bundled = try XCTUnwrap(GrammarPackStore.loadBundledCatalog())
        let validJa = try XCTUnwrap(bundled.pack(for: "ja"))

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

    // MARK: - P0-6 & P1-6: Bundled SHA-256 Pin vs Tampered Remote Catalog, Redirect Disallow & removePack Close

    func testBundledCatalogPinRejectsTamperedRemoteCatalogRedirectsAndClosesPackOnRemove() async throws {
        let server = try GrammarLoopbackServer()
        let baseURL = try await server.start()
        defer { server.stop() }

        let realBundled = try XCTUnwrap(GrammarPackStore.loadBundledCatalog())
        let buildDir = tempRoot.appendingPathComponent("mini-build", isDirectory: true)
        try FileManager.default.createDirectory(at: buildDir, withIntermediateDirectories: true)

        let legitimateDB = buildDir.appendingPathComponent("legit-ja.sqlite")
        try Self.buildMiniV2Database(
            at: legitimateDB,
            entries: [("電車", "でんしゃ", "noun", "電車", "train")]
        )
        let legitRaw = try Data(contentsOf: legitimateDB)
        let legitGzip = try Self.gzipCompress(legitRaw)

        let attackerDB = buildDir.appendingPathComponent("evil-ja.sqlite")
        try Self.buildMiniV2Database(
            at: attackerDB,
            entries: [("電車", "でんしゃ", "noun", "電車", "TROJAN_GLOSS")]
        )
        let attackerRaw = try Data(contentsOf: attackerDB)
        let attackerGzip = try Self.gzipCompress(attackerRaw)

        // 1. Server serves an internally-consistent tampered catalog + tampered .sqlite.gz
        let tamperedPacks: [GrammarPackSpec] = realBundled.packs.map { spec in
            guard spec.language == "ja" else { return spec }
            return GrammarPackSpec(
                language: "ja", variety: spec.variety, dbSchema: spec.dbSchema,
                runtimeData: spec.runtimeData, path: spec.path,
                bytes: Int64(attackerRaw.count), sha256: Self.sha256Hex(attackerRaw),
                gzipBytes: Int64(attackerGzip.count), gzipSha256: Self.sha256Hex(attackerGzip),
                license: spec.license, zeroGplLgplNc: true, upstreams: spec.upstreams
            )
        }
        let tamperedRemoteCatalog = GrammarCatalog(
            schema: realBundled.schema,
            generatedAt: realBundled.generatedAt,
            packCount: tamperedPacks.count,
            totalGzipBytes: tamperedPacks.reduce(0) { $0 + $1.gzipBytes },
            totalRawBytes: tamperedPacks.reduce(0) { $0 + $1.bytes },
            packs: tamperedPacks
        )
        let jaPackPath = try XCTUnwrap(realBundled.pack(for: "ja")?.path)
        let jaRoute = jaPackPath.hasPrefix("/") ? jaPackPath : "/\(jaPackPath)"
        let tamperedCatalogJSON = try JSONEncoder().encode(tamperedRemoteCatalog)
        server.setRoute("/grammar-v1/catalog-v1.json", contentType: "application/json", body: tamperedCatalogJSON)
        server.setRoute(jaRoute, body: attackerGzip)

        let pinnedPacks: [GrammarPackSpec] = realBundled.packs.map { spec in
            guard spec.language == "ja" else { return spec }
            return GrammarPackSpec(
                language: "ja", variety: spec.variety, dbSchema: spec.dbSchema,
                runtimeData: spec.runtimeData, path: spec.path,
                bytes: Int64(legitRaw.count), sha256: Self.sha256Hex(legitRaw),
                gzipBytes: Int64(legitGzip.count), gzipSha256: Self.sha256Hex(legitGzip),
                license: spec.license, zeroGplLgplNc: true, upstreams: spec.upstreams
            )
        }
        let pinnedCatalog = GrammarCatalog(
            schema: realBundled.schema,
            generatedAt: realBundled.generatedAt,
            packCount: pinnedPacks.count,
            totalGzipBytes: pinnedPacks.reduce(0) { $0 + $1.gzipBytes },
            totalRawBytes: pinnedPacks.reduce(0) { $0 + $1.bytes },
            packs: pinnedPacks
        )

        let storeRoot = tempRoot.appendingPathComponent("pinned-store", isDirectory: true)
        let store = GrammarPackStore(
            baseURL: baseURL,
            storageRoot: storeRoot,
            allowLoopbackHTTP: true,
            bundledCatalogOverride: pinnedCatalog
        )
        XCTAssertEqual(store.redirectPolicy, .disallow)

        // Remote catalog tamper rejected against bundled pin
        do {
            _ = try await store.fetchCatalog(allowCellular: true)
            XCTFail("Tampered remote catalog-v1.json must be rejected against bundled SHA-256 pin")
        } catch let err as GrammarPackError {
            XCTAssert(
                err == .checksumMismatch || err == .sizeMismatch(actual: 0, expected: 0)
                    || {
                        if case .sizeMismatch = err { return true }
                        return false
                    }()
            )
        }

        // ensurePackInstalled uses bundled pin directly and rejects attacker .sqlite.gz
        do {
            _ = try await store.ensurePackInstalled("ja", allowCellular: true)
            XCTFail("ensurePackInstalled must enforce bundled SHA-256 pin and reject attacker pack")
        } catch let err as GrammarPackError {
            switch err {
            case .checksumMismatch, .sizeMismatch, .sizeExceeded:
                break
            default:
                XCTFail("Unexpected GrammarPackError: \(err)")
            }
        }
        XCTAssertFalse(store.isInstalled("ja"))

        // 2. HTTP 302 redirect on pack download is strictly refused (.disallow)
        server.setRoute(
            jaRoute,
            status: 302,
            location: "\(baseURL.absoluteString)evil.gz"
        )
        do {
            _ = try await store.ensurePackInstalled("ja", allowCellular: true)
            XCTFail("302 redirect must be rejected by redirectPolicy == .disallow")
        } catch let err as GrammarPackError {
            XCTAssertEqual(err, .insecureRedirect)
        }

        // 3. Valid pinned pack installs, opens in GrammarEngine.shared, and removePack closes SQLite handle FIRST
        server.setRoute(jaRoute, body: legitGzip)
        let installedJa = try await store.ensurePackInstalled("ja", allowCellular: true)
        XCTAssertTrue(store.isInstalled("ja"))
        let explained = try await GrammarEngine.shared.explain(
            text: "電車",
            language: "ja",
            databaseURL: installedJa
        )
        XCTAssertEqual(explained.tokens.first?.primary?.shortGloss, "train")
        let loadedBefore = await GrammarEngine.shared.isLoaded("ja")
        XCTAssertTrue(loadedBefore)

        try await store.removePack("ja")
        let loadedAfter = await GrammarEngine.shared.isLoaded("ja")
        XCTAssertFalse(loadedAfter, "removePack MUST close GrammarEngine.shared SQLite handle before unlinking")
        XCTAssertFalse(store.isInstalled("ja"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: installedJa.path))

        // 4. Pre-upload subset remote catalog (63 packs without fr/pt) validates cleanly against 65-pack bundled pin,
        //    while tapping ensurePackInstalled("fr") before CDN upload fails cleanly with HTTP 404 & zero partial files.
        XCTAssertEqual(pinnedPacks.count, 65)
        let subsetPacks = pinnedPacks.filter { $0.language != "fr" && $0.language != "pt" }
        XCTAssertEqual(subsetPacks.count, pinnedPacks.count - 2)
        let subsetRemoteCatalog = GrammarCatalog(
            schema: pinnedCatalog.schema,
            generatedAt: pinnedCatalog.generatedAt,
            packCount: subsetPacks.count,
            totalGzipBytes: subsetPacks.reduce(0) { $0 + $1.gzipBytes },
            totalRawBytes: subsetPacks.reduce(0) { $0 + $1.bytes },
            packs: subsetPacks
        )
        server.setRoute(
            "/grammar-v1/catalog-v1.json",
            contentType: "application/json",
            body: try JSONEncoder().encode(subsetRemoteCatalog)
        )
        let verifiedSubset = try await store.fetchCatalog(allowCellular: true)
        XCTAssertEqual(verifiedSubset.packCount, pinnedPacks.count - 2)

        do {
            _ = try await store.ensurePackInstalled("fr", allowCellular: true)
            XCTFail("Expected HTTP 404 for pre-upload fr pack")
        } catch let err as GrammarPackError {
            XCTAssertEqual(err, .httpStatus(404))
        }
        XCTAssertFalse(store.isInstalled("fr"))
        if case .failed = store.state(for: "fr") {
            // Expected user-facing failure state
        } else {
            XCTFail("Expected .failed state after HTTP 404, got \(store.state(for: "fr"))")
        }
        let leftoverEntries =
            (try? FileManager.default.contentsOfDirectory(atPath: storeRoot.path)) ?? []
        XCTAssertTrue(
            leftoverEntries.allSatisfy { !$0.hasPrefix(".staging-") },
            "Expected zero leftover staging directories, got \(leftoverEntries)"
        )
    }

    // MARK: - P1-7 / P1-8 / P2-3 / P2-4 / P2-5: UTF-16 Offsets, RTL FlowLayout, Markdown, Language & Gzip

    func testNonBmpNfdUtf16OffsetsRtlFlowLayoutMarkdownLanguageDetectorAndGzip() async throws {
        // 1. P1-8: Non-BMP supplementary kanji (𠮷, 𠮟) + NFD combining dakuten (か + U+3099) exact UTF-16 offsets
        let jaDB = tempRoot.appendingPathComponent("ja-utf16.sqlite")
        try Self.buildMiniV2Database(
            at: jaDB,
            entries: [
                ("𠮷野家", "よしのや", "propn", "𠮷野家", "Yoshinoya"),
                ("がっこう", "がっこう", "noun", "学校", "school"),
                ("に", "に", "part", "に", "to"),
                ("𠮟る", "しかる", "verb", "𠮟る", "scold")
            ]
        )
        let zhDB = tempRoot.appendingPathComponent("zh-utf16.sqlite")
        try Self.buildMiniV2Database(
            at: zhDB,
            entries: [
                ("𠮷", "jí", "adj", "𠮷", "lucky"),
                ("𠮟", "chì", "verb", "𠮟", "scold"),
                ("好", "hǎo", "adj", "好", "good")
            ]
        )
        let engine = GrammarEngine()
        let jaText = "𠮷野家か\u{3099}っこうに𠮟る"
        let jaNS = jaText as NSString
        let jaMsg = try await engine.explain(text: jaText, language: "ja", databaseURL: jaDB)
        for tok in jaMsg.tokens {
            let slice = jaNS.substring(with: NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16))
            XCTAssertEqual(slice, tok.raw)
        }
        XCTAssertEqual(jaMsg.tokens[0].startUtf16, 0)
        XCTAssertEqual(jaMsg.tokens[0].endUtf16, 4)
        XCTAssertEqual(jaMsg.tokens[1].primary?.shortGloss, "school")
        XCTAssertEqual(jaMsg.tokens[1].startUtf16, 4)
        XCTAssertEqual(jaMsg.tokens[1].endUtf16, 9)  // か(1) + U+3099(1) + っ(1) + こ(1) + う(1) = 5 UTF-16 units

        let zhText = "𠮷𠮟好"
        let zhNS = zhText as NSString
        let zhMsg = try await engine.explain(text: zhText, language: "zh", databaseURL: zhDB)
        XCTAssertEqual(zhMsg.tokens.map(\.startUtf16), [0, 2, 4])
        XCTAssertEqual(zhMsg.tokens.map(\.endUtf16), [2, 4, 5])
        for tok in zhMsg.tokens {
            let slice = zhNS.substring(with: NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16))
            XCTAssertEqual(slice, tok.raw)
        }
        await engine.closeAll()

        // 2. P1-7: RTL GrammarFlowLayout right-to-left physical coordinate ordering + wrapping
        let bounds = CGRect(x: 10, y: 20, width: 240, height: 200)
        let sizes = [
            CGSize(width: 60, height: 44),
            CGSize(width: 70, height: 44),
            CGSize(width: 80, height: 44),
            CGSize(width: 90, height: 44)
        ]
        let rtl = GrammarFlowLayout.computePlacements(
            sizes: sizes, in: bounds, spacing: 6, lineSpacing: 8, isRTL: true)
        XCTAssertEqual(rtl.origins[0].x, bounds.maxX - 60, accuracy: 0.01)
        XCTAssertEqual(rtl.origins[1].x, bounds.maxX - 60 - 6 - 70, accuracy: 0.01)
        XCTAssertEqual(rtl.origins[2].x, bounds.maxX - 60 - 6 - 70 - 6 - 80, accuracy: 0.01)
        XCTAssertTrue(rtl.origins[0].x > rtl.origins[1].x && rtl.origins[1].x > rtl.origins[2].x)
        // 4th word wraps onto row 2 flush right
        XCTAssertEqual(rtl.origins[3].x, bounds.maxX - 90, accuracy: 0.01)
        XCTAssertEqual(rtl.origins[3].y, bounds.minY + 44 + 8, accuracy: 0.01)

        // 3. P2-3: Styled AttributedString strips raw ** / * markers and attaches vipi-concept:/// link
        let styled = GrammarSheetView.buildStyledAttributedProse(
            "Marks **genitive** (*majrūr*) via [[ar:genitive|**genitive case**]]."
        )
        let plainRendered = String(styled.characters)
        XCTAssertEqual(plainRendered, "Marks genitive (majrūr) via genitive case.")
        XCTAssertFalse(plainRendered.contains("*"))
        let linkedConcepts = styled.runs.compactMap { $0.link.flatMap(GrammarConceptURL.parseConceptID) }
        XCTAssertEqual(linkedConcepts, ["ar:genitive"])

        // 4. P2-4: Language detector cleanly skips unsupported "ne" while detecting all 65 supported packs (including Wave 7)
        XCTAssertNil(
            GrammarLanguageDetector.resolveTarget(
                rawText: "नमस्ते, आज तपाईं कस्तो हुनुहुन्छ?",
                targetLanguage: "ne",
                knownLanguage: "ne"
            )
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "สวัสดีครับ วันนี้สบายดีไหม",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .th
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "আমি আজ বাংলা বই পড়ছি।",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .bn
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "நான் இன்று புத்தகம் படிக்கிறேன்.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .ta
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "నేను ఈరోజు పుస్తకం చదువుతున్నాను.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .te
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "मी आज सकाळी शाळेत गेलो होतो.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .mr
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "હું આજે ગુજરાતી પુસ્તક વાંચું છું.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .gu
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "ನಾನು ಇಂದು ಪುಸ್ತಕ ಓದುತ್ತಿದ್ದೇನೆ.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .kn
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "ഞാൻ ഇന്ന് പുസ്തകം വായിക്കുന്നു.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .ml
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "მე დღეს წიგნს ვკითხულობ.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .ka
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "مەن بۈگۈن مەكتەپتە كىتاب ئوقۇۋاتىمەن.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .ug
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Ĉu vi ŝatas legi librojn ĉi tie?",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .eo
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Mwen pral lakay mwen demen.",
                targetLanguage: "ht",
                knownLanguage: "en"
            )?.language,
            .ht
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Il-ħobż u l-ġobon huma ħelu ħafna.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .mt
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Xin chào bạn, hôm nay bạn có khỏe không?",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .vi
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Прывітанне, сябра! Сёння цёпла і ўтульна.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .be
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Добар ден, ќе дојдам утре со книгата.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .mk
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Salam, mən evdə kitab oxuyuram.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .az
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Mae'r dŵr yn oer heddiw yn fy nhŷ.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .cy
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Ek het nie die boek gelees nie.",
                targetLanguage: "af",
                knownLanguage: "en"
            )?.language,
            .af
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Nik liburua irakurri dut gaur.",
                targetLanguage: "eu",
                knownLanguage: "en"
            )?.language,
            .eu
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Tá an leabhar agam sa bhaile.",
                targetLanguage: "ga",
                knownLanguage: "en"
            )?.language,
            .ga
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Kumain na ba kayo sa bahay?",
                targetLanguage: "tl",
                knownLanguage: "en"
            )?.language,
            .tl
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Hyvää huomenta ystävä, mitä sinulle kuuluu tänään?",
                targetLanguage: "fi",
                knownLanguage: "fi"
            )?.language,
            .fi
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Хоћу да идем кући и радићу сутра, љубав!",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .sr
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Градът е красив и искам да отида в София.",
                targetLanguage: "bg",
                knownLanguage: "en"
            )?.language,
            .bg
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Mér finnst þetta flott en mig langar í kaffi.",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .`is`
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Örülök, hogy ő itt van, szia!",
                targetLanguage: "ne",
                knownLanguage: "en"
            )?.language,
            .hu
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Mambo vipi? Ninakupenda sana, karibu nyumbani!",
                targetLanguage: "sw",
                knownLanguage: "en"
            )?.language,
            .sw
        )
        XCTAssertNil(
            GrammarLanguageDetector.resolveTarget(
                rawText: "नमस्ते, आज तपाईं कस्तो हुनुहुन्छ?",
                targetLanguage: "sw",
                knownLanguage: "en"
            )
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Goedemorgen vriend, hoe gaat het vandaag met jou?",
                targetLanguage: "nl",
                knownLanguage: "en"
            )?.language,
            .nl
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Привіт, друже! Ми п'ємо каву у кав'ярні.",
                targetLanguage: "fi",
                knownLanguage: "en"
            )?.language,
            .uk
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Ο φίλος της Μαρίας πηγαίνει στο γραφείο.",
                targetLanguage: "fi",
                knownLanguage: "en"
            )?.language,
            .el
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Det store huset og den nye bilen står nær jenta.",
                targetLanguage: "no",
                knownLanguage: "en"
            )?.language,
            .nb
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Ciao amico mio, come stai oggi?",
                targetLanguage: "it",
                knownLanguage: "en"
            )?.language,
            .it
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "מה קורה? אני בדרך לתחנת הרכבת.",
                targetLanguage: "fi",
                knownLanguage: "en"
            )?.language,
            .he
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "मैं अभी स्टेशन पहुँच रहा हूँ।",
                targetLanguage: "fi",
                knownLanguage: "en"
            )?.language,
            .hi
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "میں ابھی اسٹیشن پہنچ رہا ہوں۔",
                targetLanguage: "fi",
                knownLanguage: "en"
            )?.language,
            .ur
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "دارم به ایستگاه قطار می‌روم.",
                targetLanguage: "fi",
                knownLanguage: "en"
            )?.language,
            .fa
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Bonjour mon ami, comment allez-vous aujourd'hui ?",
                targetLanguage: "fr",
                knownLanguage: "en"
            )?.language,
            .fr
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "Vou à estação pelo centro amanhã.",
                targetLanguage: "pt",
                knownLanguage: "en"
            )?.language,
            .pt
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "私は昨日駅で電車を待ちました。",
                targetLanguage: "it",
                knownLanguage: "en"
            )?.language,
            .ja
        )
        XCTAssertEqual(
            GrammarLanguageDetector.resolveTarget(
                rawText: "أريد أن أذهب إلى محطة القطار",
                targetLanguage: "it",
                knownLanguage: "en"
            )?.language,
            .ar
        )

        // 5. P2-5: Gzip trailing garbage after Z_STREAM_END is strictly rejected
        let gzPayload = try Self.gzipCompress(Data("clean sqlite header".utf8))
        let badGz = tempRoot.appendingPathComponent("trailing.gz")
        let badOut = tempRoot.appendingPathComponent("trailing.out")
        try (gzPayload + Data([0xDE, 0xAD])).write(to: badGz)
        XCTAssertThrowsError(try GrammarGzip.decompressFile(from: badGz, to: badOut, maxOutputBytes: 4096)) { err in
            XCTAssertEqual(err as? GrammarError, .invalidGzipStream)
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: badOut.path))
    }
}
