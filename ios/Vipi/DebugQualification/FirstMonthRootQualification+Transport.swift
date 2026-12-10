#if DEBUG
import Foundation
import VipiCore

extension FirstMonthRootQualification {
    var directoryFixtureEnabled: Bool {
        ProcessInfo.processInfo.arguments.contains("-vipi-group-directory-qa")
    }
    var directoryOwner: [String: Any] {
        [
            "user_id": ledger.account.uuidString, "display_name": "Alex",
            "username": "firstmonth_qa", "role": "owner", "joined_epoch": 1
        ]
    }
    /// Screenshot-only data, not evidence of Apple Translation inference.
    static var marketingEnabled: Bool {
        Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa"
            && ProcessInfo.processInfo.arguments.contains("-vipi-first-month-root-qa")
            && ProcessInfo.processInfo.arguments.contains("-vipi-full-translation-sdk-qa")
            && ProcessInfo.processInfo.arguments.contains("-vipi-marketing-root-qa")
    }
    static let marketingTurns: [(outgoing: Bool, text: String, practice: String)] = [
        (true, "Would you like to get coffee tomorrow?", "明天想一起喝咖啡吗？"),
        (false, "Yes! Let's meet at ten.", "好啊！我们十点见。"),
        (true, "I'll see you at the café.", "我们在咖啡馆见。"),
        (false, "I'll bring my camera.", "我会带上相机。"),
        (true, "We can take a walk after coffee.", "喝完咖啡后，我们可以散散步。")
    ]
    static var incrementalJourney: Bool {
        ProcessInfo.processInfo.arguments.contains("-vipi-incremental-invitation-qa")
    }
    static var outgoing: String {
        if incrementalJourney { return "Water, water!" }
        if marketingEnabled { return marketingTurns[0].text }
        let arguments = ProcessInfo.processInfo.arguments
        guard let index = arguments.firstIndex(of: "-vipi-first-month-reading-probe") else {
            return "Hello Alex. This is my first private message."
        }
        precondition(index + 1 < arguments.count, "Owned reading probe requires a known fixture")
        switch arguments[index + 1] {
        case "en-zh": return "Can we have coffee together after work tomorrow?"
        case "ar-en": return "هل يمكن أن نشرب القهوة معًا بعد العمل غدًا؟"
        default: preconditionFailure("Unknown first-month reading fixture")
        }
    }
    static var firstReply: String {
        incrementalJourney
            ? "water and bread" : marketingEnabled ? marketingTurns[1].text : "Your private message arrived."
    }
    static let expiredReply = "You can still read my reply."
    static var illustrationGroupsFixture: Bool {
        ProcessInfo.processInfo.arguments.contains("-vipi-illustration-groups-qa")
    }
    var profile: [String: Any] {
        var value: [String: Any] = [
            "id": ledger.account.uuidString,
            "username": ledger.createdUsername ?? "firstmonth_qa",
            "display_name": ledger.createdDisplayName ?? (Self.marketingEnabled ? "Alex" : "First Month QA")
        ]
        if directoryFixtureEnabled || Self.illustrationGroupsFixture { value["group_protocol_version"] = 1 }
        return value
    }
    func reply(_ text: String) throws {
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let routed = try peerCore.queue(id: UUID(), peer: ledger.account, text: text, createdAt: now, now: now)
        var value = try JSONSerialization.jsonObject(with: routed.sendData()) as! [String: Any]
        value["sender_id"] = ledger.peer.uuidString
        value["sender_device_id"] = peerCore.device.id.uuidString
        ledger.inbox.append(try JSONSerialization.data(withJSONObject: value))
        if ProcessInfo.processInfo.arguments.contains("-vipi-chat-polish-qa") {
            for chat in chats { chat.peerActivityEvent(.typing(ledger.peer, true)) }
        }
    }
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        try Self.validate(ledger)
        let input = try body.map { try JSONSerialization.jsonObject(with: $0) as? [String: Any] ?? [:] } ?? [:]
        if path.hasPrefix("/v1/groups") {
            ledger.groupRequests = (ledger.groupRequests ?? 0) + 1
            try save()
        }
        let value: [String: Any]
        switch (method, path) {
        case ("GET", "/v1/groups") where directoryFixtureEnabled:
            let peer: [String: Any] = [
                "user_id": ledger.peer.uuidString, "display_name": "Maya",
                "username": "inbox_qa_0", "role": "member", "joined_epoch": 1
            ]
            let group: [String: Any] = [
                "id": "80b02690-c1eb-4922-a2ab-8c5fe9c4b2f1", "title": "Book club",
                "epoch": 1, "state": "active", "members": [directoryOwner, peer], "invitations": []
            ]
            let invitation: [String: Any] = [
                "id": "2da68340-02e0-4c55-b278-b2ed81713464",
                "group_id": "9fec7471-ee13-4f41-90bd-7d037c226a15", "title": "Weekend plans",
                "invited_by": ledger.peer.uuidString, "epoch": 1, "expires_at": "2099-01-01T00:00:00Z"
            ]
            value = ["groups": [group] + Array(createdGroups.values), "invitations": [invitation]]
        case ("POST", "/v1/groups") where directoryFixtureEnabled:
            guard let id = input["id"] as? String, UUID(uuidString: id) != nil,
                createdGroups[id] == nil, let title = input["title"] as? String
            else { throw GroupsFailure.invalidResponse }
            value = [
                "id": id, "title": title, "epoch": 1, "state": "active", "members": [directoryOwner], "invitations": []
            ]
            createdGroups[id] = value
        case ("POST", _)
        where directoryFixtureEnabled && path.hasPrefix("/v1/groups/") && path.hasSuffix("/invitations"):
            let parts = path.split(separator: "/")
            guard parts.count == 4, var group = createdGroups[String(parts[2])],
                let person = input["user_id"] as? String,
                let request = input["request_id"] as? String
            else { throw GroupsFailure.invalidResponse }
            let pending = [
                "id": request, "user_id": person, "invited_by": ledger.account.uuidString,
                "expires_at": "2099-01-01T00:00:00Z", "state": "pending"
            ]
            group["invitations"] = (group["invitations"] as? [[String: String]] ?? []) + [pending]
            createdGroups[String(parts[2])] = group
            value = group
        case ("GET", "/v1/groups")
        where Self.illustrationGroupsFixture && ProcessInfo.processInfo.arguments.contains("-vipi-inbox-populated-qa"):
            value = ["groups": [], "invitations": []]
        case ("POST", "/v1/invitations"):
            value = [
                "url": InvitationContinuation.prefix + String(repeating: "a", count: 43),
                "expires_at": "2099-01-01T00:00:00Z"
            ]
        case ("GET", "/v1/me"):
            guard ledger.profiles == 1 else { throw ServiceFailure(status: 404, code: "profile_required") }
            value = profile
        case ("PUT", "/v1/me"):
            if Self.siwaEnabled {
                guard ledger.profiles == 0,
                    let username = input["username"] as? String, HandleGenerator.isValid(username),
                    let displayName = input["display_name"] as? String, !displayName.isEmpty,
                    displayName.unicodeScalars.count <= SignInProfilePolicy.maximumDisplayNameScalars
                else { throw ServiceFailure(status: 0, code: "unexpected_first_month_profile") }
                if Self.siwaWithNameEnabled {
                    guard displayName == "Jane Doe" else {
                        throw ServiceFailure(status: 0, code: "unexpected_first_month_profile")
                    }
                }
                ledger.createdUsername = username
                ledger.createdDisplayName = displayName
                ledger.profiles += 1
                value = profile
            } else {
                guard ledger.profiles == 0, input["username"] as? String == "firstmonth_qa",
                    input["display_name"] as? String == (Self.marketingEnabled ? "Alex" : "First Month QA")
                else { throw ServiceFailure(status: 0, code: "unexpected_first_month_profile") }
                ledger.profiles += 1
                value = profile
            }
        case ("POST", "/v1/devices"):
            guard ledger.registrations == 0, let raw = input["device_id"] as? String, let id = UUID(uuidString: raw),
                let secret = input["secret"] as? String
            else { throw ServiceFailure(status: 0, code: "unexpected_first_month_registration") }
            ledger.device = DeviceCredential(id: id, secret: secret)
            ledger.registrations += 1
            value = ["id": id.uuidString, "active": true]
        case ("PUT", "/v1/devices/chat-features"):
            guard let device, device.id == ledger.device?.id, device.secret == ledger.device?.secret,
                input["version"] as? Int == 1
            else {
                ledger.unexpected += 1
                try save()
                throw ServiceFailure(status: 0, code: "unexpected_chat_features")
            }
            value = ["version": 1, "device_id": device.id.uuidString]
        case ("GET", "/v1/keys"): value = ["revision": 1, "remaining": 20]
        case ("GET", "/v1/people/alex"), ("GET", "/v1/people/by-id/" + ledger.peer.uuidString.lowercased()):
            if path == "/v1/people/alex" {
                ledger.friendUsernameLookups = (ledger.friendUsernameLookups ?? 0) + 1
                try save()
            }
            value = [
                "id": ledger.peer.uuidString, "username": Self.marketingEnabled ? "maya" : "alex",
                "display_name": Self.marketingEnabled
                    ? "Maya"
                    : (ProcessInfo.processInfo.arguments.contains("-vipi-long-header-contact-qa")
                        ? "Alexandria Rivera Hernández" : "Alex")
            ]
        case ("GET", "/v1/people/maya") where Self.marketingEnabled:
            value = ["id": ledger.peer.uuidString, "username": "maya", "display_name": "Maya"]
        case ("GET", let candidate)
        where ProcessInfo.processInfo.arguments.contains("-vipi-inbox-populated-qa")
            && candidate.hasPrefix("/v1/blocks/")
            && chats.contains(where: { chat in
                chat.threads.contains(where: { candidate == "/v1/blocks/" + $0.peer.uuidString.lowercased() })
            }):
            value = ["blocked": false]
        case ("GET", "/v1/blocks/" + ledger.peer.uuidString.lowercased()):
            // Only after the real expired-send queue survives process restart:
            // exercise a distinct local block warning beside transport recovery.
            if ledger.starts >= 3 && !ledger.expiredIDs.isEmpty {
                throw ServiceFailure(status: 0, code: "offline")
            }
            value = ["blocked": false]
        case ("POST", "/v1/people/" + ledger.peer.uuidString.lowercased() + "/keys"):
            guard let raw = input["request_id"] as? String, let request = UUID(uuidString: raw) else {
                throw ServiceFailure(status: 0, code: "invalid_first_month_claim")
            }
            let keys = ClaimedKeys(
                request_id: request, user_id: ledger.peer, device_id: peerCore.device.id, signal_device_id: 1,
                registration_id: publication.registration_id, identity_key: publication.identity_key,
                signed: publication.signed, one_time: publication.one_time[0])
            return try JSONDecoder().decode(type, from: JSONEncoder().encode(keys))
        case ("POST", "/v1/messages"):
            guard device?.id == ledger.device?.id, device?.secret == ledger.device?.secret, let body,
                let id = input["id"] as? String
            else { throw ServiceFailure(status: 0, code: "invalid_first_month_route") }
            if Self.marketingEnabled {
                if ledger.acceptedIDs.contains(id) {
                    value = ["state": "delivered"]
                } else {
                    let outgoing = Self.marketingTurns.filter { $0.outgoing }, index = ledger.decrypted
                    guard index < outgoing.count, ledger.acceptedIDs.count == index else {
                        throw ServiceFailure(status: 0, code: "unexpected_marketing_message_count")
                    }
                    var routed = try JSONSerialization.jsonObject(with: body) as! [String: Any]
                    routed["sender_id"] = ledger.account.uuidString
                    routed["sender_device_id"] = device!.id.uuidString
                    let received = try JSONDecoder().decode(
                        RoutedMessage.Received.self, from: JSONSerialization.data(withJSONObject: routed))
                    let opened = try peerCore.receive(
                        received.routed(account: ledger.peer), now: Int64(Date().timeIntervalSince1970 * 1000))
                    guard opened.text == outgoing[index].text else {
                        throw ServiceFailure(status: 0, code: "unexpected_marketing_original")
                    }
                    ledger.decrypted += 1
                    ledger.acceptedIDs.insert(id)
                    if index < 2 { try reply(Self.marketingTurns[index * 2 + 1].text) }
                    value = ["state": "delivered"]
                }
            } else if ProcessInfo.processInfo.arguments.contains("-vipi-chat-polish-qa") {
                if ledger.acceptedIDs.contains(id) {
                    value = ["state": "delivered"]
                } else {
                    var routed = try JSONSerialization.jsonObject(with: body) as! [String: Any]
                    routed["sender_id"] = ledger.account.uuidString
                    routed["sender_device_id"] = device!.id.uuidString
                    let received = try JSONDecoder().decode(
                        RoutedMessage.Received.self, from: JSONSerialization.data(withJSONObject: routed))
                    let opened = try peerCore.receive(
                        received.routed(account: ledger.peer), now: Int64(Date().timeIntervalSince1970 * 1000))
                    guard [Self.outgoing, "Local send from older messages."].contains(opened.text) else {
                        throw ServiceFailure(status: 0, code: "unowned_polish_original")
                    }
                    ledger.decrypted += 1
                    ledger.acceptedIDs.insert(id)
                    try reply(Self.firstReply)
                    if ledger.polishBacklogSeeded != true {
                        for _ in 0..<27 { try reply(Self.firstReply) }
                        ledger.polishBacklogSeeded = true
                    }
                    value = ["state": "delivered"]
                }
            } else if ledger.acceptedIDs.isEmpty {
                var routed = try JSONSerialization.jsonObject(with: body) as! [String: Any]
                routed["sender_id"] = ledger.account.uuidString
                routed["sender_device_id"] = device!.id.uuidString
                let received = try JSONDecoder().decode(
                    RoutedMessage.Received.self, from: JSONSerialization.data(withJSONObject: routed))
                let opened = try peerCore.receive(
                    received.routed(account: ledger.peer), now: Int64(Date().timeIntervalSince1970 * 1000))
                guard opened.text == Self.outgoing else {
                    throw ServiceFailure(status: 0, code: "unexpected_first_month_message")
                }
                ledger.decrypted += 1
                ledger.acceptedIDs.insert(id)
                try reply(Self.firstReply)
                value = ["state": "delivered"]
            } else if ledger.acceptedIDs.contains(id) {
                value = ["state": "delivered"]
            } else {
                ledger.expiredPosts += 1
                if ledger.expiredIDs.insert(id).inserted { try reply(Self.expiredReply) }
                try save()
                throw ServiceFailure(status: 402, code: "base_subscription_required")
            }
        case ("GET", "/v1/messages/pending"):
            for chat in chats { try chat.seedOwnedInboxPresentation() }
            try seedCopyImported()
            let messages = try ledger.inbox.map { try JSONSerialization.jsonObject(with: $0) as! [String: Any] }
                .filter { !ledger.receipts.contains(($0["id"] as? String ?? "").lowercased()) }
            value = ["messages": messages, "next_cursor": NSNull()]
        case ("POST", let path)
        where path == "/v1/conversations/" + ledger.peer.uuidString.lowercased() + "/typing"
            || (ProcessInfo.processInfo.arguments.contains("-vipi-inbox-populated-qa")
                && chats.contains { chat in
                    chat.threads.contains { path == "/v1/conversations/" + $0.peer.uuidString.lowercased() + "/typing" }
                }):
            guard device?.id == ledger.device?.id, Set(input.keys) == ["active"], let active = input["active"] as? Bool
            else {
                throw ServiceFailure(status: 0, code: "invalid_owned_typing_request")
            }
            ledger.typingUpdates = (ledger.typingUpdates ?? []) + [active]
            value = [:]
        case ("POST", let path) where path == "/v1/conversations/" + ledger.peer.uuidString.lowercased() + "/receipts":
            guard device?.id == ledger.device?.id, Set(input.keys) == ["seen", "check"],
                let seen = input["seen"] as? [String], let check = input["check"] as? [String], seen.count <= 64,
                check.count <= 64
            else {
                throw ServiceFailure(status: 0, code: "invalid_owned_visible_receipt_request")
            }
            let incoming = Set(
                try ledger.inbox.map {
                    try JSONDecoder().decode(RoutedMessage.Received.self, from: $0).id.uuidString.lowercased()
                })
            guard Set(seen).isSubset(of: incoming) else {
                throw ServiceFailure(status: 0, code: "unowned_visible_receipt")
            }
            ledger.visibleReadRequests = (ledger.visibleReadRequests ?? 0) + 1
            // SDK-boundary UI fixture only. No remote reading is invented by
            // the default journey. The explicit polish test opts into a supplied
            // peer-view acknowledgement, separately from backend E2E evidence.
            let reads =
                ProcessInfo.processInfo.arguments.contains("-vipi-chat-polish-qa")
                ? check.filter { ledger.acceptedIDs.contains($0) } : []
            value = ["acknowledged": seen, "read": reads]
        case ("PUT", "/v1/devices/push"), ("DELETE", "/v1/devices/push"): value = [:]
        default:
            if method == "POST", path.hasPrefix("/v1/messages/"), path.hasSuffix("/receipt") {
                let id = String(path.dropFirst("/v1/messages/".count).dropLast("/receipt".count))
                guard
                    ledger.inbox.contains(where: {
                        (try? JSONDecoder().decode(RoutedMessage.Received.self, from: $0).id.uuidString.lowercased())
                            == id
                    })
                else { throw ServiceFailure(status: 0, code: "unknown_first_month_receipt") }
                ledger.receipts.insert(id)
                value = ["state": "delivered"]
            } else {
                ledger.unexpected += 1
                try save()
                throw ServiceFailure(status: 0, code: "unexpected_first_month_request")
            }
        }
        try save()
        return try JSONDecoder().decode(type, from: JSONSerialization.data(withJSONObject: value))
    }
}
#endif
