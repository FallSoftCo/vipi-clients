import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers
import VipiCore
import XCTest
@testable import Vipi

extension ShareTargetHardwareTests {
    private func makePCM16WavData(durationMs: Int, sampleRate: Int = 16_000) -> Data {
        let sampleCount = max(1, (sampleRate * durationMs) / 1_000)
        let dataBytes = UInt32(sampleCount * 2)
        let riffSize = UInt32(36) + dataBytes
        let byteRate = UInt32(sampleRate * 2)
        var out = Data()
        out.append(contentsOf: Array("RIFF".utf8))
        out.append(contentsOf: withUnsafeBytes(of: riffSize.littleEndian, Array.init))
        out.append(contentsOf: Array("WAVEfmt ".utf8))
        out.append(contentsOf: withUnsafeBytes(of: UInt32(16).littleEndian, Array.init))
        out.append(contentsOf: withUnsafeBytes(of: UInt16(1).littleEndian, Array.init))
        out.append(contentsOf: withUnsafeBytes(of: UInt16(1).littleEndian, Array.init))
        out.append(contentsOf: withUnsafeBytes(of: UInt32(sampleRate).littleEndian, Array.init))
        out.append(contentsOf: withUnsafeBytes(of: byteRate.littleEndian, Array.init))
        out.append(contentsOf: withUnsafeBytes(of: UInt16(2).littleEndian, Array.init))
        out.append(contentsOf: withUnsafeBytes(of: UInt16(16).littleEndian, Array.init))
        out.append(contentsOf: Array("data".utf8))
        out.append(contentsOf: withUnsafeBytes(of: dataBytes.littleEndian, Array.init))
        out.append(Data(repeating: 0, count: Int(dataBytes)))
        return out
    }

    private func makeExtensionItem(providers: [NSItemProvider]) -> NSExtensionItem {
        let item = NSExtensionItem()
        item.attachments = providers
        return item
    }

    // MARK: - 5. P0-2 / P1-1 / P2-1 ShareExtensionStager file:// Guard, Text Cap, FileProtection & Audio Duration

    func testShareExtensionStagerFileURLsTextBypassFileProtectionAndAudioDuration() async throws {
        let container = try makeTempDir("VipiStagerContainer")
        let sourceDir = try makeTempDir("VipiStagerSources")
        defer {
            try? FileManager.default.removeItem(at: container)
            try? FileManager.default.removeItem(at: sourceDir)
        }
        let signedInSnapshot = ShareTargetsSnapshot(
            isSignedIn: true, isGuest: false, updatedAtMs: 1_800_000_000_000, targets: [])

        // 5a. file:// URL registered via NSURL AND contentsOf local .pdf must NEVER be hijacked as .text
        let pdfBytes = Data("%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n".utf8)
        let pdfFile = sourceDir.appendingPathComponent("boarding-pass.pdf")
        try pdfBytes.write(to: pdfFile)
        let urlProvider = NSItemProvider(object: pdfFile as NSURL)
        let urlOutcome = try await ShareExtensionStager.stage(
            items: [makeExtensionItem(providers: [urlProvider])],
            snapshot: signedInSnapshot,
            containerURL: container
        )
        guard case .staged(let stagedPDF) = urlOutcome else {
            return XCTFail("Expected local file:// PDF to stage cleanly, got \(urlOutcome)")
        }
        XCTAssertEqual(stagedPDF.items.count, 1)
        XCTAssertEqual(stagedPDF.items[0].descriptor.kind, .file)
        XCTAssertEqual(stagedPDF.items[0].descriptor.mimeType, "application/pdf")
        XCTAssertNil(stagedPDF.items[0].descriptor.textOrURL, "file:// URL must never leak into textOrURL")
        let stagedBin = try XCTUnwrap(
            ShareInboxStore.stagedFileURL(shareID: stagedPDF.id, relativePath: "item-0.bin", containerURL: container))
        XCTAssertEqual(try Data(contentsOf: stagedBin), pdfBytes)

        // 5b. P1-1: Verify 0o600 / 0o700, FileProtectionType.complete, and isExcludedFromBackup == true
        let shareDir = try XCTUnwrap(ShareInboxStore.stagedDirectoryURL(id: stagedPDF.id, containerURL: container))
        let inboxDir = shareDir.deletingLastPathComponent()
        let manifestURL = shareDir.appendingPathComponent("manifest.json")
        for dirURL in [inboxDir, shareDir] {
            let attrs = try FileManager.default.attributesOfItem(atPath: dirURL.path)
            XCTAssertEqual((attrs[.posixPermissions] as? NSNumber)?.intValue, 0o700)
            XCTAssertEqual(attrs[.protectionKey] as? FileProtectionType, .complete)
            XCTAssertEqual(try dirURL.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup, true)
        }
        for fileURL in [stagedBin, manifestURL] {
            let attrs = try FileManager.default.attributesOfItem(atPath: fileURL.path)
            XCTAssertEqual((attrs[.posixPermissions] as? NSNumber)?.intValue, 0o600)
            XCTAssertEqual(attrs[.protectionKey] as? FileProtectionType, .complete)
            XCTAssertEqual(try fileURL.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup, true)
        }
        ShareExtensionStager.deleteStagedShare(id: stagedPDF.id, containerURL: container)

        // 5c. Local .txt file streams as .file (not inline .text), and local .html active markup is rejected
        let txtFile = sourceDir.appendingPathComponent("notes.txt")
        try Data("Meeting notes for Friday".utf8).write(to: txtFile)
        let txtProvider = try XCTUnwrap(NSItemProvider(contentsOf: txtFile))
        let txtOutcome = try await ShareExtensionStager.stage(
            items: [makeExtensionItem(providers: [txtProvider])],
            snapshot: signedInSnapshot,
            containerURL: container
        )
        guard case .staged(let stagedTxt) = txtOutcome else {
            return XCTFail("Expected local .txt file to stage as .file")
        }
        XCTAssertEqual(stagedTxt.items[0].descriptor.kind, .file)
        XCTAssertNotNil(stagedTxt.items[0].relativePath)
        ShareExtensionStager.deleteStagedShare(id: stagedTxt.id, containerURL: container)

        let htmlFile = sourceDir.appendingPathComponent("trap.html")
        try Data("<!DOCTYPE html><html><script>alert(1)</script></html>".utf8).write(to: htmlFile)
        let htmlProvider = try XCTUnwrap(NSItemProvider(contentsOf: htmlFile))
        let htmlOutcome = try await ShareExtensionStager.stage(
            items: [makeExtensionItem(providers: [htmlProvider])],
            snapshot: signedInSnapshot,
            containerURL: container
        )
        XCTAssertEqual(htmlOutcome, .rejected("unsupported"))

        // 5d. Oversized (> 64 KiB) inline plainText is capped in loadTextOrURL and routed via file streaming
        let bigInline = String(repeating: "A", count: ShareExtensionStager.maxInlineTextBytes + 2_048)
        let bigTextProvider = NSItemProvider(object: bigInline as NSString)
        let inlineLoaded = await ShareExtensionStager.loadTextOrURL(provider: bigTextProvider)
        XCTAssertNil(inlineLoaded, "Inline loadTextOrURL must reject > 64 KiB payloads")
        let bigStaged = try await ShareExtensionStager.stage(
            items: [makeExtensionItem(providers: [bigTextProvider])],
            snapshot: signedInSnapshot,
            containerURL: container
        )
        guard case .staged(let bigManifest) = bigStaged else {
            return XCTFail("Expected > 64 KiB text to fall back to chunked .file staging")
        }
        XCTAssertEqual(bigManifest.items[0].descriptor.kind, .file)
        ShareExtensionStager.deleteStagedShare(id: bigManifest.id, containerURL: container)

        // 5e. P2-1: Bounded audio duration extraction unlocks .customSoundCandidate for <= 5s audio clips
        let wavFile = sourceDir.appendingPathComponent("chime.wav")
        try makePCM16WavData(durationMs: 2_000).write(to: wavFile)
        let wavProvider = try XCTUnwrap(NSItemProvider(contentsOf: wavFile))
        let wavOutcome = try await ShareExtensionStager.stage(
            items: [makeExtensionItem(providers: [wavProvider])],
            snapshot: signedInSnapshot,
            containerURL: container
        )
        guard case .staged(let wavManifest) = wavOutcome else {
            return XCTFail("Expected <= 5s WAV clip to stage cleanly")
        }
        let dur = try XCTUnwrap(wavManifest.items[0].descriptor.durationMs)
        XCTAssertTrue((1_850...2_150).contains(dur), "Expected ~2000ms audio duration, got \(dur)")
        let wavRouting = ShareTargetCore.routeShare(
            items: wavManifest.items.map(\.descriptor), isGuest: false, isSignedIn: true)
        XCTAssertEqual(wavRouting.primaryDestination, .customSoundCandidate)
        ShareExtensionStager.deleteStagedShare(id: wavManifest.id, containerURL: container)
    }

    // MARK: - 6. P0-7 Pre-Write Gates, Two-Phase Commit, Cancel Cleanup, Orphan Sweep & No Double Sheet

    func testTwoPhaseCommitCancelOrphanSweepSignedOutGuestPreWriteGateAndNoDoubleSheet() async throws {
        let container = try makeTempDir("VipiTwoPhase")
        let sourceDir = try makeTempDir("VipiTwoPhaseSrc")
        let suiteName = "co.fallsoft.vipi.test.share.\(UUID().uuidString.lowercased())"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            defaults.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: container)
            try? FileManager.default.removeItem(at: sourceDir)
        }

        let pdfFile = sourceDir.appendingPathComponent("report.pdf")
        try Data("%PDF-1.7\nhello\n%%EOF\n".utf8).write(to: pdfFile)
        let inboxDir = container.appendingPathComponent("inbox", isDirectory: true)

        // 6a. Signed-out & Guest media rejected BEFORE creating inbox/<shareID> or writing plaintext bytes
        let signedOutSnap = ShareTargetsSnapshot(isSignedIn: false, isGuest: false, updatedAtMs: 1, targets: [])
        let outSignedOut = try await ShareExtensionStager.stage(
            items: [makeExtensionItem(providers: [try XCTUnwrap(NSItemProvider(contentsOf: pdfFile))])],
            snapshot: signedOutSnap,
            containerURL: container
        )
        XCTAssertEqual(outSignedOut, .rejected("signed_out"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: inboxDir.path))

        let guestSnap = ShareTargetsSnapshot(isSignedIn: true, isGuest: true, updatedAtMs: 1, targets: [])
        let outGuest = try await ShareExtensionStager.stage(
            items: [makeExtensionItem(providers: [try XCTUnwrap(NSItemProvider(contentsOf: pdfFile))])],
            snapshot: guestSnap,
            containerURL: container
        )
        XCTAssertEqual(outGuest, .rejected("guest_media_not_allowed"))
        XCTAssertFalse(FileManager.default.fileExists(atPath: inboxDir.path))

        // 6b. Uncommitted staged share is invisible to loadPendingShares/loadShare and deleted on Cancel
        let authSnap = ShareTargetsSnapshot(isSignedIn: true, isGuest: false, updatedAtMs: 1, targets: [])
        let stagedOutcome = try await ShareExtensionStager.stage(
            items: [makeExtensionItem(providers: [NSItemProvider(object: "Hola mundo" as NSString)])],
            snapshot: authSnap,
            containerURL: container
        )
        guard case .staged(let uncommitted) = stagedOutcome else {
            return XCTFail("Expected staged uncommitted text share")
        }
        XCTAssertTrue(ShareInboxStore.loadPendingShares(containerURL: container).isEmpty)
        XCTAssertNil(ShareInboxStore.loadShare(id: uncommitted.id, containerURL: container))
        let uncommittedDir = try XCTUnwrap(
            ShareInboxStore.stagedDirectoryURL(id: uncommitted.id, containerURL: container))
        XCTAssertTrue(FileManager.default.fileExists(atPath: uncommittedDir.path))
        ShareExtensionStager.deleteStagedShare(id: uncommitted.id, containerURL: container)
        XCTAssertFalse(FileManager.default.fileExists(atPath: uncommittedDir.path))

        // 6c. Orphaned uncommitted staging dir >= 60s old is swept; active < 60s uncommitted dir is kept
        let nowMs: Int64 = 1_800_000_100_000
        let staleUncommittedID = UUID().uuidString.lowercased()
        let freshUncommittedID = UUID().uuidString.lowercased()
        let staleManifest = StagedShareManifest(
            id: staleUncommittedID, createdAtMs: nowMs - 65_000, selectedTargetID: nil, items: []
        )
        let freshManifest = StagedShareManifest(
            id: freshUncommittedID, createdAtMs: nowMs - 10_000, selectedTargetID: nil, items: []
        )
        _ = try stageManifest(in: container, manifest: staleManifest, committed: false)
        _ = try stageManifest(in: container, manifest: freshManifest, committed: false)
        let swept = ShareInboxStore.sweepExpiredShares(nowMs: nowMs, containerURL: container)
        XCTAssertEqual(swept, 1)
        let staleDir = try XCTUnwrap(
            ShareInboxStore.stagedDirectoryURL(id: staleUncommittedID, containerURL: container)
        )
        let freshDir = try XCTUnwrap(
            ShareInboxStore.stagedDirectoryURL(id: freshUncommittedID, containerURL: container)
        )
        XCTAssertFalse(FileManager.default.fileExists(atPath: staleDir.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: freshDir.path))
        ShareInboxStore.deleteShare(id: freshUncommittedID, containerURL: container)

        // 6d. Committed share with selectedTargetID executes directly in AppState without presenting pendingShare
        let directOutcome = try await ShareExtensionStager.stage(
            items: [makeExtensionItem(providers: [NSItemProvider(object: "Buenas tardes" as NSString)])],
            snapshot: authSnap,
            containerURL: container
        )
        guard case .staged(let stagedForCommit) = directOutcome else {
            return XCTFail("Expected staged text share")
        }
        let committed = try ShareExtensionStager.commitShare(
            stagedForCommit,
            targetID: "me",
            etiquette: .sendNow,
            destination: .translateGrammar,
            containerURL: container
        )
        XCTAssertEqual(ShareInboxStore.loadPendingShares(containerURL: container).map(\.id), [committed.id])

        let appState = AppState(defaults: defaults)
        appState.isAuthenticated = true
        let shareURL = try XCTUnwrap(URL(string: "co.fallsoft.vipi://share/\(committed.id)"))
        XCTAssertTrue(
            appState.acceptIncomingShareURL(
                shareURL, deletionActive: false, isSignedIn: true, isGuest: false, containerURL: container)
        )
        XCTAssertNil(appState.pendingShare, "Committed share with target must NOT re-open ShareDestinationSheet")
        XCTAssertEqual(appState.shareCoordinator.activeTranslateGrammar?.text, "Buenas tardes")
        appState.shareCoordinator.dismissTranslateGrammar()
        ShareInboxStore.deleteShare(id: committed.id, containerURL: container)
    }

    // MARK: - 7. P0-8 CFBundleDocumentTypes ("Open in Vipi") Documents/Inbox Import, Delete & Sweep

    func testDocumentsInboxOpenInVipiImmediateDeleteRejectionAndSweep() async throws {
        let container = try makeTempDir("VipiOpenInContainer")
        let fakeHome = try makeTempDir("VipiFakeHome")
        let docsDir = fakeHome.appendingPathComponent("Documents", isDirectory: true)
        let inboxDir = docsDir.appendingPathComponent("Inbox", isDirectory: true)
        try FileManager.default.createDirectory(at: inboxDir, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.test.openin.\(UUID().uuidString.lowercased())"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            defaults.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: container)
            try? FileManager.default.removeItem(at: fakeHome)
        }

        let appState = AppState(defaults: defaults)
        appState.isAuthenticated = true

        // 7a. Valid PDF in Documents/Inbox -> staged into pendingShare & Inbox copy deleted immediately
        let incomingPDF = inboxDir.appendingPathComponent("Itinerary.pdf")
        try Data("%PDF-1.7\n<< /Type /Catalog >>\n%%EOF\n".utf8).write(to: incomingPDF)
        let handled = await appState.handleIncomingFileURL(
            incomingPDF,
            deletionActive: false,
            isSignedIn: true,
            isGuest: false,
            containerURL: container,
            documentsDirectory: docsDir
        )
        XCTAssertTrue(handled)
        XCTAssertFalse(
            FileManager.default.fileExists(atPath: incomingPDF.path),
            "Documents/Inbox copy MUST be deleted immediately on import"
        )
        let pending = try XCTUnwrap(appState.pendingShare)
        XCTAssertNil(pending.selectedTargetID)
        XCTAssertEqual(pending.items.first?.descriptor.filename, "Itinerary.pdf")
        XCTAssertEqual(pending.items.first?.descriptor.mimeType, "application/pdf")
        appState.pendingShare = nil
        ShareInboxStore.deleteShare(id: pending.id, containerURL: container)

        // 7b. Executable disguised as PDF in Documents/Inbox -> rejected with notice AND Inbox copy still deleted!
        let evilInboxFile = inboxDir.appendingPathComponent("invoice.pdf")
        try Data([0x4D, 0x5A, 0x90, 0x00, 0x03, 0x00]).write(to: evilInboxFile)
        _ = await appState.handleIncomingFileURL(
            evilInboxFile,
            deletionActive: false,
            isSignedIn: true,
            isGuest: false,
            containerURL: container,
            documentsDirectory: docsDir
        )
        XCTAssertFalse(
            FileManager.default.fileExists(atPath: evilInboxFile.path),
            "Rejected Documents/Inbox copy MUST still be deleted immediately"
        )
        XCTAssertNil(appState.pendingShare)
        XCTAssertNotNil(appState.shareCoordinator.activeNotice)
        XCTAssertTrue(ShareInboxStore.loadPendingShares(containerURL: container).isEmpty)

        // 7c. sweepDocumentsInbox cleans orphaned files left by OS crashes
        try FileManager.default.createDirectory(at: inboxDir, withIntermediateDirectories: true)
        try Data("orphan1".utf8).write(to: inboxDir.appendingPathComponent("a.txt"))
        try Data("orphan2".utf8).write(to: inboxDir.appendingPathComponent("b.pdf"))
        XCTAssertEqual(ShareInboxStore.sweepDocumentsInbox(documentsDirectory: docsDir), 2)
        XCTAssertFalse(FileManager.default.fileExists(atPath: inboxDir.path))
    }

    // MARK: - 8. P0-4 / P0-5 / P1-3 / P1-4 changedIdentities, .nextOpenWindow, ENCRYPTED_FILE EXIF & File Drawer

    func testChangedIdentitiesNextOpenWindowEncryptedFileExifStripAndFileDrawer() async throws {
        let root = try makeTempDir("VipiShareP0P1")
        let account = UUID()
        let vaultDir = root.appendingPathComponent("vault", isDirectory: true)
        let vault = try MessageVault(account: account, directory: vaultDir)
        defer {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: root)
        }

        // 8a. P1-4: changedIdentities excluded from ShareRosterExporter.buildTrustedTargets
        let trustedPeer = UUID()
        let changedThreadPeer = UUID()
        let changedContactPeer = UUID()
        let contacts: [UUID: ChatProfile] = [
            trustedPeer: ChatProfile(id: trustedPeer, username: "alice", display_name: "Alice"),
            changedThreadPeer: ChatProfile(id: changedThreadPeer, username: "mallory", display_name: "Mallory"),
            changedContactPeer: ChatProfile(id: changedContactPeer, username: "eve", display_name: "Eve")
        ]
        let okItem = ChatItem(
            id: UUID(), peer: trustedPeer, text: "ok",
            createdAt: 2_000, outgoing: true, state: "accepted", cursor: "1"
        )
        let keyItem = ChatItem(
            id: UUID(), peer: changedThreadPeer, text: "key!",
            createdAt: 3_000, outgoing: true, state: "accepted", cursor: "2"
        )
        let threads = [
            ChatThread(peer: trustedPeer, latest: okItem, unread: 0),
            ChatThread(peer: changedThreadPeer, latest: keyItem, unread: 0)
        ]
        let roster = ShareRosterExporter.buildTrustedTargets(
            accountID: account,
            threads: threads,
            contacts: contacts,
            importedPeers: [:],
            acceptedPeers: [trustedPeer, changedThreadPeer, changedContactPeer],
            pendingRequestPeers: [],
            blockedPeers: [],
            changedIdentities: [changedThreadPeer, changedContactPeer],
            groups: [],
            isGuestAccount: false,
            meDisplayName: "Me"
        )
        XCTAssertEqual(roster.map(\.id), ["me", trustedPeer.uuidString.lowercased()])

        // 8b. P1-3: .nextOpenWindow resolves to .defer(.nextOpen) with active peer routine hint, or .silent fallback
        let nowMs: Int64 = 1_800_000_000_000
        let activeHint = PeerRoutineHint(
            revision: 5,
            enabled: true,
            tz: "America/New_York",
            windows: [RoutineHintWindow(kind: .downtime, days: 0x7F, startMin: 1320, endMin: 420)]
        )
        let deferred = ShareHostCoordinator.resolveDirectEtiquette(
            mode: .nextOpenWindow,
            nowMs: nowMs,
            senderTz: "UTC",
            peerRoutineHint: activeHint,
            peerTimezoneID: "America/New_York"
        )
        XCTAssertFalse(deferred.silent)
        XCTAssertEqual(deferred.payload?.mode, .defer)
        XCTAssertEqual(deferred.payload?.bucket, .nextOpen)
        XCTAssertEqual(deferred.payload?.targetTz, "America/New_York")
        XCTAssertGreaterThan(try XCTUnwrap(deferred.payload?.deliverAlertAtMs), nowMs)

        let silentFallback = ShareHostCoordinator.resolveDirectEtiquette(
            mode: .nextOpenWindow,
            nowMs: nowMs,
            senderTz: "UTC",
            peerRoutineHint: nil,
            peerTimezoneID: nil
        )
        XCTAssertTrue(silentFallback.silent, "Missing peer routine hint must fall back to silent, never loud push")
        XCTAssertEqual(silentFallback.payload, EtiquettePayload(mode: .silent))
        XCTAssertEqual(
            ShareHostCoordinator.resolveGroupEtiquette(mode: .nextOpenWindow, isGroupV2: true).payload?.mode,
            .defer
        )
        XCTAssertTrue(ShareHostCoordinator.resolveGroupEtiquette(mode: .nextOpenWindow, isGroupV2: false).silent)

        // 8c. P0-5: Image prepared via AttachmentKind.file (ENCRYPTED_FILE / mixed batch) MUST strip EXIF GPS & TIFF
        let repository = try AttachmentRepository(account: account, directory: root)
        let gpsJPEG = root.appendingPathComponent("vacation-gps.jpg")
        try writeJPEGWithExifGPS(to: gpsJPEG)
        let encryptedFileImage = try await repository.prepare(
            source: gpsJPEG,
            kind: .file,
            displayFilename: "vacation-gps.jpg",
            declaredMime: "image/jpeg"
        )
        XCTAssertEqual(encryptedFileImage.kind, .file)
        XCTAssertEqual(encryptedFileImage.filename, "vacation-gps.jpg")
        XCTAssertEqual(encryptedFileImage.contentType, "image/jpeg")
        let decryptedFileImage = root.appendingPathComponent("decrypted-file-image.jpg")
        _ = try await MediaCryptography.shared.open(
            source: repository.ciphertext(encryptedFileImage.original),
            destination: decryptedFileImage,
            key: encryptedFileImage.key,
            attachment: encryptedFileImage.id,
            part: encryptedFileImage.original
        )
        let imgSource = try XCTUnwrap(CGImageSourceCreateWithURL(decryptedFileImage as CFURL, nil))
        let imgProps = try XCTUnwrap(CGImageSourceCopyPropertiesAtIndex(imgSource, 0, nil) as? [CFString: Any])
        XCTAssertNil(imgProps[kCGImagePropertyGPSDictionary], "ENCRYPTED_FILE image MUST strip {GPS} EXIF dictionary")
        if let tiff = imgProps[kCGImagePropertyTIFFDictionary] as? [CFString: Any] {
            XCTAssertNil(tiff[kCGImagePropertyTIFFMake])
            XCTAssertNil(tiff[kCGImagePropertyTIFFModel])
        }

        // 8d. P0-4: Safe QuickLook preview blocks active HTML/scripts & ChatMediaDrawerStore indexes .file
        let htmlDisguised = root.appendingPathComponent("decrypted-active.pdf")
        try Data("<html><script>fetch('https://evil.example')</script></html>".utf8).write(to: htmlDisguised)
        XCTAssertThrowsError(
            try EncryptedFilePreviewHelper.stageVerifiedPreviewFile(
                decryptedURL: htmlDisguised, manifest: encryptedFileImage, tempRoot: root)
        )

        let groupID = UUID()
        let groupMsgID = UUID()
        let pdfBytes = Data("%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF\n".utf8)
        let pdfSrc = root.appendingPathComponent("slides.pdf")
        try pdfBytes.write(to: pdfSrc)
        let pdfManifest = try await repository.prepare(
            source: pdfSrc, kind: .file, displayFilename: "slides.pdf", declaredMime: "application/pdf")
        let groupMsg = GroupMessage(
            id: groupMsgID, groupID: groupID, epoch: 1, membershipRevision: 1, sender: account,
            text: "slides.pdf", createdAt: nowMs, delivery: .accepted, attachments: [pdfManifest]
        )
        try vault.transaction {
            try vault.put(
                "group-message",
                "\(groupID.uuidString.lowercased())/\(groupMsgID.uuidString.lowercased())",
                JSONEncoder().encode(groupMsg)
            )
            _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault, peer: trustedPeer, messageID: UUID(), text: "slides.pdf",
                createdAt: nowMs, outgoing: true, attachments: [pdfManifest], features: nil
            )
            _ = try ChatMediaDrawerStore.indexGroupMessageInTransaction(vault, message: groupMsg)
        }
        XCTAssertEqual(try ChatMediaDrawerStore.loadCounts(vault, ref: .direct(trustedPeer))[.files], 1)
        XCTAssertEqual(try ChatMediaDrawerStore.loadCounts(vault, ref: .group(groupID))[.files], 1)
        let groupFilesPage = try ChatMediaDrawerStore.loadPage(vault, ref: .group(groupID), bucket: .files)
        XCTAssertEqual(groupFilesPage.entries.first?.title, "slides.pdf")
        XCTAssertEqual(groupFilesPage.entries.first?.serviceLabel, "application/pdf")
        let resolvedGroupManifest = ChatMediaDrawerStore.attachmentManifest(
            vault, ref: .group(groupID), messageID: groupMsgID, attachmentID: pdfManifest.id)
        XCTAssertEqual(resolvedGroupManifest, pdfManifest)
    }
}
