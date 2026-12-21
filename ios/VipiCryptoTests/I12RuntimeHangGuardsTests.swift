import CoreGraphics
import CoreMedia
import Foundation
import os
import UIKit
import VipiCore
import XCTest

@testable import Vipi

final class I12RuntimeHangGuardsTests: XCTestCase {
    private actor AsyncGate {
        private var enteredContinuation: CheckedContinuation<Void, Never>?
        private var releaseContinuation: CheckedContinuation<Void, Never>?
        private var didEnter = false
        private var isReleased = false

        func enterAndWait() async {
            didEnter = true
            enteredContinuation?.resume()
            enteredContinuation = nil
            if isReleased { return }
            await withCheckedContinuation { continuation in
                releaseContinuation = continuation
            }
        }

        func waitUntilEntered() async {
            if didEnter { return }
            await withCheckedContinuation { continuation in
                enteredContinuation = continuation
            }
        }

        func release() {
            isReleased = true
            releaseContinuation?.resume()
            releaseContinuation = nil
        }
    }

    private struct BilingualStubEngine: VoiceNoteTranscriptEngine {
        func capability(for languageCode: String) async -> VoiceTranscriptCapability {
            let base = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
            guard base == "es" || base == "en" else { return .unavailable(reason: .languageUnsupported) }
            return .availableOffline(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                localeIdentifier: base == "es" ? "es-ES" : "en-US",
                maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
            )
        }

        func transcribe(
            audioURL: URL,
            languageCode: String,
            audioDurationMs: Int64
        ) async throws -> VoiceTranscriptMetadata {
            let base = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
            let text = base == "es" ? "Hola amigo" : "Good morning"
            return VoiceTranscriptMetadata(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                languageCode: base,
                localeIdentifier: base == "es" ? "es-ES" : "en-US",
                audioDurationMs: audioDurationMs,
                segments: [VoiceTranscriptSegment(index: 0, text: text, startMs: 0, durationMs: 500)],
                fullText: text,
                generatedAtEpochMs: 1_765_500_000_000
            )
        }
    }

    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "\(prefix)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func renderTextImage(text: String) throws -> CGImage {
        let size = CGSize(width: 640, height: 220)
        let renderer = UIGraphicsImageRenderer(size: size)
        let image = renderer.image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(origin: .zero, size: size))
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.boldSystemFont(ofSize: 64),
                .foregroundColor: UIColor.black
            ]
            (text as NSString).draw(at: CGPoint(x: 40, y: 70), withAttributes: attrs)
        }
        guard let cgImage = image.cgImage else {
            throw NSError(domain: "I12RuntimeHangGuardsTests", code: 1)
        }
        return cgImage
    }

    @MainActor private static func waitUntil(
        timeoutSeconds: TimeInterval = 4.0,
        _ condition: @MainActor () -> Bool
    ) async throws {
        let deadline = ContinuousClock.now + .milliseconds(Int64((timeoutSeconds * 1000).rounded()))
        while !condition() {
            if ContinuousClock.now >= deadline {
                XCTFail("Timed out waiting for condition")
                throw NSError(domain: "I12RuntimeHangGuardsTests", code: 2)
            }
            try await Task.sleep(for: .milliseconds(15))
        }
    }

    // MARK: - 1. MainThreadHangWatchdog (real DispatchQueue.main stall + bounding + stop)

    func testWatchdogDetectsReal350msMainThreadStallAndStopsCleanly() async throws {
        let detected = expectation(description: "Watchdog reports >= 250ms main-thread stall")
        detected.assertForOverFulfill = false
        let firedCount = OSAllocatedUnfairLock(initialState: 0)
        let watchdog = MainThreadHangWatchdog(
            thresholdMs: 250,
            pollIntervalMs: 30,
            capacity: 4,
            targetQueue: .main
        ) { event in
            if event.durationMs >= 250 {
                let isFirst = firedCount.withLock { count -> Bool in
                    count += 1
                    return count == 1
                }
                if isFirst { detected.fulfill() }
            }
        }
        watchdog.start()
        defer { watchdog.stop() }

        // Allow an initial healthy ping to round-trip before inducing the stall.
        try await Task.sleep(for: .milliseconds(60))
        XCTAssertEqual(watchdog.totalHangCount, 0)

        DispatchQueue.main.async {
            Thread.sleep(forTimeInterval: 0.35)
        }

        await fulfillment(of: [detected], timeout: 3.0)
        // Wait for the main queue to finish sleeping and execute completePing.
        try await Task.sleep(for: .milliseconds(450))
        await MainActor.run { _ = () }

        XCTAssertEqual(watchdog.totalHangCount, 1)
        XCTAssertEqual(watchdog.recordedHangs.count, 1)
        XCTAssertGreaterThanOrEqual(watchdog.recordedHangs[0].durationMs, 250)

        // Stopping the watchdog must prevent recording any subsequent stall.
        watchdog.stop()
        XCTAssertFalse(watchdog.isRunning)
        DispatchQueue.main.async {
            Thread.sleep(forTimeInterval: 0.35)
        }
        try await Task.sleep(for: .milliseconds(500))
        await MainActor.run { _ = () }
        XCTAssertEqual(watchdog.totalHangCount, 1)
    }

    func testWatchdogRingBufferBoundsCapacity() async throws {
        let queue = DispatchQueue(label: "co.fallsoft.vipi.test.hang-ring")
        let watchdog = MainThreadHangWatchdog(
            thresholdMs: 30,
            pollIntervalMs: 10,
            capacity: 2,
            targetQueue: queue
        )
        watchdog.start()
        defer { watchdog.stop() }

        for _ in 0..<3 {
            let done = expectation(description: "stall done")
            queue.async {
                Thread.sleep(forTimeInterval: 0.08)
                done.fulfill()
            }
            await fulfillment(of: [done], timeout: 2.0)
            try await Task.sleep(for: .milliseconds(50))
        }

        XCTAssertGreaterThanOrEqual(watchdog.totalHangCount, 3)
        XCTAssertEqual(watchdog.recordedHangs.count, 2)
        XCTAssertTrue(watchdog.recordedHangs.allSatisfy { $0.durationMs >= 30 })

        watchdog.resetRecords()
        XCTAssertEqual(watchdog.totalHangCount, 0)
        XCTAssertTrue(watchdog.recordedHangs.isEmpty)
    }

    // MARK: - 2. Off-Main Guard & Thread-Safe VipiTrustRoot Test Hook

    func testMainThreadGuardSucceedsOffMainAndTrustRootHookIsThreadSafe() async {
        let ranOffMain = await withCheckedContinuation { (continuation: CheckedContinuation<Bool, Never>) in
            DispatchQueue.global(qos: .userInitiated).async {
                MainThreadGuard.assertOffMainThread("I12RuntimeHangGuardsTests.background")
                continuation.resume(returning: !Thread.isMainThread)
            }
        }
        XCTAssertTrue(ranOffMain)

        let original = VipiTrustRoot.testExtraPublicKeyBase64
        defer { VipiTrustRoot.testExtraPublicKeyBase64 = original }
        await withTaskGroup(of: Void.self) { group in
            for i in 0..<24 {
                group.addTask {
                    VipiTrustRoot.testExtraPublicKeyBase64 = (i % 2 == 0) ? "key-\(i)" : nil
                    _ = VipiTrustRoot.testExtraPublicKeyBase64
                }
            }
        }
        VipiTrustRoot.testExtraPublicKeyBase64 = nil
        XCTAssertNil(VipiTrustRoot.testExtraPublicKeyBase64)
    }

    // MARK: - 3. I11b Follow-Up: Non-Finite CMTime Safety

    func testAppleOfflineVoiceTranscriberHandlesNonFiniteCMTimeWithoutCrashing() {
        XCTAssertEqual(AppleOfflineVoiceTranscriber.safeTimeMilliseconds(.invalid), 0)
        XCTAssertEqual(AppleOfflineVoiceTranscriber.safeTimeMilliseconds(.indefinite), 0)
        XCTAssertEqual(AppleOfflineVoiceTranscriber.safeTimeMilliseconds(.positiveInfinity), 0)
        XCTAssertEqual(AppleOfflineVoiceTranscriber.safeTimeMilliseconds(.negativeInfinity), 0)
        XCTAssertEqual(
            AppleOfflineVoiceTranscriber.safeTimeMilliseconds(CMTime(seconds: -2.5, preferredTimescale: 600)), 0)
        XCTAssertEqual(
            AppleOfflineVoiceTranscriber.safeTimeMilliseconds(CMTime(seconds: 0, preferredTimescale: 600)), 0)
        XCTAssertEqual(
            AppleOfflineVoiceTranscriber.safeTimeMilliseconds(CMTime(seconds: 12.3456, preferredTimescale: 600)),
            12_345
        )
        XCTAssertEqual(
            AppleOfflineVoiceTranscriber.safeTimeMilliseconds(CMTime(seconds: 1e25, preferredTimescale: 1)),
            0
        )
        XCTAssertEqual(
            AppleOfflineVoiceTranscriber.safeTimeMilliseconds(CMTime(value: Int64.max, timescale: 1)),
            Int64.max / 2
        )
    }

    // MARK: - 4. I11b Follow-Up: NotificationEnvelope DM Sender Precedence & Bidi Fallthrough

    func testNotificationEnvelopeDMPrefersServerDisplayNameAndSkipsBlankBidiContact() throws {
        let account = UUID()
        let peer = UUID()
        let peerKey = peer.uuidString.lowercased()
        let root = try makeTempDir("i12-notif-sender")
        let vault = try MessageVault(account: account, directory: root)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        // Case 1: No contact -> serverDisplayName beats sealed-sender-name.
        try vault.transaction {
            try vault.put("sealed-sender-name", peerKey, Data("Sealed Mallory".utf8))
        }
        XCTAssertEqual(
            try vault.readTransaction {
                try NotificationEnvelope.resolveDisplaySender(
                    vault: vault, peerKey: peerKey, serverDisplayName: "Server Alice")
            },
            "Server Alice"
        )

        // Case 2: Bidi/whitespace-only storedContact falls through to serverDisplayName.
        struct ContactRecord: Encodable { let display_name: String }
        try vault.transaction {
            try vault.put(
                "contact", peerKey,
                JSONEncoder().encode(ContactRecord(display_name: " \u{202E}\u{2066}\u{200F}\n\t ")))
        }
        XCTAssertEqual(
            try vault.readTransaction {
                try NotificationEnvelope.resolveDisplaySender(
                    vault: vault, peerKey: peerKey, serverDisplayName: "Server Bob")
            },
            "Server Bob"
        )

        // Case 3: Both storedContact and serverDisplayName blank/bidi -> falls through to sealed-sender-name.
        XCTAssertEqual(
            try vault.readTransaction {
                try NotificationEnvelope.resolveDisplaySender(
                    vault: vault, peerKey: peerKey, serverDisplayName: "\u{200E}   \u{2067}")
            },
            "Sealed Mallory"
        )

        // Case 4: All three blank/bidi -> localized fallback.
        try vault.transaction {
            try vault.put("sealed-sender-name", peerKey, Data("\u{202A} \u{202C}".utf8))
        }
        XCTAssertEqual(
            try vault.readTransaction {
                try NotificationEnvelope.resolveDisplaySender(
                    vault: vault, peerKey: peerKey, serverDisplayName: "   ")
            },
            String(localized: "New conversation")
        )

        // Case 5: Valid storedContact wins over both serverDisplayName and sealed-sender-name.
        try vault.transaction {
            try vault.put("contact", peerKey, JSONEncoder().encode(ContactRecord(display_name: "Saved Friend")))
            try vault.put("sealed-sender-name", peerKey, Data("Sealed Mallory".utf8))
        }
        XCTAssertEqual(
            try vault.readTransaction {
                try NotificationEnvelope.resolveDisplaySender(
                    vault: vault, peerKey: peerKey, serverDisplayName: "Server Alice")
            },
            "Saved Friend"
        )
    }

    // MARK: - 5. I11b Follow-Up: Stale Cancelled translateIfNeeded Cannot Overwrite Newer State

    @MainActor func testVoiceNoteTranscriptControllerStaleCancelledTranslateTaskCannotOverwriteNewerState()
        async throws
    {
        let root = try makeTempDir("i12-tx-stale-translate")
        defer { try? FileManager.default.removeItem(at: root) }
        let esAudio = root.appendingPathComponent("es.m4a")
        let enAudio = root.appendingPathComponent("en.m4a")
        try Data([1, 2, 3, 4]).write(to: esAudio)
        try Data([5, 6, 7, 8]).write(to: enAudio)

        let esGate = AsyncGate()
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            nativeTranslation: { text, pair in
                if pair.source == "es" && pair.target == "en" {
                    await esGate.enterAndWait()
                    throw NSError(domain: "StaleTranslationFailure", code: 77)
                }
                if pair.source == "en" && pair.target == "es" {
                    return "Buenos días"
                }
                return text
            }
        )
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { immersion.close() }

        let controller = VoiceNoteTranscriptController(
            attachmentID: UUID().uuidString.lowercased(),
            languageCode: "es",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: true,
            isEnabled: true,
            vault: nil,
            immersion: immersion,
            engine: BilingualStubEngine(),
            coordinator: VoiceTranscriptCoordinator()
        )
        await controller.evaluateCapability()
        controller.toggleExpanded { esAudio }

        await esGate.waitUntilEntered()
        XCTAssertEqual(controller.translationState, .translating)

        // Switching spoken language cancels the stale es->en translation and completes en->es.
        controller.switchSpokenLanguage { enAudio }
        try await Self.waitUntil {
            if case .ready(let text, let dest, _) = controller.translationState {
                return text == "Buenos días" && dest == "es"
            }
            return false
        }

        // Release the stale es->en failure; it must NOT overwrite the newer .ready state.
        await esGate.release()
        try await Task.sleep(for: .milliseconds(120))
        XCTAssertEqual(
            controller.translationState,
            .ready(text: "Buenos días", destinationLanguage: "es", reading: nil)
        )

        // Second check: stale CancellationError must NOT clobber a newer .translating state back to .idle.
        let cancelGate = AsyncGate()
        let secondGate = AsyncGate()
        let cancelImmersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            nativeTranslation: { text, pair in
                if pair.source == "es" && pair.target == "en" {
                    await cancelGate.enterAndWait()
                    throw CancellationError()
                }
                await secondGate.enterAndWait()
                return "Buenos días 2"
            }
        )
        await cancelImmersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { cancelImmersion.close() }

        let controller2 = VoiceNoteTranscriptController(
            attachmentID: UUID().uuidString.lowercased(),
            languageCode: "es",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: true,
            isEnabled: true,
            vault: nil,
            immersion: cancelImmersion,
            engine: BilingualStubEngine(),
            coordinator: VoiceTranscriptCoordinator()
        )
        await controller2.evaluateCapability()
        controller2.toggleExpanded { esAudio }
        await cancelGate.waitUntilEntered()
        XCTAssertEqual(controller2.translationState, .translating)

        controller2.switchSpokenLanguage { enAudio }
        await secondGate.waitUntilEntered()
        XCTAssertEqual(controller2.translationState, .translating)

        await cancelGate.release()
        try await Task.sleep(for: .milliseconds(100))
        XCTAssertEqual(controller2.translationState, .translating)

        await secondGate.release()
        try await Self.waitUntil {
            controller2.translationState == .ready(text: "Buenos días 2", destinationLanguage: "es", reading: nil)
        }
    }

    // MARK: - 6. I11b Follow-Up: LocalPhotoVision isStopped() Checks

    func testLocalPhotoVisionIsStoppedAbortsScopedAccurateOCR() throws {
        let image = try renderTextImage(text: "EXIT OPEN CAFE")

        // Positive control: uncancelled run executes Vision OCR with recognitionLanguages populated.
        let active = LocalPhotoVision.runScopedAccurateOCR(
            in: image,
            practiceLanguage: "en",
            nativeLanguage: "es",
            supportedLanguagesOverride: ["en-US", "es-ES"],
            cancellationCheck: { false }
        )
        XCTAssertFalse(active.recognitionLanguages.isEmpty)

        // Stopped before start returns .empty (including empty recognitionLanguages).
        let stoppedImmediately = LocalPhotoVision.runScopedAccurateOCR(
            in: image,
            practiceLanguage: "en",
            nativeLanguage: "es",
            supportedLanguagesOverride: ["en-US", "es-ES"],
            cancellationCheck: { true }
        )
        XCTAssertEqual(stoppedImmediately, .empty)

        // Stopped mid-pipeline (after the initial pre-perform check) still returns .empty.
        let callCount = OSAllocatedUnfairLock(initialState: 0)
        let stoppedMidFlight = LocalPhotoVision.runScopedAccurateOCR(
            in: image,
            practiceLanguage: "en",
            nativeLanguage: "es",
            supportedLanguagesOverride: ["en-US", "es-ES"],
            cancellationCheck: {
                callCount.withLock { count in
                    count += 1
                    return count >= 3
                }
            }
        )
        XCTAssertEqual(stoppedMidFlight, .empty)
        XCTAssertGreaterThanOrEqual(callCount.withLock { $0 }, 3)
    }

    // MARK: - 7. View.body Purity: cachedLinkTitle Performs Zero Vault Transactions

    @MainActor func testCachedLinkTitleIsPureInMemoryAndPrepareUsesReadTransactionOffMain() async throws {
        let account = UUID()
        let root = try makeTempDir("i12-link-cache")
        let vault = try MessageVault(account: account, directory: root)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        let writer = ConversationImmersion(
            modelStatus: { _ in .installed },
            nativeTranslation: { _, _ in "Receta de café" }
        )
        writer.attachCache(vault)
        await writer.configure(pair: .init(source: "en", target: "es"), mode: .incremental)
        let saved = await writer.prepareLinkTitle(messageID: "link-i12", title: "Coffee Recipe")
        XCTAssertEqual(saved?.practiceText, "Receta de café")
        writer.close()

        let reopened = ConversationImmersion(
            modelStatus: { _ in .installed },
            nativeTranslation: { _, _ in
                XCTFail("Expected cache hit from MessageVault without re-translating")
                return ""
            }
        )
        reopened.attachCache(vault)
        await reopened.configure(pair: .init(source: "en", target: "es"), mode: .incremental)
        defer { reopened.close() }

        vault.debugResetTransactionCounts()
        // View.body lookups must perform zero SQLite reads or writes on memory misses.
        XCTAssertNil(reopened.cachedLinkTitle(messageID: "link-i12", title: "Coffee Recipe"))
        XCTAssertNil(reopened.cachedTranslation("Coffee Recipe", messageID: "link-i12"))
        XCTAssertEqual(vault.debugReadTransactionCount, 0)
        XCTAssertEqual(vault.debugWriteTransactionCount, 0)

        // prepareLinkTitle loads asynchronously via readTransaction (zero write transactions) and warms RAM.
        let loaded = await reopened.prepareLinkTitle(messageID: "link-i12", title: "Coffee Recipe")
        XCTAssertEqual(loaded?.practiceText, "Receta de café")
        XCTAssertGreaterThan(vault.debugReadTransactionCount, 0)
        XCTAssertEqual(vault.debugWriteTransactionCount, 0)
        XCTAssertEqual(
            reopened.cachedLinkTitle(messageID: "link-i12", title: "Coffee Recipe")?.practiceText,
            "Receta de café"
        )
    }
}
