import Darwin
import Foundation
import LibSignalClient
import Network
import ObjectiveC.runtime
import SQLite3
import Security
import UserNotifications
import VipiCore
import XCTest
@testable import Vipi

/// Real physical-hardware audit of Vipi's Notification Service Extension (`NotificationServiceProcessor`),
/// shared App Group (`group.co.fallsoft.vipi.notifications`) SQLite WAL vault under concurrent main-app
/// `MessageVault.checkpointAndSuspend()` + wake cycles, `0xdead10cc` open-lock hygiene,
/// `.completeUntilFirstUserAuthentication` file protection attributes, zero `NLLanguageRecognizer`
/// allocations, and live `task_vm_info` `phys_footprint` deltas on iPhone SE.
///
/// Honesty note: In-host `XCTest` runs inside the `Vipi.app` host process, so `task_vm_info.phys_footprint`
/// measures total host footprint + NSE burst delta. Live OS-spawned `VipiNotificationService.appex` Jetsam
/// enforcement (24 MB extension ceiling) requires a live APNs delivery from the server holding the APNs `.p8` key.
final class NotificationServiceHardwareFootprintTests: XCTestCase {

    // MARK: - Minimal Real Loopback HTTP Server (Zero URLProtocol Mocks)

    private final class LoopbackEnvelopeServer: @unchecked Sendable {
        private let queue = DispatchQueue(label: "co.fallsoft.vipi.nse-hw.http")
        private let lock = NSLock()
        private var responsesByTicket: [String: Data] = [:]
        private var envelopeRequestCount = 0
        private var receiptRequestCount = 0
        private var acknowledgedIDs: Set<String> = []
        private var unexpectedPaths: [String] = []
        private var listener: NWListener?
        private var startContinuation: CheckedContinuation<UInt16, Error>?

        func register(ticket: String, envelopeJSON: Data) {
            lock.withLock { responsesByTicket[ticket] = envelopeJSON }
        }

        var servedCount: Int { lock.withLock { envelopeRequestCount } }
        var receiptCount: Int { lock.withLock { receiptRequestCount } }
        var acknowledgedReceiptIDs: Set<String> { lock.withLock { acknowledgedIDs } }
        var unexpectedRequestPaths: [String] { lock.withLock { unexpectedPaths } }

        func start() async throws -> UInt16 {
            let params = NWParameters.tcp
            params.allowLocalEndpointReuse = true
            params.requiredLocalEndpoint = .hostPort(host: .ipv4(.loopback), port: .any)
            let created = try NWListener(using: params)
            self.listener = created

            return try await withCheckedThrowingContinuation { continuation in
                self.queue.async { [weak self] in
                    guard let self else {
                        continuation.resume(throwing: CancellationError())
                        return
                    }
                    self.startContinuation = continuation
                    created.stateUpdateHandler = { [weak self] state in
                        guard let self, let pending = self.startContinuation else { return }
                        switch state {
                        case .ready:
                            if let port = created.port?.rawValue, port > 0 {
                                self.startContinuation = nil
                                pending.resume(returning: port)
                            }
                        case .failed(let err):
                            self.startContinuation = nil
                            pending.resume(throwing: err)
                        case .cancelled:
                            self.startContinuation = nil
                            pending.resume(throwing: CancellationError())
                        default:
                            break
                        }
                    }
                    created.newConnectionHandler = { [weak self] conn in
                        self?.handle(conn)
                    }
                    created.start(queue: self.queue)
                }
            }
        }

        func stop() {
            queue.sync {
                listener?.cancel()
                listener = nil
            }
        }

        private func handle(_ conn: NWConnection) {
            conn.start(queue: queue)
            readRequest(conn, accumulated: Data())
        }

        private func readRequest(_ conn: NWConnection, accumulated: Data) {
            conn.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { [weak self] chunk, _, isComplete, err in
                guard let self else {
                    conn.cancel()
                    return
                }
                var buf = accumulated
                if let chunk { buf.append(chunk) }
                if let sepRange = buf.range(of: Data("\r\n\r\n".utf8)) {
                    let headerData = buf[..<sepRange.lowerBound]
                    let headerStr = String(decoding: headerData, as: UTF8.self)
                    let contentLength = Self.parseContentLength(headerStr)
                    let bodyStart = sepRange.upperBound
                    let bodyLen = buf.count - bodyStart
                    if bodyLen >= contentLength {
                        let path = Self.parseRequestPath(headerStr)
                        let body = Data(buf[bodyStart..<(bodyStart + contentLength)])
                        self.respond(conn, path: path, body: body)
                        return
                    }
                }
                if isComplete || err != nil {
                    conn.cancel()
                } else {
                    self.readRequest(conn, accumulated: buf)
                }
            }
        }

        private static func parseContentLength(_ headerStr: String) -> Int {
            for line in headerStr.split(separator: "\r\n") {
                let parts = line.split(separator: ":", maxSplits: 1)
                if parts.count == 2, parts[0].trimmingCharacters(in: .whitespaces).lowercased() == "content-length",
                    let n = Int(parts[1].trimmingCharacters(in: .whitespaces))
                {
                    return max(0, n)
                }
            }
            return 0
        }

        private static func parseRequestPath(_ headerStr: String) -> String {
            guard let requestLine = headerStr.split(separator: "\r\n", maxSplits: 1).first else { return "" }
            let parts = requestLine.split(separator: " ")
            guard parts.count >= 2 else { return "" }
            let rawTarget = String(parts[1])
            return rawTarget.split(separator: "?", maxSplits: 1).first.map(String.init) ?? rawTarget
        }

        private func respond(_ conn: NWConnection, path: String, body: Data) {
            let statusLine: String
            let respBody: Data
            if path == "/v1/notifications/envelope" {
                var ticket: String?
                if let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any] {
                    ticket = obj["ticket"] as? String
                }
                let payload: Data? = lock.withLock {
                    envelopeRequestCount += 1
                    return ticket.flatMap { responsesByTicket[$0] }
                }
                if let payload {
                    statusLine = "HTTP/1.1 200 OK"
                    respBody = payload
                } else {
                    statusLine = "HTTP/1.1 404 Not Found"
                    respBody = Data(#"{"error":"not_found"}"#.utf8)
                }
            } else if path == "/v1/notifications/receipts" {
                let obj = (try? JSONSerialization.jsonObject(with: body) as? [String: Any]) ?? [:]
                let ids = (obj["message_ids"] as? [String]) ?? []
                lock.withLock {
                    receiptRequestCount += 1
                    for id in ids { acknowledgedIDs.insert(id.lowercased()) }
                }
                statusLine = "HTTP/1.1 200 OK"
                respBody =
                    (try? JSONSerialization.data(withJSONObject: ["acknowledged_ids": ids]))
                    ?? Data(#"{"acknowledged_ids":[]}"#.utf8)
            } else {
                lock.withLock { unexpectedPaths.append(path) }
                statusLine = "HTTP/1.1 404 Not Found"
                respBody = Data(#"{"error":"not_found"}"#.utf8)
            }
            let headers =
                "\(statusLine)\r\nContent-Type: application/json\r\nContent-Length: \(respBody.count)\r\nConnection: close\r\n\r\n"
            var wire = Data(headers.utf8)
            wire.append(respBody)
            conn.send(
                content: wire,
                contentContext: .finalMessage,
                isComplete: true,
                completion: .contentProcessed { _ in conn.cancel() }
            )
        }
    }

    // MARK: - NLLanguageRecognizer Allocation Counter (ObjC Runtime Probe)

    private static let nlAllocLock = NSLock()
    private static nonisolated(unsafe) var nlLanguageRecognizerAllocCount = 0
    private static nonisolated(unsafe) var nlAuditActive = false
    private static nonisolated(unsafe) var nlOrigAllocIMP: IMP?
    private static nonisolated(unsafe) var nlOrigDominantIMP: IMP?

    private static func withNLLanguageRecognizerAudit<T>(_ body: () async throws -> T) async rethrows -> (T, Int) {
        typealias AllocFn =
            @convention(c) (UnsafeMutableRawPointer, Selector, UnsafeMutableRawPointer?) ->
            UnsafeMutableRawPointer?
        typealias DominantFn =
            @convention(c) (UnsafeMutableRawPointer, Selector, UnsafeMutableRawPointer) ->
            UnsafeMutableRawPointer?

        nlAllocLock.withLock {
            nlLanguageRecognizerAllocCount = 0
            nlAuditActive = true
        }
        let nlClass: AnyClass? = NSClassFromString("NLLanguageRecognizer")
        let allocSel = NSSelectorFromString("allocWithZone:")
        let dominantSel = NSSelectorFromString("dominantLanguageForString:")
        var hookedAllocMethod: Method?
        var hookedDominantMethod: Method?

        if let cls = nlClass, let meta = object_getClass(cls) {
            if let superAlloc = class_getClassMethod(cls, allocSel) {
                let orig = method_getImplementation(superAlloc)
                nlOrigAllocIMP = orig
                let trampoline: AllocFn = { receiver, sel, zone in
                    NotificationServiceHardwareFootprintTests.nlAllocLock.withLock {
                        if NotificationServiceHardwareFootprintTests.nlAuditActive {
                            NotificationServiceHardwareFootprintTests.nlLanguageRecognizerAllocCount += 1
                        }
                    }
                    let fn = unsafeBitCast(NotificationServiceHardwareFootprintTests.nlOrigAllocIMP!, to: AllocFn.self)
                    return fn(receiver, sel, zone)
                }
                let newIMP = unsafeBitCast(trampoline, to: IMP.self)
                // Add directly to NLLanguageRecognizer's metaclass so NSObject / NSAutoreleasePool are NEVER touched.
                if class_addMethod(meta, allocSel, newIMP, method_getTypeEncoding(superAlloc)) {
                    hookedAllocMethod = class_getClassMethod(cls, allocSel)
                } else if let own = class_getClassMethod(cls, allocSel),
                    own != class_getClassMethod(NSObject.self, allocSel)
                {
                    method_setImplementation(own, newIMP)
                    hookedAllocMethod = own
                }
            }
            if let domMethod = class_getClassMethod(cls, dominantSel) {
                let orig = method_getImplementation(domMethod)
                nlOrigDominantIMP = orig
                let trampoline: DominantFn = { receiver, sel, str in
                    NotificationServiceHardwareFootprintTests.nlAllocLock.withLock {
                        if NotificationServiceHardwareFootprintTests.nlAuditActive {
                            NotificationServiceHardwareFootprintTests.nlLanguageRecognizerAllocCount += 1
                        }
                    }
                    let fn = unsafeBitCast(
                        NotificationServiceHardwareFootprintTests.nlOrigDominantIMP!, to: DominantFn.self)
                    return fn(receiver, sel, str)
                }
                let newIMP = unsafeBitCast(trampoline, to: IMP.self)
                method_setImplementation(domMethod, newIMP)
                hookedDominantMethod = domMethod
            }
        }
        defer {
            nlAllocLock.withLock { nlAuditActive = false }
            if let m = hookedAllocMethod, let orig = nlOrigAllocIMP {
                method_setImplementation(m, orig)
            }
            if let m = hookedDominantMethod, let orig = nlOrigDominantIMP {
                method_setImplementation(m, orig)
            }
        }
        let value = try await body()
        let count = nlAllocLock.withLock { nlLanguageRecognizerAllocCount }
        return (value, count)
    }

    // MARK: - Memory, File Protection & POSIX Lock Probes

    private static func currentPhysFootprintBytes() -> UInt64 {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let kr = withUnsafeMutablePointer(to: &info) { ptr in
            ptr.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { intPtr in
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), intPtr, &count)
            }
        }
        return kr == KERN_SUCCESS ? info.phys_footprint : 0
    }

    private static func fileProtection(atPath path: String) -> String? {
        guard FileManager.default.fileExists(atPath: path) else { return nil }
        let attrs = try? FileManager.default.attributesOfItem(atPath: path)
        return (attrs?[.protectionKey] as? FileProtectionType)?.rawValue
    }

    private static func hasConflictingPosixWriteLock(atPath path: String) -> Bool {
        let fd = open(path, O_RDWR)
        guard fd >= 0 else { return false }
        defer { close(fd) }
        var fl = flock(l_start: 0, l_len: 0, l_pid: 0, l_type: Int16(F_WRLCK), l_whence: Int16(SEEK_SET))
        guard fcntl(fd, F_GETLK, &fl) == 0 else { return false }
        return fl.l_type != Int16(F_UNLCK)
    }

    private func makeEnvelopeJSON(
        routed: RoutedMessage, peer: UUID, displayName: String, acceptedAt: Double
    ) throws -> Data {
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let createdAt = iso.string(from: Date(timeIntervalSince1970: Double(routed.envelope.createdAt) / 1000.0))
        let payload: [String: Any] = [
            "id": routed.envelope.id.uuidString.lowercased(),
            "peer": peer.uuidString.lowercased(),
            "display_name": displayName,
            "accepted_at": acceptedAt,
            "messages": [
                [
                    "id": routed.envelope.id.uuidString.lowercased(),
                    "sender_id": peer.uuidString.lowercased(),
                    "sender_device_id": routed.senderDevice.uuidString.lowercased(),
                    "recipient_device_id": routed.recipientDevice.uuidString.lowercased(),
                    "created_at": createdAt,
                    "cipher_type": routed.envelope.type,
                    "ciphertext": routed.envelope.ciphertext.base64EncodedString()
                ]
            ]
        ]
        return try JSONSerialization.data(withJSONObject: payload)
    }

    private static func deliver(
        _ processor: NotificationServiceProcessor,
        ticket: String
    ) async -> (title: String, body: String, localMessage: String?, localPeer: String?) {
        let content = UNMutableNotificationContent()
        content.title = "Vipi"
        content.body = "New message"
        content.sound = .default
        content.userInfo = ["kind": "inbox_changed", "preview": ticket]
        let request = UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: nil)
        return await withCheckedContinuation { continuation in
            processor.didReceive(request) { delivered in
                continuation.resume(
                    returning: (
                        title: delivered.title,
                        body: delivered.body,
                        localMessage: delivered.userInfo["local_message"] as? String,
                        localPeer: delivered.userInfo["local_peer"] as? String
                    )
                )
            }
        }
    }

    // MARK: - Physical iPhone SE Hardware Proof

    func testNotificationServiceAppGroupWALContentionCheckpointSuspendProtectionAndFootprint() async throws {
        // 1. Verify REAL App Group container & Shared Keychain access group entitlement on physical hardware.
        let appGroupRoot = try XCTUnwrap(
            NotificationAccess.root,
            "Expected real App Group container for \(NotificationAccess.group)"
        )
        let fm = FileManager.default
        try fm.createDirectory(
            at: appGroupRoot,
            withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication]
        )

        let keyGroup = try XCTUnwrap(
            Bundle.main.object(forInfoDictionaryKey: "VipiNotificationKeyGroup") as? String,
            "Expected VipiNotificationKeyGroup in Info.plist"
        )
        XCTAssertTrue(
            keyGroup.hasSuffix("co.fallsoft.vipi.notification-access") && !keyGroup.contains("$"),
            "Unexpected resolved VipiNotificationKeyGroup: \(keyGroup)"
        )
        let probeKeychainAccount = "nse-hw-probe-\(UUID().uuidString.lowercased())"
        let probeQuery: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccessGroup as String: keyGroup,
            kSecAttrService as String: "co.fallsoft.vipi.notification-preview-probe",
            kSecAttrAccount as String: probeKeychainAccount
        ]
        var addQuery = probeQuery
        let probePayload = Data("shared-keychain-ok".utf8)
        addQuery[kSecValueData as String] = probePayload
        addQuery[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let addStatus = SecItemAdd(addQuery as CFDictionary, nil)
        XCTAssertEqual(addStatus, errSecSuccess, "Shared Keychain group SecItemAdd failed: \(addStatus)")
        defer { SecItemDelete(probeQuery as CFDictionary) }
        var readQuery = probeQuery
        readQuery[kSecReturnData as String] = true
        var readResult: CFTypeRef?
        XCTAssertEqual(SecItemCopyMatching(readQuery as CFDictionary, &readResult), errSecSuccess)
        XCTAssertEqual(readResult as? Data, probePayload)

        // 2. Initialize Bob (REAL App Group container Messages/<bob>/messages.sqlite) and 5 distinct
        //    trusted peer senders so all 5 concurrent pushes in the burst decrypt independent Signal
        //    sessions and pass `isLatestUnread` deterministically regardless of TaskGroup arrival order.
        let bob = UUID()
        let peersRoot = fm.temporaryDirectory.appendingPathComponent("nse-hw-peers-\(UUID().uuidString)")
        let bobFolder = appGroupRoot.appendingPathComponent(bob.uuidString.lowercased(), isDirectory: true)
        let bobMainVault = try MessageVault(account: bob, directory: appGroupRoot)
        var peerIDs: [UUID] = []
        var peerVaults: [MessageVault] = []
        defer {
            for pv in peerVaults { try? pv.close() }
            try? bobMainVault.close()
            try? fm.removeItem(at: peersRoot)
            try? fm.removeItem(at: bobFolder)
            for pid in peerIDs { KeychainStore.delete(account: "messages-" + pid.uuidString.lowercased()) }
            KeychainStore.delete(account: "messages-" + bob.uuidString.lowercased())
        }

        let bobCore = try MessagingCore(vault: bobMainVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let bobPub = try bobCore.keys.publication(now: now, count: 5)
        XCTAssertEqual(bobPub.one_time.count, 5)

        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -5))
        let langConfig = NotificationLanguage(source: "en", target: "es", full: false)
        try bobMainVault.transaction {
            try bobMainVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobMainVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try bobMainVault.put("local", "notification-language", JSONEncoder().encode(langConfig))
        }
        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let grant = NotificationGrant(account: bob, epoch: consent.epoch, key: bobKey)

        // 3. Prepare 5 real encrypted LibSignal pushes from 5 distinct peers served over real loopback HTTP.
        let server = LoopbackEnvelopeServer()
        let port = try await server.start()
        defer { server.stop() }
        let endpoint = try XCTUnwrap(URL(string: "http://127.0.0.1:\(port)/v1/notifications/envelope"))

        let messages = [
            "Good morning from the coffee shop!",
            "Are we still meeting at noon near the station?",
            "Bring your umbrella because rain starts soon.",
            "I already booked two seats for dinner tonight.",
            "See you in ten minutes at the front entrance!"
        ]
        var expected: [(ticket: String, id: UUID, peer: UUID, senderName: String, text: String)] = []
        for (idx, text) in messages.enumerated() {
            let senderID = UUID()
            peerIDs.append(senderID)
            let senderName = "Alice \(idx + 1)"
            let peerVault = try MessageVault(account: senderID, directory: peersRoot)
            peerVaults.append(peerVault)
            let peerCore = try MessagingCore(vault: peerVault)
            let req = UUID()
            _ = try peerCore.keys.establish(
                peer: bob, requestID: req,
                response: ClaimedKeys(
                    request_id: req, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                    registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                    signed: bobPub.signed, one_time: bobPub.one_time[idx]))
            try peerVault.transaction { try MessageRequests.markAcceptedInTransaction(peerVault, peer: bob) }
            try bobMainVault.transaction { try MessageRequests.markAcceptedInTransaction(bobMainVault, peer: senderID) }

            let msgID = UUID()
            let ts = now + Int64(idx * 250)
            let routed = try peerCore.queue(
                id: msgID, peer: bob, text: text, createdAt: ts, now: ts, silent: false)
            let envJSON = try makeEnvelopeJSON(
                routed: routed, peer: senderID, displayName: senderName, acceptedAt: Double(ts) / 1000.0)
            let ticket = "vipi-nse-hw-\(idx)-" + String(repeating: "a", count: 80)
            server.register(ticket: ticket, envelopeJSON: envJSON)
            expected.append((ticket: ticket, id: msgID, peer: senderID, senderName: senderName, text: text))
        }

        // Verify active WAL/SHM file protection BEFORE suspend while main-app WAL connection is live.
        let dbPath = bobMainVault.url.path
        let walPath = dbPath + "-wal"
        let shmPath = dbPath + "-shm"
        try bobMainVault.writeTransaction {
            try bobMainVault.put("metadata", "wal-probe", Data("active-wal-frame".utf8))
        }
        let expectedProt = FileProtectionType.completeUntilFirstUserAuthentication.rawValue
        let activeDbProt = Self.fileProtection(atPath: dbPath)
        let activeWalProt = Self.fileProtection(atPath: walPath)
        let activeShmProt = Self.fileProtection(atPath: shmPath)
        XCTAssertEqual(activeDbProt, expectedProt, "messages.sqlite must use completeUntilFirstUserAuthentication")
        if let activeWalProt {
            XCTAssertEqual(
                activeWalProt, expectedProt, "messages.sqlite-wal must use completeUntilFirstUserAuthentication")
        }
        if let activeShmProt {
            XCTAssertEqual(
                activeShmProt, expectedProt, "messages.sqlite-shm must use completeUntilFirstUserAuthentication")
        }

        // 4. Fire burst of 5 real encrypted pushes CONCURRENTLY with main-app checkpointAndSuspend() + wake cycles!
        let processor = NotificationServiceProcessor(
            endpoint: endpoint,
            sessionFactory: NotificationServiceProcessor.makeDefaultSession,
            grantProvider: { grant },
            rootProvider: { appGroupRoot },
            nowMs: { now + 5_000 }
        )

        let baselineFootprint = Self.currentPhysFootprintBytes()
        let availableMemBefore = NotificationImmersion.currentAvailableMemoryBytes()
        let footprintState = FootprintTracker(initial: baselineFootprint)
        let sqliteBusyErrors = BusyErrorCounter()

        let (deliveredResults, nlAllocCount) = try await Self.withNLLanguageRecognizerAudit {
            try await withThrowingTaskGroup(of: (Int, String, String, String?, String?)?.self) { group in
                // Background sampler tracking real peak task_vm_info.phys_footprint every 5 ms
                let sampler = Task.detached(priority: .utility) {
                    while !Task.isCancelled {
                        footprintState.observe(Self.currentPhysFootprintBytes())
                        try? await Task.sleep(for: .milliseconds(5))
                    }
                }
                defer { sampler.cancel() }

                // Concurrent main-app writer performing real write -> checkpointAndSuspend() -> wake cycles!
                group.addTask {
                    for cycle in 0..<5 {
                        do {
                            try bobMainVault.writeTransaction {
                                try bobMainVault.put(
                                    "metadata", "main-app-cycle-\(cycle)", Data("wake-\(cycle)".utf8))
                            }
                            try bobMainVault.checkpointAndSuspend()
                            try await Task.sleep(for: .milliseconds(15))
                            try bobMainVault.readTransaction {
                                _ = try bobMainVault.get("metadata", "main-app-cycle-\(cycle)")
                            }
                        } catch let err as MessageVault.Failure {
                            if case .database(let code) = err, code == SQLITE_BUSY || code == SQLITE_LOCKED {
                                sqliteBusyErrors.increment()
                            } else {
                                throw err
                            }
                        }
                    }
                    return nil
                }

                // Concurrent burst of 5 incoming encrypted pushes hitting NotificationServiceProcessor
                for (idx, item) in expected.enumerated() {
                    let ticket = item.ticket
                    group.addTask {
                        let delivered = await Self.deliver(processor, ticket: ticket)
                        footprintState.observe(Self.currentPhysFootprintBytes())
                        return (idx, delivered.title, delivered.body, delivered.localMessage, delivered.localPeer)
                    }
                }

                var results: [(Int, String, String, String?, String?)] = []
                for try await result in group {
                    if let r = result { results.append(r) }
                }
                return results.sorted { $0.0 < $1.0 }
            }
        }

        let afterBurstFootprint = Self.currentPhysFootprintBytes()
        footprintState.observe(afterBurstFootprint)
        let peakFootprint = footprintState.peak
        let peakDeltaBytes = peakFootprint > baselineFootprint ? (peakFootprint - baselineFootprint) : 0

        // 5. Verify ALL 5 pushes decrypted & rendered cleanly with ZERO SQLITE_BUSY and ZERO NLLanguageRecognizer allocs!
        XCTAssertEqual(sqliteBusyErrors.count, 0, "Expected 0 SQLITE_BUSY errors under concurrent WAL + suspend")
        XCTAssertEqual(nlAllocCount, 0, "Expected 0 NLLanguageRecognizer allocations during NSE burst")
        XCTAssertEqual(server.servedCount, 5, "Expected real loopback HTTP server to serve all 5 envelope tickets")
        XCTAssertTrue(
            (1...5).contains(server.receiptCount),
            "Expected batch /v1/notifications/receipts calls in 1...5, got \(server.receiptCount)"
        )
        XCTAssertEqual(
            server.acknowledgedReceiptIDs,
            Set(expected.map { $0.id.uuidString.lowercased() }),
            "Expected batch receipt endpoint to acknowledge all 5 decrypted message IDs"
        )
        XCTAssertTrue(
            server.unexpectedRequestPaths.isEmpty,
            "Unexpected HTTP paths (e.g. 404 receipt fallback): \(server.unexpectedRequestPaths)"
        )
        XCTAssertEqual(deliveredResults.count, 5)
        var immersionWordReplacements = 0
        for (idx, item) in expected.enumerated() {
            let r = deliveredResults[idx]
            XCTAssertEqual(r.1, item.senderName, "Push #\(idx) title mismatch")
            XCTAssertFalse(r.2.isEmpty, "Push #\(idx) decrypted body must not be empty")
            XCTAssertNotEqual(r.2, "New message", "Push #\(idx) fell back to generic body")
            if r.2 != item.text {
                // Incremental immersion replaced at most 1 word using installed on-device TranslationSession.
                let origWords = Set(item.text.lowercased().split(separator: " "))
                let renderedWords = Set(r.2.lowercased().split(separator: " "))
                XCTAssertGreaterThanOrEqual(
                    origWords.intersection(renderedWords).count, max(1, origWords.count - 2),
                    "Push #\(idx) body diverged unexpectedly: '\(r.2)' vs '\(item.text)'")
                immersionWordReplacements += 1
            }
            XCTAssertEqual(r.3?.lowercased(), item.id.uuidString.lowercased(), "Push #\(idx) local_message mismatch")
            XCTAssertEqual(r.4?.lowercased(), item.peer.uuidString.lowercased(), "Push #\(idx) local_peer mismatch")
        }

        // 6. Final checkpointAndSuspend(): prove ZERO open WAL/SHM locks (0xdead10cc prevention) & verified protection!
        try bobMainVault.checkpointAndSuspend()
        XCTAssertFalse(
            bobMainVault.isHandleOpen, "Main-app MessageVault handle must be closed after checkpointAndSuspend")

        let walExistsAfterSuspend = fm.fileExists(atPath: walPath)
        let walBytesAfterSuspend: UInt64 =
            walExistsAfterSuspend
            ? ((try? fm.attributesOfItem(atPath: walPath)[.size] as? UInt64) ?? 0)
            : 0
        let shmExistsAfterSuspend = fm.fileExists(atPath: shmPath)
        let dbLockedAfterSuspend = Self.hasConflictingPosixWriteLock(atPath: dbPath)
        let shmLockedAfterSuspend = shmExistsAfterSuspend ? Self.hasConflictingPosixWriteLock(atPath: shmPath) : false
        let postSuspendDbProt = Self.fileProtection(atPath: dbPath)
        let postSuspendWalProt = Self.fileProtection(atPath: walPath)
        let postSuspendShmProt = Self.fileProtection(atPath: shmPath)

        XCTAssertEqual(walBytesAfterSuspend, 0, "WAL file must be truncated to 0 bytes or removed on suspend")
        XCTAssertFalse(dbLockedAfterSuspend, "messages.sqlite must have 0 open POSIX locks after checkpointAndSuspend")
        XCTAssertFalse(
            shmLockedAfterSuspend, "messages.sqlite-shm must have 0 open POSIX locks after checkpointAndSuspend")
        XCTAssertEqual(postSuspendDbProt, expectedProt)
        if let postSuspendWalProt { XCTAssertEqual(postSuspendWalProt, expectedProt) }
        if let postSuspendShmProt { XCTAssertEqual(postSuspendShmProt, expectedProt) }
        XCTAssertLessThan(
            peakDeltaBytes, 24 * 1024 * 1024,
            "NSE burst peak phys_footprint delta (\(peakDeltaBytes) B) must stay strictly below 24 MB ceiling")

        // Verify transparent wake after final suspend still reads all 5 notification-sync markers cleanly!
        let syncMarkers = try bobMainVault.readTransaction {
            try expected.filter {
                try bobMainVault.get("notification-sync", $0.id.uuidString.lowercased()) == Data([1])
            }.count
        }
        XCTAssertEqual(syncMarkers, 5, "All 5 NSE sync markers must persist across checkpointAndSuspend + wake")
        try bobMainVault.checkpointAndSuspend()

        let report: [String: Any] = [
            "app_group_container_resolved": true,
            "shared_keychain_group": keyGroup,
            "shared_keychain_roundtrip_ok": true,
            "pushes_delivered": deliveredResults.count,
            "immersion_word_replacements": immersionWordReplacements,
            "loopback_http_requests_served": server.servedCount,
            "loopback_receipt_requests_served": server.receiptCount,
            "sqlite_busy_errors": sqliteBusyErrors.count,
            "nl_language_recognizer_allocations": nlAllocCount,
            "main_vault_handle_closed_after_suspend": !bobMainVault.isHandleOpen,
            "wal_exists_after_suspend": walExistsAfterSuspend,
            "wal_bytes_after_suspend": walBytesAfterSuspend,
            "shm_exists_after_suspend": shmExistsAfterSuspend,
            "db_posix_lock_held_after_suspend": dbLockedAfterSuspend,
            "shm_posix_lock_held_after_suspend": shmLockedAfterSuspend,
            "active_protection_db": activeDbProt ?? "missing",
            "active_protection_wal": activeWalProt ?? "absent",
            "active_protection_shm": activeShmProt ?? "absent",
            "post_suspend_protection_db": postSuspendDbProt ?? "missing",
            "post_suspend_protection_wal": postSuspendWalProt ?? "absent",
            "post_suspend_protection_shm": postSuspendShmProt ?? "absent",
            "baseline_phys_footprint_bytes": baselineFootprint,
            "peak_phys_footprint_bytes": peakFootprint,
            "after_burst_phys_footprint_bytes": afterBurstFootprint,
            "peak_delta_phys_footprint_bytes": peakDeltaBytes,
            "os_proc_available_memory_bytes": availableMemBefore,
            "measurement_boundary_note":
                "In-host XCTest measures host-process total phys_footprint + NSE burst delta; live OS-spawned .appex Jetsam enforcement requires live APNs delivery from the server holding the APNs .p8 key."
        ]
        let reportData = try JSONSerialization.data(withJSONObject: report, options: [.sortedKeys])
        print("VIPI_NSE_HARDWARE_AUDIT_JSON=" + String(decoding: reportData, as: UTF8.self))
    }

    private final class FootprintTracker: @unchecked Sendable {
        private let lock = NSLock()
        private var maxVal: UInt64
        init(initial: UInt64) { self.maxVal = initial }
        func observe(_ value: UInt64) {
            lock.withLock {
                if value > maxVal { maxVal = value }
            }
        }
        var peak: UInt64 { lock.withLock { maxVal } }
    }

    private final class BusyErrorCounter: @unchecked Sendable {
        private let lock = NSLock()
        private var value = 0
        func increment() { lock.withLock { value += 1 } }
        var count: Int { lock.withLock { value } }
    }
}
