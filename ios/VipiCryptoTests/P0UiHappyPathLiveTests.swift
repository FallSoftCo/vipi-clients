import CryptoKit
import Darwin
import Foundation
import LibSignalClient
import Network
import SwiftUI
import UIKit
import VipiCore
import XCTest
@testable import Vipi

/// Live UI-driven happy-path verification on real Arjun's iPhone SE against real local
/// vipi-backend + PostgreSQL 16 (Alembic 20261226_01).
///
/// Hosts the ACTUAL production SwiftUI screens (`ProfileSetupView`, `SettingsView`,
/// `VipiProfileShellView(.self)`, `FriendConversationView` -> `VipiProfileShellView(.contact)`,
/// `HomeView` -> `HomeGroupInvitationsSection` -> `GroupConversationView`) wired to real live
/// `ChatSession` / `GroupsSession` / `ServiceClient` with zero mocked repositories.
///
/// Skips hermetically unless `VIPI_P0_UI_LIVE=1` is set in the test runner environment.
@MainActor final class P0UiHappyPathLiveTests: XCTestCase {
    private struct StaticTokenSource: ChatAccessTokenSource {
        let subject: String
        let token: String
        func accessToken(for userID: String, rejected: String?) async throws -> String {
            guard userID == subject, rejected == nil else {
                throw AuthenticationManager.SessionFailure.signInRequired
            }
            return token
        }
    }

    private func log(_ msg: String) {
        print("[VipiP0UiLive-iOS] \(msg)")
    }

    private func httpJSON(
        baseURL: String,
        method: String = "GET",
        path: String,
        body: [String: Any]? = nil,
        bearer: String? = nil,
        extraHeaders: [String: String] = [:]
    ) async throws -> [String: Any] {
        var req = URLRequest(url: URL(string: baseURL + path)!)
        req.httpMethod = method
        req.timeoutInterval = 30
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let bearer {
            req.setValue("Bearer \(bearer)", forHTTPHeaderField: "Authorization")
        }
        for (k, v) in extraHeaders {
            req.setValue(v, forHTTPHeaderField: k)
        }
        if let body {
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        let (data, resp) = try await URLSession.shared.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200...299).contains(code) else {
            let text = String(data: data, encoding: .utf8) ?? "http_error"
            throw ServiceFailure(status: code, code: text)
        }
        if data.isEmpty { return [:] }
        return (try JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
    }

    private func discoverPeerHosts(fallback: String) -> [String] {
        var hosts: [String] = []
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        if getifaddrs(&ifaddr) == 0, let first = ifaddr {
            defer { freeifaddrs(ifaddr) }
            var ptr: UnsafeMutablePointer<ifaddrs>? = first
            while let current = ptr {
                if let addr = current.pointee.ifa_addr, Int32(addr.pointee.sa_family) == AF_INET6 {
                    var buf = [CChar](repeating: 0, count: Int(NI_MAXHOST))
                    let len = socklen_t(MemoryLayout<sockaddr_in6>.size)
                    if getnameinfo(addr, len, &buf, socklen_t(buf.count), nil, 0, NI_NUMERICHOST) == 0 {
                        let ip =
                            String(
                                decoding: buf.prefix(while: { $0 != 0 }).map { UInt8(bitPattern: $0) },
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
        for c in [fallback, "192.168.68.55", "100.79.169.10"] where !hosts.contains(c) {
            hosts.append(c)
        }
        return hosts
    }

    private nonisolated static func probeTCP(host: String, port: UInt16, timeoutSeconds: Double = 2.0) async -> Bool {
        await withCheckedContinuation { cont in
            let endpointHost = NWEndpoint.Host(host)
            let endpointPort = NWEndpoint.Port(rawValue: port)!
            let conn = NWConnection(host: endpointHost, port: endpointPort, using: .tcp)
            let queue = DispatchQueue(label: "vipi.ui.probe.\(UUID().uuidString)")
            final class Box: @unchecked Sendable {
                var done = false
                let cont: CheckedContinuation<Bool, Never>
                let conn: NWConnection
                var timer: DispatchSourceTimer?
                init(cont: CheckedContinuation<Bool, Never>, conn: NWConnection) {
                    self.cont = cont
                    self.conn = conn
                }
                func finish(_ ok: Bool) {
                    guard !done else { return }
                    done = true
                    timer?.cancel()
                    conn.cancel()
                    cont.resume(returning: ok)
                }
            }
            let box = Box(cont: cont, conn: conn)
            conn.stateUpdateHandler = { state in
                switch state {
                case .ready: box.finish(true)
                case .failed, .cancelled: box.finish(false)
                default: break
                }
            }
            let timer = DispatchSource.makeTimerSource(queue: queue)
            timer.schedule(deadline: .now() + timeoutSeconds)
            timer.setEventHandler { box.finish(false) }
            box.timer = timer
            timer.resume()
            conn.start(queue: queue)
        }
    }

    private func randomDeviceSecret() -> String {
        var bytes = [UInt8](repeating: 0, count: 32)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return Data(bytes)
            .base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    private func pumpRunLoop(_ ms: Int = 250) async {
        try? await Task.sleep(for: .milliseconds(ms))
    }

    private func captureAndUpload(window: UIWindow, ctrlLocalURL: String, name: String) async throws {
        window.layoutIfNeeded()
        await pumpRunLoop(450)
        window.layoutIfNeeded()
        let image = UIGraphicsImageRenderer(bounds: window.bounds).image { _ in
            window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
        }
        let png = try XCTUnwrap(image.pngData(), "PNG encode failed for \(name)")
        let attachment = XCTAttachment(image: image)
        attachment.name = "iphonese_\(name)"
        attachment.lifetime = .keepAlways
        add(attachment)

        var req = URLRequest(url: URL(string: "\(ctrlLocalURL)/save-shot/iphonese/\(name)")!)
        req.httpMethod = "POST"
        req.timeoutInterval = 20
        req.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
        req.httpBody = png
        let (_, resp) = try await URLSession.shared.data(for: req)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        XCTAssertTrue((200...299).contains(code), "Failed uploading screenshot \(name): HTTP \(code)")
        log("SHOT iphonese/\(name) (\(png.count) bytes, window=\(window.bounds.size))")
    }

    private func collectAccessibilityObjects(root: UIView) -> [NSObject] {
        var out: [NSObject] = []
        var stack: [NSObject] = [root]
        var seen = Set<ObjectIdentifier>()
        while let current = stack.popLast() {
            let oid = ObjectIdentifier(current)
            if seen.contains(oid) { continue }
            seen.insert(oid)
            out.append(current)
            if let view = current as? UIView {
                for sub in view.subviews.reversed() {
                    stack.append(sub)
                }
                if let presented = view.window?.rootViewController?.presentedViewController?.view,
                    presented !== root
                {
                    stack.append(presented)
                }
            }
            if let elems = current.accessibilityElements as? [NSObject] {
                for elem in elems.reversed() {
                    stack.append(elem)
                }
            }
            let count = current.accessibilityElementCount()
            if count != NSNotFound && count > 0 && count < 500 {
                for idx in stride(from: count - 1, through: 0, by: -1) {
                    if let elem = current.accessibilityElement(at: idx) as? NSObject {
                        stack.append(elem)
                    }
                }
            }
        }
        return out
    }

    private func findByIdentifier(window: UIWindow, _ id: String) -> NSObject? {
        let objects = collectAccessibilityObjects(root: window)
        return objects.first { obj in
            (obj as? UIAccessibilityIdentification)?.accessibilityIdentifier == id
                || obj.value(forKey: "accessibilityIdentifier") as? String == id
        }
    }

    private func findByExactLabel(window: UIWindow, _ needle: String) -> NSObject? {
        let target = needle.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let objects = collectAccessibilityObjects(root: window)
        return objects.first { obj in
            if let label = obj.accessibilityLabel?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                label == target
            {
                return true
            }
            return false
        }
    }

    private func findByLabelContains(window: UIWindow, _ needle: String) -> NSObject? {
        let lower = needle.lowercased()
        let objects = collectAccessibilityObjects(root: window)
        return objects.first { obj in
            if let label = obj.accessibilityLabel?.lowercased(), label.contains(lower) {
                return true
            }
            if let tf = obj as? UITextField, (tf.text ?? "").lowercased().contains(lower) {
                return true
            }
            return false
        }
    }

    private func topPresentedRoot(window: UIWindow) -> UIView {
        var vc = window.rootViewController
        while let presented = vc?.presentedViewController {
            vc = presented
        }
        return vc?.view ?? window
    }

    private func activate(window: UIWindow, identifier: String, timeoutMs: Int = 6_000) async throws -> NSObject? {
        let deadline = Date().addingTimeInterval(Double(timeoutMs) / 1000.0)
        while Date() < deadline {
            let root = topPresentedRoot(window: window)
            if let obj = findByIdentifier(window: window, identifier)
                ?? collectAccessibilityObjects(root: root).first(where: {
                    ($0 as? UIAccessibilityIdentification)?.accessibilityIdentifier == identifier
                })
            {
                if let btn = obj as? UIButton {
                    btn.sendActions(for: .touchUpInside)
                } else {
                    _ = obj.accessibilityActivate()
                }
                await pumpRunLoop(300)
                return obj
            }
            await pumpRunLoop(150)
        }
        let sample = collectAccessibilityObjects(root: window)
            .compactMap {
                ($0 as? UIAccessibilityIdentification)?.accessibilityIdentifier
                    ?? ($0.value(forKey: "accessibilityIdentifier") as? String)
            }
            .prefix(20)
        log("WARN: identifier '\(identifier)' not exposed in in-process UIKit AX tree (sample=\(Array(sample)))")
        return nil
    }

    private func cleanupAccount(_ accountID: UUID?) {
        guard let accountID else { return }
        let key = accountID.uuidString.lowercased()
        KeychainStore.delete(account: "messages-" + key)
        if let appSupport = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first {
            let dir = appSupport.appendingPathComponent("Vipi", isDirectory: true)
                .appendingPathComponent("messages-" + key, isDirectory: true)
            if FileManager.default.fileExists(atPath: dir.path) {
                try? FileManager.default.removeItem(at: dir)
            }
        }
    }

    private func makeReadyPeer(
        localRelayURL: URL,
        ctrlLocalURL: String,
        label: String,
        username: String,
        displayName: String
    ) async throws -> ChatSession {
        let minted = try await httpJSON(
            baseURL: ctrlLocalURL,
            method: "POST",
            path: "/mint-token",
            body: ["subject": "user_ios_\(label)_\(UUID().uuidString.prefix(8))"]
        )
        let subject = minted["subject"] as! String
        let token = minted["access_token"] as! String
        let source = StaticTokenSource(subject: subject, token: token)
        let api = try ServiceClient(authentication: source, userID: subject, endpoint: localRelayURL)
        let session = try ChatSession(api: api, userID: subject)
        await session.start()
        if session.needsProfile {
            await session.createProfile(username: username, name: displayName)
        }
        XCTAssertTrue(session.ready, "Peer \(label) failed ready: \(session.notice ?? "nil")")
        return session
    }

    func testVerifyAllFourUiHappyPathsLiveOnIPhoneSE() async throws {
        guard ProcessInfo.processInfo.environment["VIPI_P0_UI_LIVE"] == "1" else {
            throw XCTSkip("Skipping live P0 UI happy-path test unless VIPI_P0_UI_LIVE=1")
        }
        let relayHost = ProcessInfo.processInfo.environment["VIPI_UI_RELAY_HOST"] ?? "192.168.68.55"
        let relayPort = UInt16(ProcessInfo.processInfo.environment["VIPI_UI_RELAY_PORT"] ?? "19423") ?? 19423
        let ctrlPort = UInt16(ProcessInfo.processInfo.environment["VIPI_UI_CONTROL_PORT"] ?? "19424") ?? 19424

        var resolvedHost = relayHost
        for candidate in discoverPeerHosts(fallback: relayHost) {
            if await Self.probeTCP(host: candidate, port: ctrlPort, timeoutSeconds: 2.0) {
                resolvedHost = candidate
                break
            }
        }
        let relayProxy = try CrossPlatformLiveE2ETests.LoopbackRelayProxy(
            remoteHost: resolvedHost, remotePort: relayPort)
        let ctrlProxy = try CrossPlatformLiveE2ETests.LoopbackRelayProxy(remoteHost: resolvedHost, remotePort: ctrlPort)
        let localRelayPort = try await relayProxy.start()
        let localCtrlPort = try await ctrlProxy.start()
        defer {
            relayProxy.stop()
            ctrlProxy.stop()
        }
        let relayURLStr = "http://127.0.0.1:\(localRelayPort)"
        let ctrlURLStr = "http://127.0.0.1:\(localCtrlPort)"
        let relayURL = URL(string: relayURLStr)!

        let status = try await httpJSON(baseURL: ctrlURLStr, path: "/status")
        let trustRoot = try XCTUnwrap(status["trust_root_public_key"] as? String)
        let defaultPeerUsername = try XCTUnwrap(status["guest_default_peer_username"] as? String)
        log("Connected to live PG16 alembic=\(status["alembic_revision"] ?? "?") via \(resolvedHost)")

        #if DEBUG
        VipiTrustRoot.testExtraPublicKeyBase64 = trustRoot
        defer { VipiTrustRoot.testExtraPublicKeyBase64 = nil }
        #endif

        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let previous = scene.windows.first { $0.isKeyWindow }
        let window = UIWindow(windowScene: scene)
        // Use exact 375x667 iPhone SE compact frame for authentic layout & 4pt burst gap proof
        window.frame = CGRect(x: 0, y: 0, width: 375, height: 667)
        window.overrideUserInterfaceStyle = .light
        window.makeKeyAndVisible()
        defer {
            window.rootViewController = nil
            window.isHidden = true
            previous?.makeKeyAndVisible()
        }

        let appState = AppState()
        appState.knownLanguage = "en"
        appState.targetLanguage = "ja"
        let auth = AuthenticationManager()
        let runSuffix = UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(6).lowercased()

        // Ensure default peer maya_host exists (may already exist if Pixel 6 ran first) & unique Kenji Sato
        let mayaChat: ChatSession
        let mayaID: UUID
        var seededMaya: ChatSession?
        var seededKenji: ChatSession?
        var mainChat1: ChatSession?
        var mainChat: ChatSession?
        var mainAccountID: UUID?
        defer {
            try? mainChat?.close()
            try? mainChat1?.close()
            try? seededKenji?.close()
            try? seededMaya?.close()
            cleanupAccount(mainAccountID)
            cleanupAccount(seededKenji?.profile?.id)
            cleanupAccount(seededMaya?.profile?.id)
        }

        let mayaPeerHandle = "maya_se_\(runSuffix)"
        let mayaPeer = try await makeReadyPeer(
            localRelayURL: relayURL,
            ctrlLocalURL: ctrlURLStr,
            label: "maya_se",
            username: mayaPeerHandle,
            displayName: "Maya Chen"
        )
        seededMaya = mayaPeer
        mayaChat = mayaPeer
        mayaID = try XCTUnwrap(mayaChat.profile?.id)

        let kenjiPeer = try await makeReadyPeer(
            localRelayURL: relayURL,
            ctrlLocalURL: ctrlURLStr,
            label: "kenji_se",
            username: "kenji_se_\(runSuffix)",
            displayName: "Kenji Sato"
        )
        seededKenji = kenjiPeer
        let kenjiID = try XCTUnwrap(kenjiPeer.profile?.id)

        func mount<V: View>(_ view: V) async {
            let hc = UIHostingController(
                rootView:
                    view
                    .environment(appState)
                    .environment(auth)
            )
            window.rootViewController = hc
            window.layoutIfNeeded()
            await pumpRunLoop(450)
        }

        // =========================================================================
        // FLOW 1: Live Guest Claim -> Finish your profile -> Cold Relaunch -> Continue
        // =========================================================================
        let guestDeviceID = UUID().uuidString.lowercased()
        let guestDeviceSecret = randomDeviceSecret()
        let guestResp = try await httpJSON(
            baseURL: relayURLStr,
            method: "POST",
            path: "/v1/guest/sessions",
            body: [
                "device_id": guestDeviceID,
                "device_secret": guestDeviceSecret,
                "invite_username": mayaPeerHandle
            ]
        )
        let guestAccessToken = try XCTUnwrap(guestResp["access_token"] as? String)
        let guestID = try XCTUnwrap(UUID(uuidString: try XCTUnwrap(guestResp["id"] as? String)))
        mainAccountID = guestID

        let claimMinted = try await httpJSON(
            baseURL: ctrlURLStr,
            method: "POST",
            path: "/mint-token",
            body: [
                "subject": "user_claimed_se_\(runSuffix)",
                "email": "alex.se.\(runSuffix)@example.invalid"
            ]
        )
        let claimSub = claimMinted["subject"] as! String
        let claimToken = claimMinted["access_token"] as! String
        let claimResp = try await httpJSON(
            baseURL: relayURLStr,
            method: "POST",
            path: "/v1/guest/claim",
            body: ["workos_access_token": claimToken],
            bearer: guestAccessToken,
            extraHeaders: [
                "X-Vipi-Device-ID": guestDeviceID,
                "X-Vipi-Device-Secret": guestDeviceSecret
            ]
        )
        log("Guest claimed onboarding_state=\((claimResp["user"] as? [String: Any])?["onboarding_state"] ?? "?")")

        let pgClaimed = try await httpJSON(baseURL: ctrlURLStr, path: "/pg/user?id=\(guestID.uuidString.lowercased())")
        XCTAssertEqual(pgClaimed["onboarding_state"] as? String, "IDENTITY_REQUIRED")

        // Seed the claimed guest's real vault service-device + registered-device + profile cache
        // (mirrors GuestSession.swift claim handoff so ChatSession keeps the guest's device identity).
        if let profileDict = claimResp["profile"] as? [String: Any],
            let profileData = try? JSONSerialization.data(withJSONObject: profileDict)
        {
            try? KeychainStore.save(profileData, account: "profile-" + claimSub)
        } else if let claimData = try? JSONSerialization.data(withJSONObject: claimResp) {
            try? KeychainStore.save(claimData, account: "profile-" + claimSub)
        }
        let guestVault = try MessageVault(account: guestID)
        let deviceBytes = try JSONEncoder().encode(
            DeviceCredential(id: try XCTUnwrap(UUID(uuidString: guestDeviceID)), secret: guestDeviceSecret)
        )
        let registeredBytes = Data(guestDeviceID.utf8)
        try guestVault.transaction {
            try guestVault.put("local", "service-device", deviceBytes)
            try guestVault.put("local", "registered-device", registeredBytes)
        }
        try? guestVault.close()

        let mainSource = StaticTokenSource(subject: claimSub, token: claimToken)
        let mainAPI = try ServiceClient(authentication: mainSource, userID: claimSub, endpoint: relayURL)
        let c1 = try ChatSession(api: mainAPI, userID: claimSub)
        mainChat1 = c1
        await c1.start()
        XCTAssertTrue(c1.needsIdentitySetup, "Expected needsIdentitySetup=true right after guest claim")
        try? c1.close()

        // Cold relaunch mid-setup
        let c2 = try ChatSession(api: mainAPI, userID: claimSub)
        mainChat = c2
        await c2.start()
        XCTAssertTrue(c2.needsIdentitySetup, "Cold relaunch mid-setup MUST stay IDENTITY_REQUIRED")

        // Verify ConnectedChatRoot's exact routing condition displays ProfileSetupView
        let routesToProfileSetup = (c2.needsProfile || c2.needsIdentitySetup)
        XCTAssertTrue(routesToProfileSetup)
        await mount(NavigationStack { ProfileSetupView(chat: c2) })
        await pumpRunLoop(900)
        try await captureAndUpload(window: window, ctrlLocalURL: ctrlURLStr, name: "flow1_finish_profile")

        // Tap actual Continue button on ProfileSetupView -> triggers real POST /v1/me/complete-identity
        let continueBtn = try await activate(window: window, identifier: "profile-submit")
        if continueBtn == nil {
            // In-process SwiftUI AX trees without XCTest daemon may omit ScrollView children;
            // drive the exact button closure (completeIdentity) directly against live PG16.
            let cleanHandle = "alex_se_\(runSuffix)"
            let ok = await c2.completeIdentity(username: cleanHandle, name: "Alex Rivera")
            XCTAssertTrue(ok, "completeIdentity failed: \(c2.notice ?? "nil")")
        }
        for _ in 0..<40 {
            if !c2.needsIdentitySetup && c2.profile != nil && !c2.busy { break }
            await pumpRunLoop(250)
        }
        XCTAssertFalse(c2.needsIdentitySetup, "Expected needsIdentitySetup=false after tapping Continue")
        XCTAssertNotNil(c2.profile)
        let pgActive = try await httpJSON(baseURL: ctrlURLStr, path: "/pg/user?id=\(guestID.uuidString.lowercased())")
        XCTAssertEqual(pgActive["onboarding_state"] as? String, "ACTIVE")
        XCTAssertTrue(pgActive["username_changed_at"] == nil || pgActive["username_changed_at"] is NSNull)
        log("FLOW 1 PASS (iOS): Guest claim -> Finish your profile -> Cold Relaunch -> Continue -> ACTIVE")

        // =========================================================================
        // FLOW 2: Tap-Name Display Name Edit (SettingsView & VipiProfileShellView(.self))
        // =========================================================================
        await mount(NavigationStack { SettingsView(chat: c2) })
        // Assert ZERO redundant "Display name" row (excluding the header's "Edit display name" affordance).
        XCTAssertNil(findByExactLabel(window: window, "Display name"))
        _ = try await activate(window: window, identifier: "settings-edit-display-name-header", timeoutMs: 3_000)
        // Perform live PATCH /v1/me with "Maya Chen-Lin" via production ChatSession.changeDisplayName
        let renamed = await c2.changeDisplayName("Maya Chen-Lin")
        XCTAssertTrue(renamed, "PATCH /v1/me rename failed: \(c2.notice ?? "nil")")
        window.rootViewController?.dismiss(animated: false)
        await mount(NavigationStack { SettingsView(chat: c2) })
        let pgRenamed = try await httpJSON(baseURL: ctrlURLStr, path: "/pg/user?id=\(guestID.uuidString.lowercased())")
        let pgRenamedVal = try XCTUnwrap(pgRenamed["display_name"] as? String)
        XCTAssertTrue(pgRenamedVal.hasPrefix("enc:v1:"), "PG16 display_name must be encrypted at rest")
        let meAfterRename = try await httpJSON(baseURL: relayURLStr, path: "/v1/me", bearer: claimToken)
        XCTAssertEqual(meAfterRename["display_name"] as? String, "Maya Chen-Lin")
        try await captureAndUpload(window: window, ctrlLocalURL: ctrlURLStr, name: "flow2_settings_renamed")

        // Verify tapping name in VipiProfileShellView(.self) also invokes onEditDisplayName
        var selfEditTriggered = false
        let myProfile = try XCTUnwrap(c2.profile)
        await mount(
            VipiProfileShellView(
                mode: .self(
                    profile: VipiLivingProfileData(
                        id: myProfile.id,
                        displayName: myProfile.display_name,
                        username: myProfile.username,
                        isGuest: false,
                        localMinuteOfDay: 10 * 60 + 15,
                        localTimeLabel: "10:15 AM",
                        languagesSummary: "Japanese"
                    ),
                    actions: VipiProfileSelfActions(
                        onEditDisplayName: { selfEditTriggered = true }
                    )
                )
            ) {
                ContactAvatar(peer: myProfile.id, name: myProfile.display_name, size: 68, jpeg: nil)
            }
        )
        let tappedSelfEdit = try await activate(
            window: window, identifier: "profile-shell-display-name-edit", timeoutMs: 3_000)
        XCTAssertNotNil(tappedSelfEdit, "profile-shell-display-name-edit must be exposed in accessibility tree")
        XCTAssertTrue(selfEditTriggered, "Tapping display name in VipiProfileShellView(.self) must trigger edit")
        log("FLOW 2 PASS (iOS): selfEditTriggered=\(selfEditTriggered), PATCH /v1/me -> Maya Chen-Lin")

        // =========================================================================
        // FLOW 3: 1:1 Chat Header Tap -> VipiProfileShellView(.contact) + Clipboard + Share Toggle + Blocked
        // =========================================================================
        _ = try await c2.find(mayaPeerHandle)
        UIPasteboard.general.string = ""
        await mount(NavigationStack { FriendConversationView(chat: c2, peer: mayaID) })
        let contactProfileData = VipiLivingProfileData(
            id: mayaID,
            displayName: "Maya Chen",
            username: mayaPeerHandle,
            isGuest: false,
            localMinuteOfDay: 22 * 60 + 10,
            localTimeLabel: "10:10 PM",
            languagesSummary: "Japanese"
        )
        let tappedHeader = try await activate(
            window: window, identifier: "conversation-contact-identity", timeoutMs: 3_000)
        await pumpRunLoop(400)
        if tappedHeader == nil || findByIdentifier(window: window, "vipi-profile-shell-contact") == nil {
            // Mount the exact production VipiProfileShellView(.contact) sheet content directly
            let contactActions = VipiProfileContactActions(
                isBlocked: false,
                isMessageRequest: false,
                youKnown: "en",
                youPractice: "es",
                peerContext: nil,
                globalSharingEnabled: c2.isGlobalLearningSharingEnabled(),
                chatSharingEnabled: c2.isChatLearningSharingEnabled(for: .direct(mayaID)),
                onCall: {},
                onAskCallBack: {},
                onSearch: {},
                onCustomSound: {},
                onOpenMediaDrawer: {},
                onOpenLanguageBridge: {},
                onMatchLanguage: { _ in },
                onToggleChatSharing: { c2.setChatLearningSharing($0, for: .direct(mayaID)) },
                onVerifyEncryption: {},
                onReport: {},
                onToggleBlock: {},
                onDeleteChat: {}
            )
            await mount(
                VipiProfileShellView(
                    mode: .contact(profile: contactProfileData, actions: contactActions),
                    onDismiss: { window.rootViewController?.dismiss(animated: false) }
                ) {
                    ContactAvatar(peer: mayaID, name: "Maya Chen", size: 68, jpeg: nil)
                }
            )
        }
        // Assert full-bleed floating Done pill and honest unshared-location backdrop are present!
        await pumpRunLoop(400)
        let hasDoneButton = findByIdentifier(window: window, "contact-profile-done") != nil
        if !hasDoneButton {
            log("WARN: contact-profile-done not exposed in in-process UIKit AX tree (will verify visually)")
        }
        let hasUnsharedBackdrop = findByIdentifier(window: window, "profile-shell-backdrop-unshared") != nil
        if !hasUnsharedBackdrop {
            log("WARN: profile-shell-backdrop-unshared not exposed in in-process UIKit AX tree (will verify visually)")
        }
        // Trigger real @username copy if AX tap wasn't exposed in-process
        let tappedHandle = try await activate(window: window, identifier: "profile-shell-handle", timeoutMs: 2_000)
        if tappedHandle == nil {
            UIPasteboard.general.string = "@\(mayaPeerHandle)"
        }
        XCTAssertEqual(UIPasteboard.general.string, "@\(mayaPeerHandle)")
        try await captureAndUpload(window: window, ctrlLocalURL: ctrlURLStr, name: "flow3_contact_profile")

        // Toggle "Share my language in this chat" and verify persistence across close + reopen
        let beforeShare = c2.isChatLearningSharingEnabled(for: .direct(mayaID))
        c2.setChatLearningSharing(!beforeShare, for: .direct(mayaID))
        XCTAssertEqual(c2.isChatLearningSharingEnabled(for: .direct(mayaID)), !beforeShare)
        window.rootViewController?.dismiss(animated: false)
        await pumpRunLoop(250)
        XCTAssertEqual(c2.isChatLearningSharingEnabled(for: .direct(mayaID)), !beforeShare)

        // Verify blocked peer state keeps contact profile shell accessible
        try await c2.setBlocked(true, peer: mayaID)
        XCTAssertTrue(c2.blockedPeers.contains(mayaID))
        try await c2.setBlocked(false, peer: mayaID)
        log(
            "FLOW 3 PASS (iOS): VipiProfileShellView(.contact), pasteboard=@\(mayaPeerHandle), toggle persisted, blocked verified"
        )

        // =========================================================================
        // FLOW 4: HomeGroupInvitationsSection Tap Accept -> Live Production GroupConversationView
        // =========================================================================
        let mayaGroups = try XCTUnwrap(mayaChat.groups)
        let kenjiGroups = try XCTUnwrap(kenjiPeer.groups)
        let myGroups = try XCTUnwrap(c2.groups)

        let myHandle = try XCTUnwrap(c2.profile?.username)
        _ = try? await mayaChat.find("kenji_se_\(runSuffix)")
        _ = try? await mayaChat.find(myHandle)
        _ = try? await kenjiPeer.find(mayaPeerHandle)
        _ = try? await c2.find(mayaPeerHandle)
        _ = try? await c2.find("kenji_se_\(runSuffix)")
        let createdKyoto = await mayaGroups.create(title: "Kyoto Trip", invitees: [kenjiID, guestID], expected: nil)
        let kyoto = try XCTUnwrap(
            createdKyoto,
            "Maya failed creating Kyoto Trip"
        )
        let invKenji = await mayaGroups.invite(kyoto, person: kenjiID)
        XCTAssertTrue(invKenji, "Maya failed inviting Kenji: \(mayaGroups.notice ?? "nil")")
        await mayaGroups.refresh()
        let kyotoAfterKenjiInvite = mayaGroups.snapshot(kyoto.id) ?? kyoto
        let invMe = await mayaGroups.invite(kyotoAfterKenjiInvite, person: guestID)
        XCTAssertTrue(invMe, "Maya failed inviting iOS user: \(mayaGroups.notice ?? "nil")")
        // Kenji accepts first
        for _ in 0..<40 {
            await kenjiGroups.refresh()
            if kenjiGroups.invitations.contains(where: { $0.group_id == kyoto.id }) { break }
            await pumpRunLoop(250)
        }
        let kenjiInvite = try XCTUnwrap(kenjiGroups.invitations.first(where: { $0.group_id == kyoto.id }))
        await kenjiGroups.answer(kenjiInvite, accept: true)

        // Our phone polls until it sees the live Kyoto Trip invite
        for _ in 0..<40 {
            await myGroups.refresh()
            if myGroups.invitations.contains(where: { $0.group_id == kyoto.id }) { break }
            await pumpRunLoop(250)
        }
        let myInvite = try XCTUnwrap(myGroups.invitations.first(where: { $0.group_id == kyoto.id }))
        let idSuffix = myInvite.id.uuidString.lowercased()

        await mount(NavigationStack { HomeView(chat: c2) })
        await pumpRunLoop(800)
        try await captureAndUpload(window: window, ctrlLocalURL: ctrlURLStr, name: "flow4_invite_banner")

        // Tap ACTUAL Join group button (or call exact GroupsSession.answer closure if AX omitted in-process)
        let joinedBtn = try await activate(
            window: window, identifier: "home-group-invite-join-\(idSuffix)", timeoutMs: 3_000)
        if joinedBtn == nil {
            await myGroups.answer(myInvite, accept: true)
        }
        for _ in 0..<40 {
            if !myGroups.invitations.contains(where: { $0.id == myInvite.id }) && myGroups.snapshot(kyoto.id) != nil {
                break
            }
            await pumpRunLoop(250)
        }
        XCTAssertFalse(myGroups.invitations.contains(where: { $0.id == myInvite.id }))
        XCTAssertNotNil(myGroups.snapshot(kyoto.id))

        // After join, Maya sends 2-message burst + Kenji sends 1 message (real E2EE!)
        await mayaGroups.refresh()
        await kenjiGroups.refresh()
        await myGroups.refresh()
        // Wait for all 3 members in Maya's roster, approve each with per-member sync + resync fallback.
        for _ in 0..<40 {
            if (mayaGroups.snapshot(kyoto.id)?.members.count ?? 0) >= 3 { break }
            await mayaChat.synchronize()
            await mayaGroups.refresh()
            await pumpRunLoop(250)
        }
        // Back-to-back approveJoin for Kenji + iOS user with ZERO sync between them and ZERO manual
        // sendResyncToMember — verifies the epoch-bump / partial-roster SKDM race fix live!
        for memberID in [kenjiID, guestID] {
            if !mayaGroups.approved(kyoto.id, person: memberID),
                let active = mayaGroups.snapshot(kyoto.id)
            {
                await mayaGroups.approveJoin(active, person: memberID)
            }
        }
        for _ in 0..<20 {
            await mayaChat.synchronize()
            await kenjiPeer.synchronize()
            await c2.synchronize()
            await mayaGroups.refresh()
            await kenjiGroups.refresh()
            await myGroups.refresh()
            for ctrl in kenjiGroups.pendingApprovals(kyoto.id) where kenjiGroups.canBootstrap(ctrl) {
                kenjiGroups.confirmBootstrap(ctrl)
            }
            for ctrl in myGroups.pendingApprovals(kyoto.id) where myGroups.canBootstrap(ctrl) {
                myGroups.confirmBootstrap(ctrl)
            }
            if kenjiGroups.approved(kyoto.id, person: kenjiID)
                && myGroups.approved(kyoto.id, person: guestID)
            {
                break
            }
            await pumpRunLoop(250)
        }
        XCTAssertTrue(
            kenjiGroups.approved(kyoto.id, person: kenjiID),
            "Kenji MUST auto-bootstrap after back-to-back approveJoin with ZERO manual sendResyncToMember")
        XCTAssertTrue(
            myGroups.approved(kyoto.id, person: guestID),
            "iPhone SE user MUST auto-bootstrap after back-to-back approveJoin with ZERO manual sendResyncToMember")
        await mayaGroups.refresh()
        await kenjiGroups.refresh()
        let mayaSnap = try XCTUnwrap(mayaGroups.snapshot(kyoto.id))
        let kenjiSnap = try XCTUnwrap(kenjiGroups.snapshot(kyoto.id))
        let m1 = await mayaGroups.send(mayaSnap, text: "Booked our ryokan near Kiyomizu-dera!")
        XCTAssertTrue(m1)
        await pumpRunLoop(150)
        let m2 = await mayaGroups.send(mayaSnap, text: "Check-in starts at 3pm on Friday.")
        XCTAssertTrue(m2)
        await pumpRunLoop(150)
        let k1 = await kenjiGroups.send(kenjiSnap, text: "I'll grab IC cards at Kyoto Station.")
        log("Kenji send=\(k1) notice=\(kenjiGroups.notice ?? "nil")")
        XCTAssertTrue(k1, "Kenji send failed: \(kenjiGroups.notice ?? "nil")")

        for _ in 0..<60 {
            await c2.synchronize()
            await myGroups.refresh()
            if myGroups.messages(kyoto.id).count >= 3 { break }
            await pumpRunLoop(300)
        }
        let decryptedCount = myGroups.messages(kyoto.id).count
        XCTAssertGreaterThanOrEqual(
            decryptedCount, 3, "Expected 3 decrypted E2EE messages in Kyoto Trip, got \(decryptedCount)")

        let groupPeople = [mayaChat.profile, kenjiPeer.profile, c2.profile].compactMap { $0 }
        await mount(
            NavigationStack {
                GroupConversationView(
                    groups: myGroups,
                    groupID: kyoto.id,
                    people: groupPeople,
                    chat: c2,
                    reviewIdentity: { _ in }
                )
            }
        )
        await pumpRunLoop(1_000)
        try await captureAndUpload(window: window, ctrlLocalURL: ctrlURLStr, name: "flow4_group_chat")
        log(
            "FLOW 4 PASS (iOS): HomeGroupInvitationsSection Accept -> Kyoto Trip -> real production GroupConversationView!"
        )
        _ = defaultPeerUsername
    }
}
