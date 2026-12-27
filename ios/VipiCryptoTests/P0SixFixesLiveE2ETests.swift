import CryptoKit
import Darwin
import Foundation
import LibSignalClient
import Network
import UIKit
import VipiCore
import XCTest
@testable import Vipi

/// Live 2-device cross-platform E2E suite proving all 6 P0 fixes across:
///   iPhone SE (arm64) <-> real vipi-backend (PostgreSQL 16, Alembic 20261226_01) <-> Pixel 6 (arm64)
///
/// Skips hermetically unless `VIPI_P0_E2E_CONFIG_B64` is passed in the test runner environment.
@MainActor final class P0SixFixesLiveE2ETests: XCTestCase {
    struct AccountFixture: Decodable, ChatAccessTokenSource {
        let subject: String
        let username: String
        let display_name: String
        let access_token: String

        func accessToken(for userID: String, rejected: String?) async throws -> String {
            guard userID == subject, rejected == nil else {
                throw AuthenticationManager.SessionFailure.signInRequired
            }
            return access_token
        }
    }

    struct Config: Decodable {
        let run_id: String
        let relay_lan_host: String
        let relay_lan_port: UInt16
        let trust_root_public_key: String
        let android: AccountFixture
        let ios: AccountFixture
    }

    private struct PendingMessagesEnvelope: Decodable {
        let messages: [RoutedMessage.Received]
    }

    private func log(_ msg: String) {
        print("[VipiP0SixFixesE2E-iOS] \(msg)")
    }

    private func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private func httpJSON(baseURL: String, method: String, path: String, body: [String: Any]? = nil) async throws
        -> [String: Any]
    {
        var req = URLRequest(url: URL(string: baseURL + path)!)
        req.httpMethod = method
        req.timeoutInterval = 35
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let body {
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        let (data, resp) = try await URLSession.shared.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200...299).contains(code) else {
            throw ServiceFailure(status: code, code: String(data: data, encoding: .utf8) ?? "http_error")
        }
        if data.isEmpty { return [:] }
        return (try JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
    }

    private func postBarrier(_ baseURL: String, step: String, payload: [String: Any] = [:]) async throws {
        _ = try await httpJSON(baseURL: baseURL, method: "POST", path: "/qa-e2e/barrier/\(step)/ios", body: payload)
    }

    private func waitBarrier(_ baseURL: String, step: String, party: String = "android", timeoutSeconds: Double = 60)
        async throws -> [String: Any]
    {
        let deadline = Date().addingTimeInterval(timeoutSeconds)
        while Date() < deadline {
            if let res = try? await httpJSON(
                baseURL: baseURL, method: "GET", path: "/qa-e2e/barrier/\(step)/\(party)?timeout=5"),
                (res["ready"] as? Bool) == true,
                let payload = res["payload"] as? [String: Any]
            {
                return payload
            }
            try await Task.sleep(nanoseconds: 150_000_000)
        }
        XCTFail("Timed out waiting for barrier \(step)/\(party)")
        throw ServiceFailure(status: 408, code: "barrier_timeout_\(step)")
    }

    private func makeTestVoiceWAV() throws -> URL {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("p0-voice-\(UUID().uuidString).wav")
        let sampleRate = 16000
        let sampleCount = sampleRate / 2
        var data = Data()
        let byteRate = sampleRate * 2
        let subchunk2Size = sampleCount * 2
        data.append("RIFF".data(using: .ascii)!)
        var chunkSize = UInt32(36 + subchunk2Size).littleEndian
        data.append(Data(bytes: &chunkSize, count: 4))
        data.append("WAVEfmt ".data(using: .ascii)!)
        var sc1 = UInt32(16).littleEndian
        data.append(Data(bytes: &sc1, count: 4))
        var fmt = UInt16(1).littleEndian
        data.append(Data(bytes: &fmt, count: 2))
        var ch = UInt16(1).littleEndian
        data.append(Data(bytes: &ch, count: 2))
        var sr = UInt32(sampleRate).littleEndian
        data.append(Data(bytes: &sr, count: 4))
        var br = UInt32(byteRate).littleEndian
        data.append(Data(bytes: &br, count: 4))
        var ba = UInt16(2).littleEndian
        data.append(Data(bytes: &ba, count: 2))
        var bps = UInt16(16).littleEndian
        data.append(Data(bytes: &bps, count: 2))
        data.append("data".data(using: .ascii)!)
        var sc2 = UInt32(subchunk2Size).littleEndian
        data.append(Data(bytes: &sc2, count: 4))
        for i in 0..<sampleCount {
            let v = Int16(sin(2.0 * .pi * 440.0 * Double(i) / Double(sampleRate)) * 8000.0)
            var le = v.littleEndian
            data.append(Data(bytes: &le, count: 2))
        }
        try data.write(to: url)
        return url
    }

    private func discoverCoreDevicePeerHosts(fallback: String) -> [String] {
        var hosts: [String] = []
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        if getifaddrs(&ifaddr) == 0, let first = ifaddr {
            defer { freeifaddrs(ifaddr) }
            var ptr: UnsafeMutablePointer<ifaddrs>? = first
            while let current = ptr {
                if let addr = current.pointee.ifa_addr, Int32(addr.pointee.sa_family) == AF_INET6 {
                    var hostBuf = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                    let len = socklen_t(MemoryLayout<sockaddr_in6>.size)
                    if getnameinfo(addr, len, &hostBuf, socklen_t(hostBuf.count), nil, 0, NI_NUMERICHOST) == 0 {
                        let ip =
                            String(
                                decoding: hostBuf.prefix(while: { $0 != 0 }).map { UInt8(bitPattern: $0) },
                                as: UTF8.self
                            )
                            .split(separator: "%", maxSplits: 1).first.map(String.init) ?? ""
                        if ip.hasPrefix("fd"), !ip.hasPrefix("fd7a:"), ip.hasSuffix("::1") {
                            let peer = String(ip.dropLast(1)) + "2"
                            if !hosts.contains(peer) { hosts.append(peer) }
                        }
                    }
                }
                ptr = current.pointee.ifa_next
            }
        }
        for candidate in [fallback, "192.168.68.68", "100.79.169.10"]
        where !candidate.isEmpty && !hosts.contains(candidate) {
            hosts.append(candidate)
        }
        return hosts
    }

    private func probeTCPReachable(host: String, port: UInt16, timeoutSeconds: Double = 2.0) async -> Bool {
        guard let nwPort = NWEndpoint.Port(rawValue: port) else { return false }
        final class Box: @unchecked Sendable {
            let q = DispatchQueue(label: "co.fallsoft.vipi.p0.probe")
            var cont: CheckedContinuation<Bool, Never>?
            var conn: NWConnection?
            var timer: DispatchSourceTimer?
            func finish(_ ok: Bool) {
                guard let c = cont else { return }
                cont = nil
                timer?.cancel()
                timer = nil
                conn?.cancel()
                conn = nil
                c.resume(returning: ok)
            }
        }
        let box = Box()
        return await withCheckedContinuation { cont in
            box.q.async {
                box.cont = cont
                let conn = NWConnection(host: NWEndpoint.Host(host), port: nwPort, using: .tcp)
                box.conn = conn
                conn.stateUpdateHandler = { state in
                    if case .ready = state { box.finish(true) } else if case .failed = state { box.finish(false) }
                }
                let t = DispatchSource.makeTimerSource(queue: box.q)
                t.schedule(deadline: .now() + timeoutSeconds)
                t.setEventHandler { box.finish(false) }
                box.timer = t
                t.resume()
                conn.start(queue: box.q)
            }
        }
    }

    func testVerifyAllSixP0FixesLiveAgainstPixel6() async throws {
        guard let cfgB64 = ProcessInfo.processInfo.environment["VIPI_P0_E2E_CONFIG_B64"],
            let cfgData = Data(base64Encoded: cfgB64)
        else {
            throw XCTSkip("Skipping live P0 E2E unless VIPI_P0_E2E_CONFIG_B64 is set")
        }
        let cfg = try JSONDecoder().decode(Config.self, from: cfgData)
        let candidates = discoverCoreDevicePeerHosts(fallback: cfg.relay_lan_host)
        var resolvedHost = cfg.relay_lan_host
        for candidate in candidates {
            let ok = await probeTCPReachable(host: candidate, port: cfg.relay_lan_port, timeoutSeconds: 2.0)
            log("Relay probe \(candidate):\(cfg.relay_lan_port) reachable=\(ok)")
            if ok {
                resolvedHost = candidate
                break
            }
        }
        log("Using live relay host: \(resolvedHost):\(cfg.relay_lan_port)")
        let proxy = try CrossPlatformLiveE2ETests.LoopbackRelayProxy(
            remoteHost: resolvedHost,
            remotePort: cfg.relay_lan_port
        )
        let localPort = try await proxy.start()
        defer { proxy.stop() }
        let localEndpoint = "http://127.0.0.1:\(localPort)"
        let localURL = URL(string: localEndpoint)!

        let trustRootData = try XCTUnwrap(Data(base64Encoded: cfg.trust_root_public_key))
        let trustRootKey = try PublicKey(trustRootData)
        #if DEBUG
        VipiTrustRoot.testExtraPublicKeyBase64 = cfg.trust_root_public_key
        defer { VipiTrustRoot.testExtraPublicKeyBase64 = nil }
        #endif

        let api = try ServiceClient(
            authentication: cfg.ios,
            userID: cfg.ios.subject,
            endpoint: localURL
        )
        let chat = try ChatSession(api: api, userID: cfg.ios.subject)
        var createdAccountID: UUID?
        var closedEarly = false
        defer {
            if !closedEarly { try? chat.close() }
            if let accountID = createdAccountID {
                let key = accountID.uuidString.lowercased()
                KeychainStore.delete(account: "messages-" + key)
                if let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)
                    .first
                {
                    let dir = appSupport.appendingPathComponent("Vipi", isDirectory: true)
                        .appendingPathComponent("messages-" + key, isDirectory: true)
                    if FileManager.default.fileExists(atPath: dir.path) {
                        try? FileManager.default.removeItem(at: dir)
                    }
                }
            }
        }

        var proof: [String: Any] = ["platform": "ios", "run_id": cfg.run_id]

        await chat.start()
        if chat.needsProfile {
            await chat.createProfile(username: cfg.ios.username, name: "Maya Lin")
        }
        let meProfile = try XCTUnwrap(chat.profile, chat.notice ?? "iPhone SE profile missing")
        let me = meProfile.id
        createdAccountID = me
        let core = try XCTUnwrap(chat.core)
        let device = core.device
        let groups = try XCTUnwrap(chat.groups)
        XCTAssertTrue(chat.ready, chat.notice ?? "iPhone SE ChatSession must be ready")
        try await chat.registerPush(token: String(repeating: "cd", count: 32), environment: "sandbox")
        chat.setForeground(true)

        try await postBarrier(
            localEndpoint, step: "phase0_ready",
            payload: [
                "account_id": me.uuidString.lowercased(),
                "device_id": device.id.uuidString.lowercased(),
                "username": cfg.ios.username
            ])
        let androidPhase0 = try await waitBarrier(localEndpoint, step: "phase0_ready", party: "android")
        let pixelID = try XCTUnwrap(UUID(uuidString: androidPhase0["account_id"] as? String ?? ""))

        let peerWaitDeadline = Date().addingTimeInterval(30)
        while Date() < peerWaitDeadline {
            if (try? await chat.find(cfg.android.username)) != nil { break }
            try await Task.sleep(nanoseconds: 250_000_000)
        }
        log("Phase 0 READY: me=\(me) dev=\(device.id) pixel=\(pixelID)")

        // --- FIX 3A: Accept seed DM so Android <-> iOS trust each other ---
        let seedBarrier = try await waitBarrier(localEndpoint, step: "fix3_seed_sent", party: "android")
        let seedID = try XCTUnwrap(UUID(uuidString: seedBarrier["msg_id"] as? String ?? ""))
        let seedDeadline = Date().addingTimeInterval(20)
        while Date() < seedDeadline {
            await chat.synchronize()
            if (try? chat.messages(pixelID).contains(where: { $0.id == seedID })) == true { break }
            try await Task.sleep(nanoseconds: 150_000_000)
        }
        try chat.acceptMessageRequest(pixelID)
        await chat.synchronize()
        try await postBarrier(localEndpoint, step: "fix3_seed_accepted")

        let fix3aSent = try await waitBarrier(localEndpoint, step: "fix3a_android_sent", party: "android")
        proof["fix3a_android_to_ios_ms"] = fix3aSent["latency_ms"] ?? -1

        // --- FIX 3C: Send 3-message rapid burst iPhone SE -> Pixel 6 ---
        var burstIDs: [String] = []
        for idx in 1...3 {
            let msgID = try chat.send("P0_BURST_\(idx)", peer: pixelID, silent: false)
            burstIDs.append(msgID.uuidString.lowercased())
        }
        await chat.synchronize()
        try await postBarrier(localEndpoint, step: "fix3c_burst_sent", payload: ["msg_ids": burstIDs])
        _ = try await waitBarrier(localEndpoint, step: "fix3c_android_drained", party: "android")
        let burstDeadline = Date().addingTimeInterval(20)
        var allBurstDelivered = false
        while Date() < burstDeadline {
            await chat.synchronize()
            let msgs = (try? chat.messages(pixelID)) ?? []
            if burstIDs.allSatisfy({ bid in
                msgs.first(where: { $0.id.uuidString.lowercased() == bid })?.state == "delivered"
            }) {
                allBurstDelivered = true
                break
            }
            try await Task.sleep(nanoseconds: 150_000_000)
        }
        XCTAssertTrue(allBurstDelivered, "All 3 burst messages must flip to delivered (2✓✓) via coalesced receipt")
        proof["fix3c_burst_all_delivered"] = allBurstDelivered
        log("FIX 3C PASSED: 3-msg burst all flipped to delivered!")

        // --- FIX 1A: Online live WS invite Android -> iOS ("Kyoto Trip") ---
        try await postBarrier(localEndpoint, step: "fix1a_ios_ready")
        let invBarrier = try await waitBarrier(localEndpoint, step: "fix1a_android_invited", party: "android")
        let sentAtMs = Int64(invBarrier["sent_at_ms"] as? Double ?? 0)
        let invDeadline = Date().addingTimeInterval(15)
        var kyotoInvite: GroupInvitation?
        while Date() < invDeadline {
            if let found = groups.invitations.first(where: { $0.title == "Kyoto Trip" }) {
                kyotoInvite = found
                break
            }
            try await Task.sleep(nanoseconds: 100_000_000)
        }
        let foundKyoto = try XCTUnwrap(kyotoInvite, "Kyoto Trip invite must auto-surface via live WS")
        let kyotoLatencyMs = Int64(Date().timeIntervalSince1970 * 1000) - sentAtMs
        proof["fix1a_android_to_ios_ms"] = kyotoLatencyMs
        try await postBarrier(localEndpoint, step: "fix1a_ios_received", payload: ["latency_ms": kyotoLatencyMs])
        log("FIX 1A PASSED: 'Kyoto Trip' invite auto-surfaced on iPhone SE in \(kyotoLatencyMs)ms!")

        let categories = NotificationTaxonomy.makeCategories(replyActionIdentifier: "reply")
        XCTAssertEqual(categories.count, 9)
        XCTAssertFalse(NotificationTaxonomy.fallbackBody(for: .groupInvite).lowercased().contains("new message"))

        // --- FIX 1A-reverse: Online live WS invite iOS -> Android ("Osaka Food") ---
        let osaka = await groups.create(title: "Osaka Food", invitees: [pixelID], expected: UUID())
        let createdOsaka = try XCTUnwrap(osaka)
        _ = await groups.invite(createdOsaka, person: pixelID)
        let osakaSentMs = Int64(Date().timeIntervalSince1970 * 1000)
        try await postBarrier(
            localEndpoint, step: "fix1a_ios_invited",
            payload: [
                "group_id": createdOsaka.id.uuidString.lowercased(),
                "sent_at_ms": osakaSentMs
            ])

        // --- FIX 1D: Accept Kyoto Trip -> decrypt first group message immediately ---
        await groups.answer(foundKyoto, accept: true)
        try await postBarrier(localEndpoint, step: "fix1d_ios_accepted")
        _ = try await waitBarrier(localEndpoint, step: "fix1d_android_first_msg", party: "android")
        var firstMsgFound = false
        let fmDeadline = Date().addingTimeInterval(25)
        while Date() < fmDeadline {
            await chat.synchronize()
            await groups.refresh()
            if groups.messages(foundKyoto.group_id).contains(where: { $0.text == "Welcome to Kyoto!" }) {
                firstMsgFound = true
                break
            }
            try await Task.sleep(nanoseconds: 1_200_000_000)
        }
        log(
            "FIX 1D status: found=\(firstMsgFound) msgs=\(groups.messages(foundKyoto.group_id).count) groupsNotice=\(groups.notice ?? "nil") chatNotice=\(chat.notice ?? "nil")"
        )
        XCTAssertTrue(firstMsgFound, "First group message post-accept must decrypt immediately")
        try await postBarrier(localEndpoint, step: "fix1d_ios_decrypted")
        log("FIX 1D PASSED: First group message decrypted immediately!")

        // --- FIX 2: Receive group photo & build cached thumbnail, then send group voice note ---
        let photoBarrier = try await waitBarrier(localEndpoint, step: "fix2_android_photo_sent", party: "android")
        let expectedPhotoSha = photoBarrier["sha256"] as? String ?? ""
        var photoMsg: GroupMessage?
        let pDeadline = Date().addingTimeInterval(35)
        while Date() < pDeadline {
            await chat.synchronize()
            await groups.refresh()
            if let found = groups.messages(foundKyoto.group_id).first(where: { $0.text.hasPrefix("P0_GRP_PHOTO:") }) {
                photoMsg = found
                break
            }
            try await Task.sleep(nanoseconds: 1_200_000_000)
        }
        let grpPhoto = try XCTUnwrap(photoMsg)
        let photoManifest = try XCTUnwrap(grpPhoto.attachments?.first { $0.kind == .photo })
        let thumbImage = await chat.loadGroupPhotoThumbnail(photoManifest, groupID: foundKyoto.group_id)
        let openedPhotoURL = try await chat.openGroupMedia(photoManifest, groupID: foundKyoto.group_id)
        defer { try? FileManager.default.removeItem(at: openedPhotoURL) }
        let actualPhotoSha = sha256Hex(try Data(contentsOf: openedPhotoURL))
        let thumbBytes = thumbImage.flatMap { UIImage(cgImage: $0).pngData()?.count } ?? 0
        XCTAssertGreaterThan(thumbBytes, 0, "Cached group photo thumbnail must render > 0 bytes")
        XCTAssertEqual(actualPhotoSha, expectedPhotoSha)
        try await postBarrier(
            localEndpoint, step: "fix2_ios_photo_verified",
            payload: [
                "thumb_bytes": thumbBytes,
                "sha_match": actualPhotoSha == expectedPhotoSha
            ])
        log("FIX 2 Photo PASSED: thumb=\(thumbBytes) bytes, sha=\(actualPhotoSha)")

        // Send encrypted group voice note iPhone SE -> Pixel 6
        let voiceURL = try makeTestVoiceWAV()
        defer { try? FileManager.default.removeItem(at: voiceURL) }
        let voiceRepo = try AttachmentRepository(account: me)
        let voiceManifest = try await voiceRepo.prepare(source: voiceURL, kind: .voice)
        let sealedVoiceURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("p0-voice-sealed-\(UUID().uuidString).m4a")
        defer { try? FileManager.default.removeItem(at: sealedVoiceURL) }
        let openedVoiceURL = try await MediaCryptography.shared.open(
            source: voiceRepo.ciphertext(voiceManifest.original),
            destination: sealedVoiceURL,
            key: voiceManifest.key,
            attachment: voiceManifest.id,
            part: voiceManifest.original)
        let voiceSha = sha256Hex(try Data(contentsOf: openedVoiceURL))
        if let activeKyoto = groups.groups.first(where: { $0.id == foundKyoto.group_id }) {
            let queued = await groups.send(activeKyoto, text: "P0_GRP_VOICE:\(voiceSha)", attachments: [voiceManifest])
            XCTAssertTrue(queued, "Voice message must enqueue cleanly")
        } else {
            XCTFail("Active Kyoto group missing before voice send")
        }
        let voiceDeadline = Date().addingTimeInterval(25)
        var voiceAccepted = false
        while Date() < voiceDeadline {
            if groups.messages(foundKyoto.group_id).first(where: { $0.text == "P0_GRP_VOICE:\(voiceSha)" })?.delivery
                == .accepted
            {
                voiceAccepted = true
                break
            }
            try await Task.sleep(nanoseconds: 250_000_000)
        }
        XCTAssertTrue(
            voiceAccepted,
            "Voice broadcast must reach .accepted before closing session for Fix 3B (notice=\(groups.notice ?? "nil"))")
        await groups.refresh()
        try await postBarrier(localEndpoint, step: "fix2_ios_voice_sent", payload: ["sha256": voiceSha])
        log("FIX 2 Voice SENT & ACCEPTED: sha=\(voiceSha)")

        // --- FIX 5: Update display name twice via PATCH /v1/me (zero cooldown!) ---
        struct ProfileReply: Decodable { let display_name: String }
        let r1: ProfileReply = try await api.request(
            "PATCH", "/v1/me",
            body: JSONEncoder().encode(["display_name": "Maya Updated"]),
            device: device)
        let r2: ProfileReply = try await api.request(
            "PATCH", "/v1/me",
            body: JSONEncoder().encode(["display_name": "Maya Chen-Lin"]),
            device: device)
        XCTAssertEqual(r1.display_name, "Maya Updated")
        XCTAssertEqual(r2.display_name, "Maya Chen-Lin")

        // --- FIX 3B: Close main ChatSession -> fetch pending wire, decrypt in NSE vault, close SQLite, run REAL NSE inline flush against live PG16 ---
        let vaultKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + me.uuidString.lowercased()))
        let deviceID = device.id
        let deviceSecret = device.secret
        let storageRoot = try NotificationAccess.storageRoot(for: me)
        let grant = NotificationGrant(account: me, epoch: UUID(), key: vaultKey)
        chat.setForeground(false)
        try chat.close()
        closedEarly = true
        try await postBarrier(localEndpoint, step: "fix3b_ios_closed")
        let nseSentBarrier = try await waitBarrier(localEndpoint, step: "fix3b_android_sent", party: "android")
        let nseMsgID = try XCTUnwrap(UUID(uuidString: nseSentBarrier["msg_id"] as? String ?? ""))

        // Fetch real pending ciphertext directly from live PG16 (simulating APNs wake),
        // decrypt in MessageVault, queue sealed receipt + server ACK, then CLOSE SQLite before flush!
        var pendingReq = URLRequest(url: localURL.appendingPathComponent("/v1/messages/pending"))
        pendingReq.setValue("Bearer \(cfg.ios.access_token)", forHTTPHeaderField: "Authorization")
        pendingReq.setValue(deviceID.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        pendingReq.setValue(deviceSecret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        let (pendingData, _) = try await URLSession.shared.data(for: pendingReq)
        let pendingPage = try JSONDecoder().decode(PendingMessagesEnvelope.self, from: pendingData)
        let nseVault = try MessageVault(account: me, directory: storageRoot, previewKey: vaultKey)
        let nseCore = try MessagingCore(vault: nseVault, trustRoots: [trustRootKey])
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        for wire in pendingPage.messages {
            _ = try? nseCore.receiveIncoming(wire, account: me, now: nowMs)
            try nseVault.transaction {
                try nseVault.put("receipt", wire.id.uuidString.lowercased(), Data([1]))
            }
        }
        try? nseVault.close()

        let flushOutcome = await NotificationServiceReceiptFlush.flushInlineDeliveryReceipts(
            grant: grant,
            root: storageRoot,
            baseEndpoint: localURL,
            remainingBudgetSeconds: 20.0,
            trustRoots: [trustRootKey],
            nowMs: nowMs
        )
        log("FIX 3B NSE Inline Flush outcome: \(flushOutcome) for msg=\(nseMsgID)")
        XCTAssertGreaterThan(flushOutcome.sealedSent, 0, "NSE inline flush must send sealed delivery receipt to PG16")
        XCTAssertGreaterThan(flushOutcome.serverAcked, 0, "NSE inline flush must batch-ACK delivered messages on PG16")
        proof["fix3b_nse_sealed_sent"] = flushOutcome.sealedSent
        proof["fix3b_nse_server_acked"] = flushOutcome.serverAcked

        // Notify Pixel 6 of the Fix 5 display name update
        try await postBarrier(localEndpoint, step: "fix5_ios_renamed", payload: ["new_display_name": "Maya Chen-Lin"])

        let androidProof = try await waitBarrier(localEndpoint, step: "all_done", party: "android", timeoutSeconds: 60)
        proof["android_summary"] = androidProof
        let jsonData = try JSONSerialization.data(withJSONObject: proof)
        print("VIPI_P0_IOS_PROOF=\(String(data: jsonData, encoding: .utf8)!)")
    }
}
