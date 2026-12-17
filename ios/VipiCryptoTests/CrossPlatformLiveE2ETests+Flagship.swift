import AVFoundation
import CryptoKit
import Foundation
import UIKit
import VipiCore
import XCTest
@testable import Vipi

extension CrossPlatformLiveE2ETests {
    private final class MutablePronunciationClock: @unchecked Sendable {
        var now: TimeInterval
        init(_ now: TimeInterval) { self.now = now }
    }

    // MARK: - Scenario 6: Live Cross-Platform Universal Groups v2 (Sender Keys)

    func runScenario6GroupsV2(
        chat: ChatSession,
        groups: GroupsSession,
        vault: MessageVault,
        me: UUID,
        pixelID: UUID,
        scenario4GroupID: UUID,
        scale: GroupsV2ScaleConfig
    ) async throws -> [String: Any] {
        log("Scenario 6: Waiting for dedicated Groups v2 invitation from Pixel 6")
        var invite: GroupInvitation?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 400, label: "s6_invite") {
            await groups.refresh()
            invite = groups.invitations.first { $0.group_id != scenario4GroupID }
            return invite != nil
        }
        let invitation = try XCTUnwrap(invite)
        let groupID = invitation.group_id
        await groups.answer(invitation, accept: true)
        XCTAssertNil(groups.notice, groups.notice ?? "Scenario 6 group accept failed")

        let joinedSnap = try XCTUnwrap(groups.snapshot(groupID))
        XCTAssertEqual(joinedSnap.effectiveProtocolVersion, 2, "Groups v2 group must negotiate protocolVersion == 2")
        XCTAssertTrue(joinedSnap.isV2, "Groups v2 group must report isV2 == true")
        log("Scenario 6: Accepted v2 group \(groupID.uuidString.lowercased()). Claiming Pixel 6 group keys")

        // Exercise live POST /v1/groups/{id}/keys/claim on PG16 explicitly (PQXDH one_time / last_resort_kem)
        let claimed = try await groups.api.claimGroupKeys(
            groupID: groupID, claims: [(userID: pixelID, requestID: UUID())])
        XCTAssertEqual(claimed.bundles.count, 1, "Expected 1 claimed bundle for Pixel 6")
        XCTAssertTrue(claimed.skipped.isEmpty, "Expected zero skipped claims")
        let claimedBundle = try XCTUnwrap(claimed.bundles.first)
        let claimHasPqxdhKem = claimedBundle.one_time != nil || claimedBundle.last_resort_kem != nil
        XCTAssertTrue(claimHasPqxdhKem, "Claimed bundle must include PQXDH one_time or last_resort_kem")

        // Wait for Pixel 6 pairwise SKDM + BootstrapRosterPacket auto-bootstrap
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 500, label: "s6_skdm_bootstrap") {
            await chat.synchronize()
            return groups.approved(groupID, person: me) && groups.approved(groupID, person: pixelID)
        }
        log("Scenario 6: Bootstrapped Groups v2 via Pixel 6 SKDM. Signaling Pixel 6")

        try chat.send("E2E_S6_BOOTSTRAPPED:\(groupID.uuidString.lowercased())", peer: pixelID, silent: true)
        await chat.synchronize()

        // Wait for Pixel 6 Groups v2 broadcast carrying chat_features.reply + GroupMediaGrant photo
        var bcastMsg: GroupMessage?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 350, label: "s6_pixel_broadcast") {
            await groups.syncGroupDelta(groupID)
            bcastMsg = groups.messages(groupID).first {
                $0.sender == pixelID && $0.delivery == .received && $0.text.hasPrefix("E2E_S6_PIXEL_BCAST:")
            }
            return bcastMsg != nil
        }
        let receivedBroadcast = try XCTUnwrap(bcastMsg)
        let expectedPhotoSha = String(receivedBroadcast.text.dropFirst("E2E_S6_PIXEL_BCAST:".count))
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let replyTargetID = try XCTUnwrap(
            receivedBroadcast.features?.reply?.message_id,
            "Groups v2 broadcast must preserve chat_features.reply.message_id"
        )
        let attachment = try XCTUnwrap(
            receivedBroadcast.attachments?.first,
            "Groups v2 broadcast must include GroupMediaGrant attachment manifest"
        )
        XCTAssertEqual(receivedBroadcast.attachments?.count, 1)

        // Download & decrypt GroupMediaGrant attachment (single group grant, zero per-member grants)
        let mediaURL = try await chat.openMedia(attachment, peer: pixelID)
        defer { try? FileManager.default.removeItem(at: mediaURL) }
        let mediaData = try Data(contentsOf: mediaURL)
        let actualPhotoSha = sha256Hex(mediaData)
        XCTAssertEqual(actualPhotoSha, expectedPhotoSha, "Decrypted GroupMediaGrant attachment SHA-256 mismatch")
        let decodedImage = try XCTUnwrap(UIImage(data: mediaData), "GroupMediaGrant attachment must decode as UIImage")
        let width = Int(decodedImage.size.width)
        let height = Int(decodedImage.size.height)
        XCTAssertEqual(width, 80)
        XCTAssertEqual(height, 60)

        let ackCursor = try groups.v2.cursor(for: groupID)
        XCTAssertGreaterThan(ackCursor.last_acked_seq, 0, "Broadcast ACK cursor must advance > 0")
        log(
            "Scenario 6: Decrypted Pixel 6 Sender Key broadcast + GroupMediaGrant photo "
                + "(sha256=\(actualPhotoSha), \(width)x\(height), ack_seq=\(ackCursor.last_acked_seq))"
        )

        // Send bidirectional Groups v2 Sender Key broadcast reply back to Pixel 6
        if groups.snapshot(groupID)?.isCompactSummary == true {
            await groups.syncGroupDelta(groupID)
        }
        let replySnap = try XCTUnwrap(groups.snapshot(groupID))
        let iosReplyText = "E2E_S6_IOS_REPLY:\(actualPhotoSha)"
        let sentReply = await groups.send(replySnap, text: iosReplyText, silent: false)
        XCTAssertTrue(sentReply, groups.notice ?? "Scenario 6 iPhone SE v2 broadcast reply failed")
        log("Scenario 6: Sent iPhone SE Sender Key reply. Waiting for Pixel 6 compact control rename")

        // Wait for Pixel 6's CompactGroupControl rename (TITLE_ROTATED) and compute epoch-free roster hash
        let expectedRenamedTitle = "Vipi Groups v2 Renamed E2E"
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 350, label: "s6_compact_rename") {
            await groups.syncGroupDelta(groupID)
            let rev = (try? groups.membership.current(groupID))?.revision ?? 0
            let title = groups.snapshot(groupID)?.title
            return rev >= 3 && title == expectedRenamedTitle
        }

        let snapAfterRename = try XCTUnwrap(groups.snapshot(groupID))
        let approved = try XCTUnwrap(try groups.membership.current(groupID))
        let v2Roster = approved.toV2Roster(
            epoch: snapAfterRename.epoch, maxMembers: snapAfterRename.effectiveMaxMembers)
        let iosRosterHash = GroupsV2RosterHash.compute(
            groupID: v2Roster.canonicalGroupID,
            revision: v2Roster.revision,
            members: v2Roster.members
        )
        log("Scenario 6: Synced rename '\(snapAfterRename.title)' rev=\(approved.revision) hash=\(iosRosterHash)")

        // Zero-race rendezvous echo so Pixel 6 promotes iPhone SE and initiates Part A strictly after rev == 3
        let echoText = "E2E_S6_ROSTER_ECHO:\(approved.revision):\(iosRosterHash)"
        let sentEcho = await groups.send(snapAfterRename, text: echoText, silent: true)
        XCTAssertTrue(sentEcho, groups.notice ?? "Scenario 6 roster echo broadcast failed")

        // Part A: 55-Member Live PG16 Group Fan-Out (>50 /keys/claim chunking + last_resort_kem + MENTIONS)
        let scale55Proof = try await runScenario6PartAScale55(
            chat: chat, groups: groups, me: me, pixelID: pixelID, groupID: groupID, scale: scale)

        let snapBeforeKick = try XCTUnwrap(groups.snapshot(groupID))
        let lastSeqBeforeRemoval = max(1, (try? groups.v2.cursor(for: groupID).last_seq) ?? 1)
        log("Scenario 6 Part B: Waiting for REMOVE revocation (404 group_unavailable) on fetch & send")

        // Verify backend enforces membership revocation with HTTP 404 group_unavailable on BOTH fetch AND send!
        var revokedStatus = 0
        var revokedCode = ""
        try await waitUntil(timeoutSeconds: 90, pollIntervalMs: 400, label: "s6_removal_revocation") {
            do {
                _ = try await groups.api.fetchBroadcasts(groupID: groupID, afterSeq: lastSeqBeforeRemoval)
                return false
            } catch let failure as ServiceFailure {
                if failure.status == 403 || failure.status == 404 {
                    revokedStatus = failure.status
                    revokedCode = failure.code
                    return true
                }
                throw failure
            }
        }
        XCTAssertEqual(revokedStatus, 404, "Expected HTTP 404 on fetchBroadcasts after kick")
        XCTAssertEqual(revokedCode, "group_unavailable", "Expected group_unavailable on fetchBroadcasts after kick")

        var revokedSendStatus = 0
        var revokedSendCode = ""
        do {
            _ = try await groups.api.sendBroadcast(
                groupID: groupID,
                GroupBroadcastRequest(
                    messageID: UUID(),
                    expectedEpoch: snapBeforeKick.epoch,
                    ciphertext: Data(repeating: 0x42, count: 64),
                    silent: true
                )
            )
            XCTFail("Expected HTTP 404 group_unavailable on sendBroadcast after kick")
        } catch let failure as ServiceFailure {
            revokedSendStatus = failure.status
            revokedSendCode = failure.code
        }
        XCTAssertEqual(revokedSendStatus, 404, "Expected HTTP 404 on sendBroadcast after kick")
        XCTAssertEqual(revokedSendCode, "group_unavailable", "Expected group_unavailable on sendBroadcast after kick")

        // Prove cryptographic forward secrecy ON iPhone SE HARDWARE: before refresh() purges the group,
        // receive Pixel 6's rotated post-kick ciphertext via 1:1 DM and verify iPhone SE's real pre-kick
        // LibSignal Sender Key FAILS to decrypt it!
        let ctPrefix = "E2E_S6_POST_KICK_CT:\(groupID.uuidString.lowercased()):"
        var postKickCtMsg: ChatItem?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 350, label: "s6_post_kick_ct_dm") {
            await chat.synchronize()
            postKickCtMsg = try chat.messages(pixelID).first { !$0.outgoing && $0.text.hasPrefix(ctPrefix) }
            return postKickCtMsg != nil
        }
        let ctB64 = String(try XCTUnwrap(postKickCtMsg).text.dropFirst(ctPrefix.count))
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let postKickCtData = try XCTUnwrap(Data(base64Encoded: ctB64), "Invalid post-kick ciphertext base64")
        var postKickDecryptRejectedOnIos = false
        do {
            _ = try groups.v2.senderKeys.decryptBroadcast(postKickCtData, from: pixelID, groupID: groupID)
            XCTFail("iPhone SE's pre-kick Sender Key MUST fail to decrypt Pixel 6's post-kick rotated broadcast!")
        } catch {
            postKickDecryptRejectedOnIos = true
        }
        XCTAssertTrue(postKickDecryptRejectedOnIos)

        try await waitUntil(timeoutSeconds: 15, pollIntervalMs: 600, label: "s6_departed_refresh") {
            await groups.refresh()
            return !groups.isActive(groupID)
        }
        let removedFromActive = !groups.isActive(groupID)
        XCTAssertTrue(removedFromActive, "Removed group must no longer appear in active groups")

        // Parts B (Re-Invite), C (Voluntary leaveV2 -> Re-Invite), and D (3rd Admin DELETE /v1/me)
        let reinviteAndAdminDeleteProof = try await runScenario6PartsBCDReinviteAndAdminDelete(
            chat: chat,
            groups: groups,
            vault: vault,
            me: me,
            pixelID: pixelID,
            groupID: groupID,
            scale: scale
        )

        log(
            "Scenario 6 PASSED: rev=\(approved.revision) hash=\(iosRosterHash) "
                + "revoked_fetch=\(revokedStatus)/\(revokedCode) revoked_send=\(revokedSendStatus)/\(revokedSendCode)"
        )

        return [
            "group_id": groupID.uuidString.lowercased(),
            "protocol_version": 2,
            "keys_claim_bundles": claimed.bundles.count,
            "keys_claim_has_pqxdh_kem": claimHasPqxdhKem,
            "skdm_exchanged": true,
            "broadcast_reply_target_id": replyTargetID.uuidString.lowercased(),
            "broadcast_attachment_sha256": actualPhotoSha,
            "broadcast_attachment_width": width,
            "broadcast_attachment_height": height,
            "ios_reply_text": iosReplyText,
            "renamed_title": snapAfterRename.title,
            "membership_revision": approved.revision,
            "roster_hash": iosRosterHash,
            "revoked_fetch_http_status": revokedStatus,
            "revoked_fetch_error_code": revokedCode,
            "revoked_send_http_status": revokedSendStatus,
            "revoked_send_error_code": revokedSendCode,
            "post_kick_ciphertext_rejected_on_ios": postKickDecryptRejectedOnIos,
            "removed_from_active_groups": removedFromActive,
            "scale55": scale55Proof,
            "reinvite_and_admin_delete": reinviteAndAdminDeleteProof
        ]
    }

    // MARK: - Scenario 7: Live Cross-Platform Native Human Pronunciation

    func runScenario7Pronunciation(pron: PronunciationConfig) async throws -> [String: Any] {
        let cdnCandidates = [pron.cdn_lan_host] + (pron.cdn_fallback_hosts ?? [])
        let resolvedCdnHost = try await resolveReachableRelayHost(candidates: cdnCandidates, port: pron.cdn_port)
        let cdnProxy = try LoopbackRelayProxy(remoteHost: resolvedCdnHost, remotePort: pron.cdn_port)
        let localCdnPort = try await cdnProxy.start()
        defer { cdnProxy.stop() }
        let cdnBaseURL = try XCTUnwrap(URL(string: "http://127.0.0.1:\(localCdnPort)"))
        log(
            "Scenario 7: Started pronunciation CDN loopback proxy http://127.0.0.1:\(localCdnPort) "
                + "-> \(resolvedCdnHost):\(pron.cdn_port)"
        )

        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-e2e-pron-\(UUID().uuidString)", isDirectory: true)
        let coreDir = root.appendingPathComponent("PronunciationPacks", isDirectory: true)
        let cacheDir = root.appendingPathComponent("PronunciationBuckets", isDirectory: true)
        let suiteName = "vipi.e2e.pron.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: root)
        }

        let storage = NativePronunciationStorage(corePacksDirectory: coreDir, bucketCacheDirectory: cacheDir)
        let cdnClient = PronunciationCdnClient(baseURL: cdnBaseURL, allowLoopbackHTTP: true)
        let store = NativePronunciationStore(storage: storage, cdnClient: cdnClient, defaults: defaults)
        store.offlineOnly = false

        // 1. Download Stage 1 Core Pack + non-power-of-2 VBF1 Bloom filter from live loopback CDN
        XCTAssertTrue(store.startCorePackDownload(language: pron.language))
        try await waitUntil(timeoutSeconds: 30, pollIntervalMs: 100, label: "s7_core_and_bloom") {
            let coreInstalled: Bool
            if case .installed = store.corePackState(for: pron.language) {
                coreInstalled = true
            } else {
                coreInstalled = false
            }
            return coreInstalled && store.storage.loadBloomFilter(language: pron.language) != nil
        }

        // 2. Verify Stage 1 Core Pack SHA-256 + zero-copy .mappedIfSafe VpackReader.openVerified
        let coreURL = try store.storage.corePackURL(for: pron.language)
        let actualCoreSha = sha256Hex(try Data(contentsOf: coreURL))
        XCTAssertEqual(actualCoreSha, pron.core_pack_sha256, "Stage 1 Core Pack SHA-256 mismatch")

        let mappedCore = try Data(contentsOf: coreURL, options: .mappedIfSafe)
        let zeroCopyReader = try VpackReader.openVerified(mappedData: mappedCore)
        XCTAssertEqual(zeroCopyReader.header.packKind, .core)

        let phraseFound = zeroCopyReader.lookup(pron.phrase) != nil
        let coreWordsFound = pron.core_words.allSatisfy { zeroCopyReader.lookup($0) != nil }
        let longTailAbsent = zeroCopyReader.lookup(pron.long_tail_word) == nil
        XCTAssertTrue(phraseFound, "Stage 1 Core Pack must contain phrase '\(pron.phrase)'")
        XCTAssertTrue(coreWordsFound, "Stage 1 Core Pack must contain all core words")
        XCTAssertTrue(longTailAbsent, "Long-tail word '\(pron.long_tail_word)' must NOT be in Stage 1 Core Pack")

        // 3. Verify non-power-of-2 VBF1 Bloom filter (bit_count == 2040)
        let bloomURL = try store.storage.bloomFilterURL(for: pron.language)
        let actualBloomSha = sha256Hex(try Data(contentsOf: bloomURL))
        XCTAssertEqual(actualBloomSha, pron.bloom_sha256, "VBF1 Bloom SHA-256 mismatch")
        let bloom = try XCTUnwrap(store.storage.loadBloomFilter(language: pron.language))
        XCTAssertEqual(bloom.bitCount, pron.bloom_bit_count, "Bloom bit_count must match non-power-of-2 fixture")
        let bloomPositive = bloom.mightContain(language: pron.language, canonicalKey: pron.long_tail_word)
        let bloomNegative = !bloom.mightContain(language: pron.language, canonicalKey: pron.absent_probe_word)
        XCTAssertTrue(bloomPositive, "Bloom must return true for '\(pron.long_tail_word)'")
        XCTAssertTrue(bloomNegative, "Bloom must return false for '\(pron.absent_probe_word)'")

        // 4. Live Stage 2 k ~= 100 unauthenticated CDN bucket fetch + hardware CoreAudio Opus decode
        let computedBucketHex = VpackBucketKey.bucketHex(
            language: pron.language, canonicalKey: pron.long_tail_word, bucketCount: pron.bucket_count)
        XCTAssertEqual(computedBucketHex, pron.long_tail_bucket_hex)

        let stage2Opt = await store.lookupTerm(
            rawText: pron.long_tail_word, language: pron.language, allowNetwork: true)
        let stage2Match = try XCTUnwrap(
            stage2Opt,
            "Stage 2 k~=100 lookup failed for '\(pron.long_tail_word)'"
        )
        XCTAssertEqual(stage2Match.stage, .bucketFetched)
        XCTAssertEqual(stage2Match.reader.header.packKind, .bucket)

        let bucketURL = try store.storage.bucketURL(language: pron.language, bucketHex: computedBucketHex)
        let actualBucketSha = sha256Hex(try Data(contentsOf: bucketURL))
        XCTAssertEqual(actualBucketSha, pron.bucket_sha256, "Stage 2 bucket SHA-256 mismatch")

        let stage2Clip = try XCTUnwrap(stage2Match.term.clips.first)
        let stage2OpusData = stage2Match.reader.readClipAudio(for: stage2Clip)
        let stage2PCM = try OggOpusDecoder.decode(stage2OpusData)
        XCTAssertEqual(stage2PCM.sampleRate, 24_000, accuracy: 0.001)
        XCTAssertGreaterThan(stage2PCM.samples.count, 1_000)
        let peak = stage2PCM.samples.map(abs).max() ?? 0
        XCTAssertGreaterThan(peak, 0.02, "Decoded Stage 2 Opus audio must be non-silent")
        log(
            "Scenario 7: Stage 2 bucket \(computedBucketHex) fetched & decoded on iPhone SE "
                + "(\(stage2PCM.samples.count) frames @ \(Int(stage2PCM.sampleRate)) Hz, peak=\(String(format: "%.3f", peak)))"
        )

        // 5. Full 6-tap 1-tap degrading human-first playback cycle + real AVAudioEngine hardware output
        let testClock = MutablePronunciationClock(1_000.0)
        let player = SpeechPlayback(pronunciationStore: store, clock: { testClock.now })
        defer { player.close() }
        player.prepare(source: pron.language, target: pron.language, warmups: [pron.language: "Hola."])
        try await waitForNativeVoicePreparation(player)

        let spans = [(text: pron.phrase, language: pron.language)]
        let messageID = "e2e-s7-cycle"
        var cycleModes: [String] = []
        var normalSucceeded = false
        var slowSucceeded = false
        var slowRateObserved: Float?
        var slowPitchCentsObserved: Float?

        // Tap 0: HUMAN_PHRASE_NORMAL (1.0x) — play to real hardware completion
        player.cycleTap(message: messageID, spans: spans)
        let tap0 = try XCTUnwrap(player.activePronunciationDecision)
        cycleModes.append(tap0.mode.rawValue)
        XCTAssertEqual(tap0.mode, .humanPhraseNormal)
        XCTAssertEqual(player.activeRate, 1.0, accuracy: 0.001)
        try await waitForSpeechCompletion(of: messageID, on: player)
        normalSucceeded = true

        // Tap 1: HUMAN_WORDS_NORMAL (1.0x) — play stitched words to real hardware completion
        testClock.now += 0.5
        player.cycleTap(message: messageID, spans: spans)
        let tap1 = try XCTUnwrap(player.activePronunciationDecision)
        cycleModes.append(tap1.mode.rawValue)
        XCTAssertEqual(tap1.mode, .humanWordsNormal)
        XCTAssertEqual(player.activeRate, 1.0, accuracy: 0.001)
        try await waitForSpeechCompletion(of: messageID, on: player)

        // Tap 2: HUMAN_SLOW (0.78x pitch-preserved AVAudioUnitTimePitch) — play to real hardware completion
        testClock.now += 0.5
        player.cycleTap(message: messageID, spans: spans)
        let tap2 = try XCTUnwrap(player.activePronunciationDecision)
        cycleModes.append(tap2.mode.rawValue)
        XCTAssertEqual(tap2.mode, .humanSlow)
        XCTAssertEqual(player.activeRate, 0.78, accuracy: 0.001)
        try await waitForSpeechCompletion(of: messageID, on: player) {
            if player.state == .playing {
                slowRateObserved = slowRateObserved ?? player.activeTimePitchRate
                slowPitchCentsObserved = slowPitchCentsObserved ?? player.activeTimePitchCents
            }
        }
        let verifiedSlowRate = try XCTUnwrap(slowRateObserved, "Expected AVAudioUnitTimePitch rate during HUMAN_SLOW")
        let verifiedSlowCents = try XCTUnwrap(
            slowPitchCentsObserved, "Expected AVAudioUnitTimePitch pitch during HUMAN_SLOW")
        XCTAssertEqual(verifiedSlowRate, 0.78, accuracy: 0.001)
        XCTAssertEqual(verifiedSlowCents, 0.0, accuracy: 0.001)
        slowSucceeded = true

        // Tap 3: NEURAL_TTS_NORMAL (1.0x)
        testClock.now += 0.5
        player.cycleTap(message: messageID, spans: spans)
        let tap3 = try XCTUnwrap(player.activePronunciationDecision)
        cycleModes.append(tap3.mode.rawValue)
        XCTAssertEqual(tap3.mode, .neuralTtsNormal)
        XCTAssertEqual(player.activeRate, 1.0, accuracy: 0.001)

        // Tap 4: NEURAL_TTS_SLOW (0.78x)
        testClock.now += 0.5
        player.cycleTap(message: messageID, spans: spans)
        let tap4 = try XCTUnwrap(player.activePronunciationDecision)
        cycleModes.append(tap4.mode.rawValue)
        XCTAssertEqual(tap4.mode, .neuralTtsSlow)
        XCTAssertEqual(player.activeRate, 0.78, accuracy: 0.001)

        // Tap 5: Wrap cleanly back to HUMAN_PHRASE_NORMAL (1.0x)
        testClock.now += 0.5
        player.cycleTap(message: messageID, spans: spans)
        let tap5 = try XCTUnwrap(player.activePronunciationDecision)
        cycleModes.append(tap5.mode.rawValue)
        XCTAssertEqual(tap5.mode, .humanPhraseNormal)
        XCTAssertEqual(player.activeRate, 1.0, accuracy: 0.001)
        player.stop()

        let expectedCycle = [
            "human_phrase_normal",
            "human_words_normal",
            "human_slow",
            "neural_tts_normal",
            "neural_tts_slow",
            "human_phrase_normal"
        ]
        XCTAssertEqual(cycleModes, expectedCycle)
        log(
            "Scenario 7 PASSED: Stage 1 + Bloom(\(bloom.bitCount)) + Stage 2(\(computedBucketHex)) + "
                + "6-tap cycle + real AVAudioEngine playback (slowRate=\(verifiedSlowRate), cents=\(verifiedSlowCents))"
        )

        return [
            "stage1_open_verified": true,
            "core_pack_sha256": actualCoreSha,
            "stage1_phrase_found": phraseFound,
            "stage1_core_words_found": coreWordsFound,
            "stage1_long_tail_absent": longTailAbsent,
            "bloom_bit_count": bloom.bitCount,
            "bloom_positive_for_long_tail": bloomPositive,
            "bloom_negative_for_absent_probe": bloomNegative,
            "stage2_bucket_hex": computedBucketHex,
            "stage2_bucket_sha256": actualBucketSha,
            "stage2_decoded_frames": stage2PCM.samples.count,
            "stage2_sample_rate": Int(stage2PCM.sampleRate.rounded()),
            "cycle_modes": cycleModes,
            "normal_playback_succeeded": normalSucceeded,
            "slow_playback_succeeded": slowSucceeded,
            "slow_playback_rate": Double(verifiedSlowRate),
            "slow_playback_pitch_cents": Double(verifiedSlowCents)
        ]
    }

    private func waitForSpeechCompletion(
        of messageID: String,
        on player: SpeechPlayback,
        onPoll: (() -> Void)? = nil
    ) async throws {
        let deadline = ContinuousClock.now.advanced(by: .seconds(20))
        while player.activeMessage == messageID && ContinuousClock.now < deadline {
            onPoll?()
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertNil(player.activeMessage, "Speech playback of \(messageID) did not finish in time")
        XCTAssertEqual(player.lastCompletion?.message, messageID)
        XCTAssertEqual(player.lastCompletion?.succeeded, true)
    }
}
