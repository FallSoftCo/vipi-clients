import Foundation
import os
import VipiCore
import XCTest

@testable import Vipi

final class Rc6I19MainThreadAndViralInboxTests: XCTestCase {
    private func makeVault(account: UUID = UUID()) throws -> MessageVault {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(
            "rc6-i19-" + UUID().uuidString)
        let vault = try MessageVault(account: account, directory: root)
        addTeardownBlock {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        return vault
    }

    @MainActor
    func testColdRomanizedTranslatedMessageNeverBlocksMainThreadAndPublishesAsync() async throws {
        // Guarantee a cold IndicXlit cache so real lexicon decompression + CoreML load execute.
        IndicXlitNormalizer.evictActiveMemoryCaches()
        IndicXlitNormalizer.resetDebugLoadTelemetry()

        let sentence = "main to us par bharosa karta hoon"
        let expectedNative = "मैं तो उस पर भरोसा करता हूँ"
        let owner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { $0 == sentence ? "hi-Latn" : nil },
            nativeTranslation: { text, pair in
                if pair.source == "hi" && pair.target == "en" && text == expectedNative {
                    return "I trust him"
                }
                return text
            })
        defer { owner.close() }
        await owner.configure(pair: TranslationPair(source: "en", target: "hi"), mode: .fullMessages)
        let identity = owner.identity(messageID: "rc6-i19-cold-hi", text: sentence)

        struct WatchdogState: Sendable {
            var finished = false
            var pingCount = 0
            var maxMainBlockMs = 0.0
        }
        let state = OSAllocatedUnfairLock(initialState: WatchdogState())
        let watchdogTask = Task.detached(priority: .userInteractive) {
            while !state.withLock({ $0.finished }) {
                let sentAt = ProcessInfo.processInfo.systemUptime
                await MainActor.run {
                    let elapsedMs = (ProcessInfo.processInfo.systemUptime - sentAt) * 1_000.0
                    state.withLock {
                        if !$0.finished {
                            $0.pingCount += 1
                            if elapsedMs > $0.maxMainBlockMs {
                                $0.maxMainBlockMs = elapsedMs
                            }
                        }
                    }
                }
                try? await Task.sleep(for: .milliseconds(2))
            }
        }

        let start = ProcessInfo.processInfo.systemUptime
        let task = Task { @MainActor in
            await owner.translatedMessage(for: identity)
        }
        // Calling `translatedMessage(for:)` yields immediately instead of stalling the main actor.
        let initialYieldMs = (ProcessInfo.processInfo.systemUptime - start) * 1_000.0
        let rawResult = await task.value
        state.withLock { $0.finished = true }
        await watchdogTask.value

        let result = try XCTUnwrap(rawResult)
        XCTAssertEqual(result.practiceText, expectedNative)
        XCTAssertEqual(result.meaningText, "I trust him")
        XCTAssertEqual(owner.translations[identity]?.practiceText, expectedNative)

        let telemetry = IndicXlitNormalizer.debugLoadTelemetry.withLock { $0 }
        let watchdog = state.withLock { $0 }
        XCTAssertGreaterThanOrEqual(telemetry.lexiconLoadCount, 1)
        XCTAssertEqual(telemetry.lexiconLoadedOnMain, false)
        XCTAssertGreaterThanOrEqual(telemetry.modelLoadCount, 1)
        XCTAssertEqual(telemetry.modelLoadedOnMain, false)
        XCTAssertGreaterThan(watchdog.pingCount, 0)
        XCTAssertLessThan(initialYieldMs, 16.0)
        XCTAssertLessThan(watchdog.maxMainBlockMs, 16.0)
        print(
            String(
                format:
                    "RC6-I19 cold main-thread proof: initialYield=%.2fms maxMainBlock=%.2fms pings=%d lexiconOnMain=%@ modelOnMain=%@",
                initialYieldMs, watchdog.maxMainBlockMs, watchdog.pingCount,
                String(describing: telemetry.lexiconLoadedOnMain),
                String(describing: telemetry.modelLoadedOnMain)))
    }

    func testIndicXlitFastUTF8LexiconParserMatchesReferenceBitForBit() throws {
        let url = try XCTUnwrap(Bundle.main.url(forResource: "indic-lexicon.tsv", withExtension: "gz"))
        let gzData = try Data(contentsOf: url)
        let raw = try XCTUnwrap(SlavicGreekNormalizer.gunzip(gzData))

        let refStart = ProcessInfo.processInfo.systemUptime
        let text = try XCTUnwrap(String(data: raw, encoding: .utf8))
        var reference: [String: [String: Double]] = [:]
        text.enumerateLines { line, _ in
            let parts = line.split(separator: "\t", maxSplits: 2, omittingEmptySubsequences: false)
            guard parts.count == 3, let lp = Double(parts[2]) else { return }
            reference[String(parts[0]), default: [:]][String(parts[1])] = lp
        }
        let refMs = (ProcessInfo.processInfo.systemUptime - refStart) * 1_000.0

        let fastStart = ProcessInfo.processInfo.systemUptime
        let fast = try XCTUnwrap(IndicXlitNormalizer.parseLexiconTSV(raw))
        let fastMs = (ProcessInfo.processInfo.systemUptime - fastStart) * 1_000.0

        XCTAssertEqual(Set(fast.keys), Set(reference.keys))
        var totalEntries = 0
        for (lang, refDict) in reference {
            let fastDict = try XCTUnwrap(fast[lang], "Missing language \(lang)")
            XCTAssertEqual(fastDict.count, refDict.count, "Count mismatch for \(lang)")
            totalEntries += refDict.count
            for (word, refScore) in refDict {
                let fastScore = try XCTUnwrap(fastDict[word], "Missing \(lang):\(word)")
                XCTAssertEqual(fastScore.bitPattern, refScore.bitPattern, "Score mismatch for \(lang):\(word)")
            }
        }
        XCTAssertGreaterThan(totalEntries, 100_000)

        // Edge cases: CRLF, bare CR, missing trailing newline, empty/malformed lines, duplicate keys (last wins).
        let edgeTSV = Data(
            "hi\tनमस्ते\t-2.5\r\nhi\tकल\t-3.25\rur\tسلام\t-1.0\nbadline\n\nhi\tकल\t-4.5\nhi\tbad\tnotnum".utf8)
        let edgeParsed = try XCTUnwrap(IndicXlitNormalizer.parseLexiconTSV(edgeTSV))
        XCTAssertEqual(edgeParsed["hi"]?["नमस्ते"]?.bitPattern, (-2.5).bitPattern)
        XCTAssertEqual(edgeParsed["hi"]?["कल"]?.bitPattern, (-4.5).bitPattern)
        XCTAssertEqual(edgeParsed["ur"]?["سلام"]?.bitPattern, (-1.0).bitPattern)
        XCTAssertNil(edgeParsed["hi"]?["bad"])
        print(
            String(
                format: "RC6-I19 lexicon parse: entries=%d ref=%.2fms fast=%.2fms speedup=%.2fx",
                totalEntries, refMs, fastMs, refMs / max(0.01, fastMs)))
    }

    func testClassifyPeersScansDraftsOnceFor300UnacceptedPeersAnd100Drafts() throws {
        let vault = try makeVault()
        let history = try ConversationHistory(vault: vault)
        let encoder = JSONEncoder()

        var peers: [UUID] = []
        peers.reserveCapacity(300)
        try vault.transaction {
            for idx in 0..<300 {
                let peer = UUID()
                peers.append(peer)
                let msgID = UUID()
                let createdAt = Int64(1_700_000_000_000 + idx)
                let envelope = ChatEnvelope(
                    id: msgID, sender: peer, recipient: vault.account, createdAt: createdAt, type: 3,
                    ciphertext: Data(repeating: 1, count: 16))
                let stored = StoredChat(envelope: envelope, text: "Hello \(idx)", state: "delivered", seen: false)
                try vault.put("incoming", msgID.uuidString.lowercased(), encoder.encode(stored))
                try ConversationHistory.record(
                    vault, kind: "incoming", id: msgID, peer: peer, createdAt: createdAt, unread: true)
            }

            let reactionPeer = peers[298]
            let outgoingDraftPeer = peers[299]
            for idx in 0..<100 {
                let draftID = UUID()
                let draft: DraftChat
                if idx == 98 {
                    draft = DraftChat(
                        id: draftID,
                        recipient: reactionPeer,
                        text: "Reaction",
                        createdAt: Int64(1_700_000_100_000 + idx),
                        features: ChatFeatures(
                            reaction: .init(
                                message_id: UUID(), target_sender_id: reactionPeer, sequence: 1, emoji: "👍")))
                } else if idx == 99 {
                    draft = DraftChat(
                        id: draftID,
                        recipient: outgoingDraftPeer,
                        text: "Hi back!",
                        createdAt: Int64(1_700_000_100_000 + idx))
                } else {
                    draft = DraftChat(
                        id: draftID,
                        recipient: UUID(),
                        text: "Unindexed draft \(idx)",
                        createdAt: Int64(1_700_000_100_000 + idx))
                }
                try vault.put("draft", draftID.uuidString.lowercased(), encoder.encode(draft))
            }
        }

        let threads = try history.threads()
        XCTAssertEqual(threads.count, 300)
        vault.resetDebugQueryCounts()

        let start = ProcessInfo.processInfo.systemUptime
        let classified = try vault.readTransaction {
            try MessageRequests.classifyPeersInTransaction(vault, threads: threads, blocked: [], memoize: false)
        }
        let elapsedMs = (ProcessInfo.processInfo.systemUptime - start) * 1_000.0
        let draftScans = vault.debugIDsQueryCount(for: "draft")

        XCTAssertEqual(draftScans, 1, "Expected exactly 1 draft scan across 300 unaccepted peers, got \(draftScans)")
        XCTAssertEqual(classified.accepted, [peers[299]])
        XCTAssertEqual(classified.pending.count, 299)
        XCTAssertTrue(classified.pending.contains(peers[298]), "Reaction-only draft must not accept peer")
        XCTAssertFalse(classified.pending.contains(peers[299]), "Non-reaction outgoing draft must accept peer")

        let persistedMarkers = try vault.readTransaction {
            (try vault.ids(MessageRequests.unacceptedRecord).count, try vault.ids(MessageRequests.acceptedRecord).count)
        }
        XCTAssertEqual(persistedMarkers.0, 0)
        XCTAssertEqual(persistedMarkers.1, 0)
        print(
            String(
                format: "RC6-I19 classifyPeers(300 peers, 100 drafts): draftScans=%d elapsed=%.2fms",
                draftScans, elapsedMs))
    }
}
