import CryptoKit
import Foundation
import Network
import os
import SQLite3
import SwiftUI
import UIKit
import VipiCore
import XCTest
import zlib

@testable import Vipi

private final class Step5LoopbackServer: @unchecked Sendable {
    private let listener: NWListener
    private let queue = DispatchQueue(label: "co.fallsoft.vipi.step5-loopback")
    private let state = OSAllocatedUnfairLock(initialState: ServerState())

    private struct Route {
        let status: Int
        let contentType: String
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

    func setRoute(_ path: String, status: Int = 200, contentType: String = "application/octet-stream", body: Data) {
        state.withLock {
            $0.routes[path] = Route(status: status, contentType: contentType, body: body)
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
                    if resume, let p = self.listener.port?.rawValue { cont.resume(returning: p) }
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
            listener.newConnectionHandler = { [weak self] conn in self?.handle(conn) }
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
        for conn in conns { conn.cancel() }
        listener.cancel()
    }

    private func handle(_ conn: NWConnection) {
        state.withLock { $0.activeConnections.append(conn) }
        conn.start(queue: queue)
        conn.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { [weak self] data, _, _, _ in
            guard let self else {
                conn.cancel()
                return
            }
            let req = data.flatMap { String(data: $0, encoding: .utf8) } ?? ""
            let path =
                req.split(separator: "\r\n", maxSplits: 1).first?
                .split(separator: " ").dropFirst().first.map(String.init) ?? "/"
            let route = self.state.withLock { $0.routes[path] }
            let status = route?.status ?? 404
            let contentType = route?.contentType ?? "text/plain"
            let body = route?.body ?? Data("not found".utf8)
            let reason = status == 200 ? "OK" : (status == 500 ? "Internal Server Error" : "Not Found")
            let header =
                "HTTP/1.1 \(status) \(reason)\r\n"
                + "Content-Type: \(contentType)\r\n"
                + "Content-Length: \(body.count)\r\n"
                + "Connection: close\r\n\r\n"
            var response = Data(header.utf8)
            response.append(body)
            conn.send(content: response, completion: .contentProcessed { _ in conn.cancel() })
        }
    }
}

@MainActor
final class Step5GrammarAndCaptionsTests: XCTestCase {
    private var tempRoot: URL!

    override func setUp() async throws {
        try await super.setUp()
        tempRoot = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-step5-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempRoot, withIntermediateDirectories: true)
    }

    override func tearDown() async throws {
        await GrammarEngine.shared.closeAll()
        if let tempRoot, FileManager.default.fileExists(atPath: tempRoot.path) {
            try? FileManager.default.removeItem(at: tempRoot)
        }
        try await super.tearDown()
    }

    private func sourceText(_ relativePath: String) throws -> String {
        let base = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        return try String(contentsOf: base.appendingPathComponent(relativePath), encoding: .utf8)
    }

    private static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private static func gzipCompress(_ payload: Data) throws -> Data {
        var stream = z_stream()
        guard
            deflateInit2_(
                &stream, Z_DEFAULT_COMPRESSION, Z_DEFLATED, 16 + MAX_WBITS, 8,
                Z_DEFAULT_STRATEGY, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size)
            ) == Z_OK
        else { throw GrammarError.invalidGzipStream }
        defer { deflateEnd(&stream) }
        var output = Data()
        var outBuf = [UInt8](repeating: 0, count: 16_384)
        try payload.withUnsafeBytes { rawIn in
            stream.next_in = UnsafeMutablePointer(mutating: rawIn.bindMemory(to: Bytef.self).baseAddress)
            stream.avail_in = uInt(payload.count)
            var status: Int32 = Z_OK
            while status != Z_STREAM_END {
                let produced = outBuf.withUnsafeMutableBytes { rawOut in
                    stream.next_out = rawOut.bindMemory(to: Bytef.self).baseAddress
                    stream.avail_out = uInt(16_384)
                    status = deflate(&stream, Z_FINISH)
                    return 16_384 - Int(stream.avail_out)
                }
                guard status == Z_OK || status == Z_STREAM_END else { throw GrammarError.invalidGzipStream }
                if produced > 0 { output.append(contentsOf: outBuf[0..<produced]) }
            }
        }
        return output
    }

    private static func buildMiniSpanishDatabase(at dbURL: URL) throws {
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
        let rows: [(String, String, String, String, String)] = [
            ("hola", "", "intj", "hola", "hello"),
            ("amigo", "", "noun", "amigo", "friend")
        ]
        for row in rows {
            sqlite3_reset(ins)
            sqlite3_bind_text(ins, 1, row.0, -1, transient)
            sqlite3_bind_text(ins, 2, row.0, -1, transient)
            sqlite3_bind_text(ins, 3, row.1, -1, transient)
            sqlite3_bind_text(ins, 4, row.2, -1, transient)
            sqlite3_bind_text(ins, 5, row.3, -1, transient)
            sqlite3_bind_text(ins, 6, row.4, -1, transient)
            sqlite3_bind_text(ins, 7, row.4, -1, transient)
            guard sqlite3_step(ins) == SQLITE_DONE else {
                throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
            }
        }
    }

    private func waitUntil(_ condition: () -> Bool, timeout: Duration = .seconds(5)) async throws {
        let deadline = ContinuousClock.now + timeout
        while !condition() {
            if ContinuousClock.now >= deadline {
                XCTFail("Timed out waiting for condition")
                throw CancellationError()
            }
            try await Task.sleep(for: .milliseconds(20))
        }
    }

    // MARK: - 1. Box-Free Editorial Grammar UX (No Dropdown, No Nested Boxes, No Jargon)

    func testGrammarViewsHaveZeroLanguageDropdownsNoNestedWordBoxesAndPlainCopy() throws {
        let grammarFiles = [
            "Vipi/Immersion/Grammar/GrammarZoomView.swift",
            "Vipi/Immersion/Grammar/GrammarSheetViews.swift",
            "Vipi/Immersion/Grammar/GrammarSheetViews+Inspector.swift",
            "Vipi/Immersion/Grammar/GrammarAnatomyPalette.swift",
            "Vipi/Immersion/Grammar/GrammarLabView.swift"
        ]
        for path in grammarFiles {
            let content = try sourceText(path)
            XCTAssertFalse(content.contains("Menu {"), "\(path) must not contain a language dropdown Menu")
            XCTAssertFalse(content.contains("Picker("), "\(path) must not contain a language Picker")
            XCTAssertFalse(
                content.contains("grammar-lab-all-languages"),
                "\(path) must not expose 65-language dropdown"
            )
            XCTAssertFalse(
                content.contains("Grammar Packs"),
                "\(path) must not navigate to or advertise Grammar Packs"
            )
            XCTAssertFalse(content.contains("Grammar Lab"), "\(path) must not expose Grammar Lab jargon")
            XCTAssertFalse(content.contains("Try a Pinch"), "\(path) must use plain everyday English")
            XCTAssertFalse(content.contains("Preview 1×"), "\(path) must not expose 1× jargon")
            XCTAssertFalse(content.contains("Open 2×"), "\(path) must not expose 2× jargon")
            XCTAssertFalse(content.contains("0×"), "\(path) must not expose 0× jargon")
        }

        let paletteSource = try sourceText("Vipi/Immersion/Grammar/GrammarAnatomyPalette.swift")
        XCTAssertFalse(
            paletteSource.contains(".strokeBorder("),
            "Editorial word typography, POS labels, traits, and spotlight must have zero strokeBorder boxes"
        )

        let inspectorSource = try sourceText("Vipi/Immersion/Grammar/GrammarSheetViews+Inspector.swift")
        XCTAssertFalse(
            inspectorSource.contains(".strokeBorder("),
            "Full grammar breakdown inspector must be open editorial typography with zero nested card borders"
        )

        let revealHint = try sourceText("Vipi/Chat/ChatRevealHint.swift")
        XCTAssertFalse(revealHint.contains("1×"), "ChatRevealHint must use plain copy without 1× jargon")
    }

    // MARK: - 2. Real In-Context Offline Pack Download, Failure Retry, and In-Place Upgrade

    func testInlineAndFullGrammarViewsDownloadRetryAndUpgradeInPlaceViaLoopback() async throws {
        let rawDBURL = tempRoot.appendingPathComponent("es-v2.sqlite")
        try Self.buildMiniSpanishDatabase(at: rawDBURL)
        let rawData = try Data(contentsOf: rawDBURL)
        let gzData = try Self.gzipCompress(rawData)

        let server = try Step5LoopbackServer()
        defer { server.stop() }
        let baseURL = try await server.start()

        let spec = GrammarPackSpec(
            language: "es",
            dbSchema: "vipi-grammar-v2",
            runtimeData: "grammar-es-v2.sqlite",
            path: "es/grammar-es-v2.sqlite.gz",
            bytes: Int64(rawData.count),
            sha256: Self.sha256Hex(rawData),
            gzipBytes: Int64(gzData.count),
            gzipSha256: Self.sha256Hex(gzData),
            license: "CC-BY-SA-4.0",
            zeroGplLgplNc: true,
            upstreams: [GrammarUpstream(name: "test", license: "MIT")]
        )
        let catalog = GrammarCatalog(
            schema: GrammarCatalogParser.expectedSchema,
            generatedAt: "2026-12-29T00:00:00Z",
            packCount: 1,
            totalGzipBytes: Int64(gzData.count),
            totalRawBytes: Int64(rawData.count),
            packs: [spec]
        )
        let storeRoot = tempRoot.appendingPathComponent("store", isDirectory: true)
        let store = GrammarPackStore(
            baseURL: baseURL,
            storageRoot: storeRoot,
            allowLoopbackHTTP: true,
            requestTimeout: 5,
            bundledCatalogOverride: catalog
        )

        XCTAssertFalse(store.isInstalled("es"))
        guard case .idle = store.state(for: "es") else {
            return XCTFail("Expected .idle state, got \(store.state(for: "es"))")
        }

        // Mount real GrammarZoomInlineView + GrammarSheetView against the isolated packStore.
        let inlineHost = UIHostingController(
            rootView: GrammarZoomInlineView(
                text: "hola amigo",
                language: "es",
                messageID: "step5-inline",
                allowCellularDownloads: true,
                packStore: store,
                onExpandFull: {},
                onCollapse: {}
            )
            .padding()
        )
        let sheetHost = UIHostingController(
            rootView: GrammarSheetView(
                text: "hola amigo",
                language: "es",
                messageID: "step5-sheet",
                allowCellularDownloads: true,
                packStore: store,
                onDismiss: {}
            )
        )
        let inlineSize = inlineHost.sizeThatFits(in: CGSize(width: 390, height: CGFloat.greatestFiniteMagnitude))
        let sheetSize = sheetHost.sizeThatFits(in: CGSize(width: 390, height: 844))
        XCTAssertGreaterThan(inlineSize.height, 44)
        XCTAssertGreaterThan(sheetSize.height, 200)

        // First attempt returns HTTP 500 -> store transitions to .failed with plain retry message.
        server.setRoute("/es/grammar-es-v2.sqlite.gz", status: 500, body: Data("oops".utf8))
        do {
            _ = try await store.ensurePackInstalled("es", allowCellular: true)
            XCTFail("Expected HTTP 500 to fail pack install")
        } catch {}
        guard case .failed(let errorMessage) = store.state(for: "es") else {
            return XCTFail("Expected .failed state after HTTP 500, got \(store.state(for: "es"))")
        }
        XCTAssertTrue(errorMessage.contains("try again"), "Retry prompt must be plain English")
        XCTAssertFalse(store.isInstalled("es"))

        // Second attempt serves real gzipped SQLite -> verifies SHA-256 and upgrades in-place!
        server.setRoute("/es/grammar-es-v2.sqlite.gz", status: 200, body: gzData)
        let installedDB = try await store.ensurePackInstalled("es", allowCellular: true)
        guard case .installed = store.state(for: "es") else {
            return XCTFail("Expected .installed state, got \(store.state(for: "es"))")
        }
        XCTAssertTrue(store.isInstalled("es"))
        XCTAssertTrue(store.installedLanguages.contains("es"))

        let analysis = try await GrammarEngine.shared.explain(
            text: "hola amigo",
            language: "es",
            databaseURL: installedDB
        )
        let glosses = analysis.tokens.compactMap { $0.primary?.shortGloss }
        XCTAssertTrue(glosses.contains("hello"))
        XCTAssertTrue(glosses.contains("friend"))

        // Re-verify rendered size once upgraded to ready breakdown inside the same views.
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
        window.rootViewController = inlineHost
        window.makeKeyAndVisible()
        defer {
            window.isHidden = true
            window.rootViewController = nil
        }
        try await waitUntil {
            inlineHost.view.layoutIfNeeded()
            return inlineHost.sizeThatFits(in: CGSize(width: 390, height: CGFloat.greatestFiniteMagnitude)).height > 44
        }
    }

    func testGrammarLabViewRendersFocusedSingleLanguageWithoutDropdown() {
        let suite = "step5-grammar-lab-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let appState = AppState(defaults: defaults)
        appState.targetLanguage = "es"
        appState.knownLanguage = "en"

        let host = UIHostingController(
            rootView: NavigationStack {
                GrammarLabView()
                    .environment(appState)
            }
        )
        let fitted = host.sizeThatFits(in: CGSize(width: 390, height: 844))
        XCTAssertGreaterThan(fitted.height, 120)
        XCTAssertEqual(GrammarLabView.localizedName(for: "es"), "Spanish")
    }

    func testGrammarLabSuppressesDuplicateDownloadSectionWhenInlinePromptIsVisible() throws {
        XCTAssertTrue(
            GrammarLabView.shouldSuppressStatusSection(
                showInlineBreakdown: true, hasActiveSentence: true, isPackInstalled: false
            )
        )
        XCTAssertFalse(
            GrammarLabView.shouldSuppressStatusSection(
                showInlineBreakdown: false, hasActiveSentence: true, isPackInstalled: false
            )
        )
        XCTAssertFalse(
            GrammarLabView.shouldSuppressStatusSection(
                showInlineBreakdown: true, hasActiveSentence: true, isPackInstalled: true
            )
        )
        XCTAssertFalse(
            GrammarLabView.shouldSuppressStatusSection(
                showInlineBreakdown: true, hasActiveSentence: false, isPackInstalled: false
            )
        )
        let labSource = try sourceText("Vipi/Immersion/Grammar/GrammarLabView.swift")
        XCTAssertTrue(labSource.contains("if !suppressStatusSection"))
        XCTAssertTrue(labSource.contains("Self.shouldSuppressStatusSection("))
    }

    // MARK: - 3. Unified Voice Note Captions Matching Standard Message Bubbles

    func testVoiceCaptionCardRemovesAllAiIsmButtonsMicroLabelsAndNestedCardChrome() throws {
        let cardSource = try sourceText("Vipi/Chat/VoiceNoteTranscriptCard.swift")
        let codeLines = cardSource.split(separator: "\n").filter {
            !$0.trimmingCharacters(in: .whitespaces).hasPrefix("//")
        }.joined(separator: "\n")

        XCTAssertFalse(codeLines.contains("Hide captions"), "Must remove Hide captions button")
        XCTAssertFalse(codeLines.contains("Hide caption"), "Must remove Hide caption button")
        XCTAssertFalse(codeLines.contains("\"Translate\""), "Must remove Translate button")
        XCTAssertFalse(codeLines.contains("\"Original\""), "Must remove Original button")
        XCTAssertFalse(codeLines.contains("Hold card to reveal"), "Must remove hold micro-label")
        XCTAssertFalse(codeLines.contains("Hold text to reveal"), "Must remove hold micro-label")
        XCTAssertFalse(codeLines.contains("arrow.left.arrow.right"), "Must remove language switcher chip")
        XCTAssertFalse(codeLines.contains("strokeBorder("), "Must remove nested floating card border")
        XCTAssertFalse(codeLines.contains(".shadow("), "Must remove floating card shadow")
        XCTAssertTrue(
            codeLines.contains("ConversationImmersionText("),
            "Must render captions through unified ConversationImmersionText"
        )
        XCTAssertTrue(
            codeLines.contains("ImmersionBubble("),
            "Standalone voice captions must reuse ImmersionBubble"
        )

        let directTimeline = try sourceText("Vipi/Chat/FriendConversationTimeline.swift")
        XCTAssertTrue(directTimeline.contains("directVoiceCaptionSection(item"))

        let directQoL = try sourceText("Vipi/Chat/FriendConversationQoL.swift")
        XCTAssertFalse(directQoL.contains("voiceNoteTranscriptAccessory(for: item)"))

        let groupRows = try sourceText("Vipi/Groups/GroupConversationRows.swift")
        XCTAssertTrue(groupRows.contains("groupVoiceCaptionSection("))
        XCTAssertFalse(groupRows.contains("groupVoiceNoteTranscriptAccessory("))
    }

    func testVoiceNoteCaptionRendersUnifiedBubbleWithPreviewAndFailsClosedWhenUntrusted() async throws {
        struct StubEngine: VoiceNoteTranscriptEngine {
            func capability(for languageCode: String) async -> VoiceTranscriptCapability {
                .unavailable(reason: .languageUnsupported)
            }
            func transcribe(audioURL: URL, languageCode: String, audioDurationMs: Int64) async throws
                -> VoiceTranscriptMetadata
            {
                throw CancellationError()
            }
        }

        let manifestWithPreview = AttachmentManifest(
            version: 1,
            id: UUID().uuidString.lowercased(),
            kind: .voice,
            key: Data(repeating: 2, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(),
                role: "original",
                plaintextBytes: 1024,
                ciphertextBytes: 1052,
                ciphertextSHA256: String(repeating: "b", count: 64)
            ),
            thumbnail: nil,
            filename: "Voice message.m4a",
            contentType: "audio/mp4",
            width: nil,
            height: nil,
            durationMillis: 4_000,
            transcript_preview: "Hola amigo, ¿cómo estás?",
            transcript_lang: "es"
        )

        var resolvedCaption: String?
        let trustedHost = UIHostingController(
            rootView: VStack(alignment: .leading, spacing: 4) {
                InlineVoiceNote(manifest: manifestWithPreview, available: true) {
                    URL(fileURLWithPath: "/dev/null")
                }
                VoiceNoteTranscriptRow(
                    manifest: manifestWithPreview,
                    outgoing: false,
                    available: true,
                    isTrusted: true,
                    captionsEnabled: true,
                    vault: nil,
                    immersion: nil,
                    knownLanguage: "en",
                    targetLanguage: "es",
                    onCaptionResolved: { text, _ in resolvedCaption = text },
                    engine: StubEngine(),
                    coordinator: VoiceTranscriptCoordinator()
                ) {
                    URL(fileURLWithPath: "/dev/null")
                }
            }
        )
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 320))
        window.rootViewController = trustedHost
        window.makeKeyAndVisible()
        defer {
            window.isHidden = true
            window.rootViewController = nil
        }

        try await waitUntil { resolvedCaption == "Hola amigo, ¿cómo estás?" }
        let trustedSize = trustedHost.sizeThatFits(in: CGSize(width: 390, height: CGFloat.greatestFiniteMagnitude))
        XCTAssertGreaterThan(trustedSize.height, 64)

        // Untrusted peer fails closed: zero caption height and never invokes callback.
        var leakedCaption = false
        let untrustedHost = UIHostingController(
            rootView: VoiceNoteTranscriptRow(
                manifest: manifestWithPreview,
                outgoing: false,
                available: true,
                isTrusted: false,
                captionsEnabled: true,
                vault: nil,
                immersion: nil,
                knownLanguage: "en",
                targetLanguage: "es",
                onCaptionResolved: { _, _ in leakedCaption = true },
                engine: StubEngine(),
                coordinator: VoiceTranscriptCoordinator()
            ) {
                URL(fileURLWithPath: "/dev/null")
            }
        )
        let untrustedSize = untrustedHost.sizeThatFits(in: CGSize(width: 390, height: CGFloat.greatestFiniteMagnitude))
        XCTAssertEqual(untrustedSize.height, 0, accuracy: 0.5)
        XCTAssertFalse(leakedCaption)
    }

    // MARK: - 4. In-Bubble Morphing Grammar (0× → 1× → 2× Full Screen)

    func testGrammarZoomStateMachineTransitionsAndGuards() {
        // Resting deadzone holds at 0×
        XCTAssertNil(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .resting, currentLevel: .resting, magnification: 1.08, isAvailable: true
            )
        )
        // First zoom: 0× → 1×
        XCTAssertEqual(
            GrammarPinchZoomPolicy.resolveTarget(current: .resting, magnification: 1.15, isAvailable: true),
            .inlineGloss
        )
        // Second zoom: 1× → 2×
        XCTAssertEqual(
            GrammarPinchZoomPolicy.resolveTarget(current: .inlineGloss, magnification: 1.25, isAvailable: true),
            .fullSheet
        )
        // Pinch in from full screen: 2× → 1×
        XCTAssertEqual(
            GrammarPinchZoomPolicy.resolveTarget(current: .fullSheet, magnification: 0.82, isAvailable: true),
            .inlineGloss
        )
        // Pinch in from inline bubble: 1× → 0×
        XCTAssertEqual(
            GrammarPinchZoomPolicy.resolveTarget(current: .inlineGloss, magnification: 0.85, isAvailable: true),
            .resting
        )
        // Continuous deep pinch skips directly from 0× → 2×
        XCTAssertEqual(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .resting, currentLevel: .inlineGloss, magnification: 1.55, isAvailable: true
            ),
            .fullSheet
        )
        // Same-gesture reversal collapses cleanly from 1× → 0×
        XCTAssertEqual(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .resting, currentLevel: .inlineGloss, magnification: 0.80, isAvailable: true
            ),
            .resting
        )
        // Unavailable messages refuse expansion but still allow collapse
        XCTAssertNil(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .resting, currentLevel: .resting, magnification: 1.60, isAvailable: false
            )
        )
        XCTAssertNil(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .inlineGloss, currentLevel: .inlineGloss, magnification: 1.40, isAvailable: false
            )
        )
        XCTAssertEqual(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .inlineGloss, currentLevel: .inlineGloss, magnification: 0.80, isAvailable: false
            ),
            .resting
        )
    }

    func testInBubbleMorphStructureAndFullScreenCoverPresentation() throws {
        let directTimeline = try sourceText("Vipi/Chat/FriendConversationTimeline.swift")
        XCTAssertTrue(
            directTimeline.contains("inBubble: true"),
            "1:1 timeline must render GrammarZoomInlineView in bubble mode"
        )
        XCTAssertTrue(
            directTimeline.contains(".layoutValue(key: BubbleStretchesWidthKey.self, value: isInlineGrammarOpen)"),
            "1:1 bubble must stretch smoothly in place when 1× grammar opens"
        )
        XCTAssertTrue(
            directTimeline.contains(".environment(\\.vipiOutgoingMessage, item.outgoing)"),
            "1:1 inline grammar must receive explicit outgoing bubble context"
        )
        let directMessageBodyIdx = try XCTUnwrap(directTimeline.range(of: "func directMessageBodyContent(")?.lowerBound)
        let directActionMetaIdx = try XCTUnwrap(directTimeline.range(of: "func actionMetadata(")?.lowerBound)
        let directInlineCallIdx = try XCTUnwrap(directTimeline.range(of: "GrammarZoomInlineView(")?.lowerBound)
        XCTAssertTrue(
            directInlineCallIdx > directMessageBodyIdx && directInlineCallIdx < directActionMetaIdx,
            "1:1 GrammarZoomInlineView must live inside directMessageBodyContent (inside MessageBubbleRow)"
        )
        let directQoL = try sourceText("Vipi/Chat/FriendConversationQoL.swift")
        XCTAssertFalse(
            directQoL.contains("GrammarZoomInlineView"),
            "directRowBottomAccessories must not render a detached GrammarZoomInlineView below the bubble"
        )

        let groupRows = try sourceText("Vipi/Groups/GroupConversationRows.swift")
        XCTAssertTrue(
            groupRows.contains("inBubble: true"),
            "Group rows must render GrammarZoomInlineView in bubble mode"
        )
        XCTAssertTrue(
            groupRows.contains("isInlineGrammarOpen ? 20 : 42")
                && groupRows.contains("Spacer(minLength: gutter)"),
            "Group bubble must widen smoothly when 1× grammar opens"
        )
        XCTAssertTrue(
            groupRows.contains(".layoutValue(key: BubbleStretchesWidthKey.self, value: isInlineGrammarOpen)"),
            "Group bubble body must stretch to fill expanded bubble width"
        )
        XCTAssertTrue(
            groupRows.contains(".environment(\\.vipiOutgoingMessage, outgoing)"),
            "Group inline grammar must receive explicit outgoing bubble context"
        )

        let voiceCard = try sourceText("Vipi/Chat/VoiceNoteTranscriptCard.swift")
        XCTAssertTrue(voiceCard.contains("inBubble: true"))
        XCTAssertTrue(voiceCard.contains(".environment(\\.vipiOutgoingMessage, item.outgoing)"))

        let overlayHost = try sourceText("Vipi/Chat/MessageOverlayHost.swift")
        XCTAssertTrue(
            overlayHost.contains(".fullScreenCover(item: Bindable(registry).grammarSheet)"),
            "Chat 2× grammar must present as a true .fullScreenCover"
        )
        XCTAssertFalse(
            overlayHost.contains(".sheet(item: Bindable(registry).grammarSheet)"),
            "Chat 2× grammar must not use a bottom .sheet drawer"
        )

        let labSource = try sourceText("Vipi/Immersion/Grammar/GrammarLabView.swift")
        XCTAssertTrue(
            labSource.contains(".fullScreenCover(isPresented: $showFullSheet)"),
            "Grammar preview 2× must present as a true .fullScreenCover"
        )
        XCTAssertFalse(
            labSource.contains(".sheet(isPresented: $showFullSheet)"),
            "Grammar preview 2× must not use a bottom .sheet drawer"
        )
        let sampleIdx = try XCTUnwrap(labSource.range(of: "private var sampleSection")?.lowerBound)
        let labInlineIdx = try XCTUnwrap(labSource.range(of: "GrammarZoomInlineView(")?.lowerBound)
        XCTAssertGreaterThan(
            labInlineIdx, sampleIdx,
            "Grammar preview 1× must morph inside sampleSection instead of appearing below a divider"
        )

        let zoomSource = try sourceText("Vipi/Immersion/Grammar/GrammarZoomView.swift")
        let inlineBodyIdx = try XCTUnwrap(zoomSource.range(of: "var body: some View")?.lowerBound)
        let headerBarIdx = try XCTUnwrap(zoomSource.range(of: "private var headerBar")?.lowerBound)
        let inlineBodySlice = String(zoomSource[inlineBodyIdx..<headerBarIdx])
        XCTAssertTrue(
            inlineBodySlice.contains("if !inBubble {\n                headerBar\n            }"),
            "1× in-bubble grammar must omit the entire inline header row"
        )
        XCTAssertTrue(
            inlineBodySlice.contains("InBubbleGrammarAccessibilityActions("),
            "1× in-bubble grammar must attach VoiceOver accessibilityAction controls"
        )
        let tokensBodyIdx = try XCTUnwrap(
            zoomSource.range(of: "@ViewBuilder private func inlineTokensBody")?.lowerBound
        )
        let loadAnalysisIdx = try XCTUnwrap(zoomSource.range(of: "private func loadAnalysisIfReady")?.lowerBound)
        let tokensBodySlice = String(zoomSource[tokensBodyIdx..<loadAnalysisIdx])
        XCTAssertTrue(
            tokensBodySlice.contains("if !inBubble && !families.isEmpty {"),
            "1× in-bubble grammar must omit the POS color legend"
        )
        XCTAssertTrue(
            tokensBodySlice.contains("if !inBubble {\n            Button(action: onExpandFull)"),
            "1× in-bubble grammar must omit the redundant Full breakdown button"
        )
        XCTAssertTrue(
            tokensBodySlice.contains(".accessibilityAction(named: Text(\"Expand full grammar\"), onExpandFull)"),
            "1× in-bubble grammar must keep Expand full grammar VoiceOver action"
        )
        XCTAssertTrue(
            tokensBodySlice.contains(".accessibilityAction(named: Text(\"Collapse grammar\"), onCollapse)"),
            "1× in-bubble grammar must keep Collapse grammar VoiceOver action"
        )
        XCTAssertTrue(
            zoomSource.contains("GrammarSentenceExplainer.explain(result, concepts: concepts)"),
            "1× inline grammar must compute natural-language sentence explanation"
        )
        XCTAssertTrue(
            tokensBodySlice.contains("grammar-inline-sentence-explanation")
                && tokensBodySlice.contains("dividerColor")
                && tokensBodySlice.contains("secondaryInk"),
            "1× inline grammar must render sentence summary beneath words with whisper hairline and bubble-aware ink"
        )
        for line in zoomSource.split(separator: "\n") {
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if trimmed.contains("@State") && trimmed.contains("var ") {
                XCTAssertTrue(trimmed.contains("private"), "Forbidden non-private @State: \(trimmed)")
            }
        }

        let sheetSource = try sourceText("Vipi/Immersion/Grammar/GrammarSheetViews.swift")
        XCTAssertTrue(
            sheetSource.contains("GrammarSentenceExplainer.explain(result, concepts: concepts)"),
            "2× GrammarSheetView must compute natural-language paragraph explanation"
        )
        XCTAssertTrue(
            sheetSource.contains("sentenceExplanationSection(paragraph)")
                && sheetSource.contains("grammar-sheet-sentence-explanation")
                && !sheetSource.contains("DisclosureGroup"),
            "2× GrammarSheetView must render paragraph explanation prominently with zero accordion"
        )
        XCTAssertFalse(
            sheetSource.contains(".navigationTitle(Text(\"Grammar\"))"),
            "2× GrammarSheetView must omit the redundant Grammar navigation title"
        )
        XCTAssertFalse(
            sheetSource.contains("grammar-hero-listen-button"),
            "2× GrammarSheetView must omit the duplicate hero Listen button"
        )
        XCTAssertFalse(
            sheetSource.contains("Label(\"Listen\""),
            "2× GrammarSheetView must omit the duplicate Listen button label"
        )
        XCTAssertFalse(
            sheetSource.contains("GrammarPOSLegendBar("),
            "2× GrammarSheetView must omit the POS color legend row"
        )
        let heroIdx = try XCTUnwrap(sheetSource.range(of: "private func heroSentenceStage")?.lowerBound)
        let clauseIdx = try XCTUnwrap(sheetSource.range(of: "private func clauseAndPhraseStrip")?.lowerBound)
        let heroSlice = String(sheetSource[heroIdx..<clauseIdx])
        XCTAssertFalse(
            heroSlice.contains("Text(languageDisplayName)"),
            "2× GrammarSheetView hero stage must omit the redundant language micro-label"
        )
        XCTAssertTrue(
            sheetSource.contains("ToolbarItem(placement: .topBarLeading)")
                && sheetSource.contains("speaker.wave.2.fill")
                && sheetSource.contains("Button(\"Done\", action: onDismiss)"),
            "2× GrammarSheetView top bar must keep single leading speaker button and trailing Done button"
        )
        for line in sheetSource.split(separator: "\n") {
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if trimmed.contains("@State") && trimmed.contains("var ") {
                XCTAssertTrue(trimmed.contains("private"), "Forbidden non-private @State: \(trimmed)")
            }
        }

        let inspectorSource = try sourceText("Vipi/Immersion/Grammar/GrammarSheetViews+Inspector.swift")
        XCTAssertTrue(inspectorSource.contains("if Self.shouldShowMorphemes(entry.morphemes, surface: token.raw)"))
        XCTAssertFalse(
            GrammarTokenEntryInspectorCard.shouldShowMorphemes([], surface: "Ya")
        )
        XCTAssertFalse(
            GrammarTokenEntryInspectorCard.shouldShowMorphemes(
                [MorphemePiece(form: "ya", gloss: "already", role: "stem")],
                surface: "Ya"
            )
        )
        XCTAssertFalse(
            GrammarTokenEntryInspectorCard.shouldShowMorphemes(
                [MorphemePiece(form: "  ", gloss: "already", role: "stem")],
                surface: "Ya"
            )
        )
        XCTAssertTrue(
            GrammarTokenEntryInspectorCard.shouldShowMorphemes(
                [MorphemePiece(form: "habl", gloss: "speak", role: "stem")],
                surface: "hablaste"
            )
        )
        XCTAssertTrue(
            GrammarTokenEntryInspectorCard.shouldShowMorphemes(
                [
                    MorphemePiece(form: "habl", gloss: "speak", role: "stem"),
                    MorphemePiece(form: "aste", gloss: "2sg.past", role: "suffix")
                ],
                surface: "hablaste"
            )
        )
        for line in inspectorSource.split(separator: "\n") {
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            if trimmed.contains("@State") && trimmed.contains("var ") {
                XCTAssertTrue(trimmed.contains("private"), "Forbidden non-private @State: \(trimmed)")
            }
        }
    }

    func testInBubbleGrammarWCAGContrastAcrossAllThemesLightAndDark() {
        func luminance(_ hex: UInt32) -> Double {
            func channel(_ shift: UInt32) -> Double {
                let s = Double((hex >> shift) & 0xFF) / 255.0
                return s <= 0.04045 ? s / 12.92 : pow((s + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }
        func contrast(_ a: UInt32, _ b: UInt32) -> Double {
            let l1 = max(luminance(a), luminance(b))
            let l2 = min(luminance(a), luminance(b))
            return (l1 + 0.05) / (l2 + 0.05)
        }

        for theme in VipiThemeId.allCases {
            for dark in [false, true] {
                for outgoing in [false, true] {
                    let surface: GrammarSurfaceStyle = .bubble(outgoing: outgoing)
                    let bg = VipiThemePalettes.resolvedStop(
                        outgoing ? .outgoing : .incoming, theme: theme, dark: dark
                    ).hex
                    for family in GrammarPOSFamily.allCases {
                        let fg = GrammarAnatomyPalette.accentHex(for: family, on: surface, dark: dark)
                        let selBg = GrammarAnatomyPalette.blendHex(foreground: fg, background: bg, alpha: 0.12)
                        XCTAssertGreaterThanOrEqual(
                            contrast(fg, bg), 4.5,
                            "Resting contrast < 4.5 for \(theme) dark=\(dark) out=\(outgoing) \(family)"
                        )
                        XCTAssertGreaterThanOrEqual(
                            contrast(fg, selBg), 4.5,
                            "Selected contrast < 4.5 for \(theme) dark=\(dark) out=\(outgoing) \(family)"
                        )
                    }
                    let actionHex = VipiThemePalettes.resolvedStop(
                        outgoing ? .outgoingFocus : .action, theme: theme, dark: dark
                    ).hex
                    XCTAssertGreaterThanOrEqual(
                        contrast(actionHex, bg), 4.5,
                        "Action ink contrast < 4.5 for \(theme) dark=\(dark) out=\(outgoing)"
                    )
                }
            }
        }
    }

    func testInBubbleGrammarHostsCleanlyInOutgoingAndIncomingBubblesLightAndDark() async throws {
        let rawDBURL = tempRoot.appendingPathComponent("es-bubble.sqlite")
        try Self.buildMiniSpanishDatabase(at: rawDBURL)
        let rawData = try Data(contentsOf: rawDBURL)
        let gzData = try Self.gzipCompress(rawData)

        let server = try Step5LoopbackServer()
        defer { server.stop() }
        let baseURL = try await server.start()
        server.setRoute("/es/grammar-es-v2.sqlite.gz", status: 200, body: gzData)

        let spec = GrammarPackSpec(
            language: "es",
            dbSchema: "vipi-grammar-v2",
            runtimeData: "grammar-es-v2.sqlite",
            path: "es/grammar-es-v2.sqlite.gz",
            bytes: Int64(rawData.count),
            sha256: Self.sha256Hex(rawData),
            gzipBytes: Int64(gzData.count),
            gzipSha256: Self.sha256Hex(gzData),
            license: "CC-BY-SA-4.0",
            zeroGplLgplNc: true,
            upstreams: [GrammarUpstream(name: "test", license: "MIT")]
        )
        let catalog = GrammarCatalog(
            schema: GrammarCatalogParser.expectedSchema,
            generatedAt: "2026-12-30T00:00:00Z",
            packCount: 1,
            totalGzipBytes: Int64(gzData.count),
            totalRawBytes: Int64(rawData.count),
            packs: [spec]
        )
        let store = GrammarPackStore(
            baseURL: baseURL,
            storageRoot: tempRoot.appendingPathComponent("bubble-store", isDirectory: true),
            allowLoopbackHTTP: true,
            requestTimeout: 5,
            bundledCatalogOverride: catalog
        )
        _ = try await store.ensurePackInstalled("es", allowCellular: true)

        for outgoing in [true, false] {
            for style in [UIUserInterfaceStyle.light, UIUserInterfaceStyle.dark] {
                let host = UIHostingController(
                    rootView: GrammarZoomInlineView(
                        text: "hola amigo",
                        language: "es",
                        messageID: "bubble-\(outgoing)-\(style.rawValue)",
                        allowCellularDownloads: true,
                        packStore: store,
                        inBubble: true,
                        onExpandFull: {},
                        onCollapse: {}
                    )
                    .padding(.horizontal, 6)
                    .padding(.top, 6)
                    .modifier(MessageBubbleSurface(outgoing: outgoing))
                    .frame(width: 344)
                    .environment(\.colorScheme, style == .dark ? .dark : .light)
                )
                host.overrideUserInterfaceStyle = style
                let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
                window.overrideUserInterfaceStyle = style
                window.rootViewController = host
                window.makeKeyAndVisible()
                try await waitUntil {
                    host.view.layoutIfNeeded()
                    return host.sizeThatFits(in: CGSize(width: 344, height: CGFloat.greatestFiniteMagnitude)).height
                        > 44
                }
                let fitted = host.sizeThatFits(in: CGSize(width: 344, height: CGFloat.greatestFiniteMagnitude))
                XCTAssertLessThanOrEqual(fitted.width, 344.5)
                XCTAssertGreaterThan(fitted.height, 44)
                window.isHidden = true
                window.rootViewController = nil
            }
        }

        // Verify at runtime that 1× inBubble: true omits the header, legend, and Full breakdown link
        // compared to inBubble: false for the exact same installed SQLite analysis.
        let compactHost = UIHostingController(
            rootView: GrammarZoomInlineView(
                text: "hola amigo",
                language: "es",
                messageID: "bubble-height-compact",
                allowCellularDownloads: true,
                packStore: store,
                inBubble: true,
                onExpandFull: {},
                onCollapse: {}
            )
            .frame(width: 344)
        )
        let fullChromeHost = UIHostingController(
            rootView: GrammarZoomInlineView(
                text: "hola amigo",
                language: "es",
                messageID: "bubble-height-chrome",
                allowCellularDownloads: true,
                packStore: store,
                inBubble: false,
                onExpandFull: {},
                onCollapse: {}
            )
            .frame(width: 344)
        )
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 844))
        window.rootViewController = compactHost
        window.makeKeyAndVisible()
        try await waitUntil {
            compactHost.view.layoutIfNeeded()
            return compactHost.sizeThatFits(in: CGSize(width: 344, height: CGFloat.greatestFiniteMagnitude)).height
                > 44
        }
        let compactHeight = compactHost.sizeThatFits(in: CGSize(width: 344, height: CGFloat.greatestFiniteMagnitude))
            .height
        window.rootViewController = fullChromeHost
        window.makeKeyAndVisible()
        try await waitUntil {
            fullChromeHost.view.layoutIfNeeded()
            return fullChromeHost.sizeThatFits(in: CGSize(width: 344, height: CGFloat.greatestFiniteMagnitude)).height
                > compactHeight + 70
        }
        let fullChromeHeight = fullChromeHost.sizeThatFits(
            in: CGSize(width: 344, height: CGFloat.greatestFiniteMagnitude)
        ).height
        XCTAssertGreaterThan(
            fullChromeHeight - compactHeight, 70,
            "inBubble: true (\(compactHeight)pt) must omit header, legend, and Full breakdown (\(fullChromeHeight)pt)"
        )
        window.isHidden = true
        window.rootViewController = nil
    }
}
