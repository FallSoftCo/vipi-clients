#if DEBUG
import AVFAudio
import Security
import SwiftUI
import VipiCore

/// Isolated synthetic history for native UI automation. No service requests or
/// changes to the signed-in account. Entire harness is absent from Release.
private actor TimelineReadingGate {
    private var opened = false
    private var waiting: [CheckedContinuation<Void, Never>] = []
    func hold() async {
        guard !opened else { return }
        await withCheckedContinuation { waiting.append($0) }
    }
    func release() {
        opened = true
        let pending = waiting
        waiting.removeAll()
        for value in pending { value.resume() }
    }
}

struct TimelineQualificationView: View {
    static let fundingServices = MessageTranslationServices(
        status: { _ in .installed },
        translate: { text, pair in
            guard pair == TranslationPair(source: "en", target: "es") else { throw MessageVault.Failure.invalidRecord }
            switch text.lowercased() {
            case "water, water!": return "¡Agua, agua!"
            case "water": return "agua"
            case "coffee tomorrow?": return "¿Café mañana?"
            case "coffee": return "café"
            case "tomorrow": return "mañana"
            default: throw MessageVault.Failure.invalidRecord
            }
        })
    @Environment(AppState.self) private var appState
    @State private var chat: ChatSession?
    @State private var owner = UUID()
    @State private var peer = UUID()
    @State private var user = "timeline-ui-" + UUID().uuidString
    @State private var status = "Preparing synthetic conversation"
    @State private var finished = false
    @State private var readingGate = TimelineReadingGate()
    @State private var readingOwner: ConversationImmersion?
    @State private var readingReleased = false
    @State private var pushedPath: [String] = ["chat"]
    private var delayedReading: Bool { ProcessInfo.processInfo.arguments.contains("-vipi-delayed-reading-qa") }
    var body: some View {
        if (ProcessInfo.processInfo.arguments.contains("-vipi-funding-qa")
            || ProcessInfo.processInfo.arguments.contains("-vipi-streaks-qa")), let chat
        {
            HomeView(chat: chat)
        } else if ProcessInfo.processInfo.arguments.contains("-vipi-timeline-pushed"), let chat {
            NavigationStack(path: $pushedPath) {
                Text("Pushed root marker")
                    .accessibilityIdentifier("timeline-pushed-root")
                    .navigationDestination(for: String.self) { _ in
                        FriendConversationView(chat: chat, peer: peer, immersion: readingOwner)
                            .frame(
                                maxWidth: ProcessInfo.processInfo.arguments.contains("-vipi-voice-narrow-qa")
                                    ? 245 : .infinity)
                    }
            }
        } else {
            timeline
        }
    }
    private var timelineContent: some View {
        Group {
            if let chat {
                FriendConversationView(chat: chat, peer: peer, immersion: readingOwner)
                    .frame(
                        maxWidth: ProcessInfo.processInfo.arguments.contains("-vipi-voice-narrow-qa")
                            ? 245 : .infinity)
            } else {
                Text(status).accessibilityIdentifier("timeline-qa-status")
            }
        }
    }
    private var timeline: some View {
        NavigationStack {
            timelineContent.toolbar {
                if delayedReading && !readingReleased {
                    ToolbarItem(placement: .topBarLeading) {
                        Button("Release reading") {
                            readingReleased = true
                            Task { await readingGate.release() }
                        }.accessibilityIdentifier("timeline-qa-release-reading")
                    }
                }
                if !ProcessInfo.processInfo.arguments.contains("-vipi-timeline-audit") {
                    ToolbarItem(placement: .topBarLeading) {
                        if let chat {
                            Button("Append QA") {
                                try? chat.send("Appended while reading earlier messages.", peer: peer)
                            }.accessibilityIdentifier("timeline-qa-append")
                        }
                    }
                    ToolbarItem(placement: .topBarTrailing) {
                        if !finished {
                            Button("Finish QA", action: finish).accessibilityIdentifier("timeline-qa-finish")
                        }
                    }
                }
            }
        }
        .background {
            if ProcessInfo.processInfo.arguments.contains("-vipi-immersion-chat-qa"),
                let owner = chat?.translationOwner
            {
                ConversationTranslationTask(immersion: owner)
            }
        }
        .task { await prepareTimelineIfNeeded() }
        .onDisappear { Task { await readingGate.release() } }
    }
    private func prepareTimelineIfNeeded() async {
        guard chat == nil && !finished else { return }
        do {
            try removeAbandonedTimelineFixtures()
            if ProcessInfo.processInfo.arguments.contains("-vipi-timeline-cleanup") {
                finished = true
                status = "Synthetic conversation removed"
                return
            }
            let voiceLayout = ProcessInfo.processInfo.arguments.contains("-vipi-voice-layout-qa")
            let offlineMedia =
                voiceLayout
                ? try CiphertextTransport(endpoint: URL(string: "https://fixture.invalid")!) { _ in
                    throw CancellationError()
                } : nil
            let value = try ChatSession(
                api: TimelineTransport(owner: owner, peer: peer), userID: user, media: offlineMedia)
            await value.start()
            guard value.ready else { throw ServiceFailure(status: 0, code: "fixture_not_ready") }
            _ = try await value.find("alex")
            if ProcessInfo.processInfo.arguments.contains("-vipi-streaks-qa"), let vault = value.feedbackVault {
                for friend in TimelineTransport.streakFriends { _ = try await value.find(friend.name.lowercased()) }
                try seedStreaks(vault)
                await value.configureTranslation(
                    pair: .init(source: "en", target: "es"),
                    services: .init(status: { _ in .unsupported }, translate: { _, _ in throw CancellationError() })
                )
                await value.synchronize()
                value.notice = nil
                chat = value
                return
            }
            if ProcessInfo.processInfo.arguments.contains("-vipi-wave6-qa"),
                let vault = value.feedbackVault
            {
                try seedWave6Interactions(vault)
                await value.synchronize()
                value.notice = nil
                chat = value
                return
            }
            if ProcessInfo.processInfo.arguments.contains("-vipi-message-actions-qa"),
                let vault = value.feedbackVault
            {
                // Owned synthetic text and offline model state for action screenshots.
                readingOwner = ConversationImmersion(
                    modelStatus: { _ in .installed }, identify: { _ in "en" },
                    nativeTranslation: { text, _ in
                        let samples = [
                            "library": "biblioteca", "Saturday": "sábado", "Coffee": "Café",
                            "Meet at the library on Saturday?": "¿Nos vemos en la biblioteca el sábado?",
                            "Perfect. Coffee afterwards?": "Perfecto. ¿Un café después?"
                        ]
                        return samples[text] ?? text
                    })
                try seedMessageActions(vault)
                await value.synchronize()
                value.notice = nil
                chat = value
                return
            }
            if voiceLayout, let vault = value.feedbackVault {
                try await seedVoiceLayout(vault)
                await value.synchronize()
                value.notice = nil
                chat = value
                return
            }
            if ProcessInfo.processInfo.arguments.contains("-vipi-funding-qa"), let vault = value.feedbackVault {
                try vault.transaction {
                    var usage = ChatFeedback()
                    for i in 0..<20 { usage.accepted(authoredAt: Int64(i % 7) * 86_400_000) }
                    try usage.save(vault)
                }
                await value.configureTranslation(
                    pair: .init(source: "en", target: "es"), mode: appState.immersionMode,
                    services: Self.fundingServices)
                let journal = MessageJournal(vault: vault)
                let now = Int64(Date().timeIntervalSince1970 * 1_000)
                let id = UUID()
                _ = try journal.queue(id: id, recipient: peer, text: "Water, water!", createdAt: now, now: now) {
                    _ in
                    (2, Data(repeating: 1, count: 64))
                }
                try journal.applyStatus(id, state: "delivered")
                await value.synchronize()
                value.notice = nil
                chat = value
                return
            }
            if delayedReading {
                let gate = readingGate
                readingOwner = ConversationImmersion(
                    modelStatus: { _ in .unsupported },
                    fullReadingProducer: { text, language in
                        await gate.hold()
                        return FullSentenceReadings.resolve(text, language: language)
                    })
            }
            let immersionQA = ProcessInfo.processInfo.arguments.contains("-vipi-immersion-chat-qa")
            let immersionMessages =
                ProcessInfo.processInfo.arguments.contains("-vipi-source-unit-routing-qa")
                ? ["I need water. Did you finish the report?"]
                : ProcessInfo.processInfo.arguments.contains("-vipi-learning-language-qa")
                    ? ["Ninapenda muziki."]
                    : ProcessInfo.processInfo.arguments.contains("-vipi-immersion-response-qa")
                        ? ["yes"]
                        : ProcessInfo.processInfo.arguments.contains("-vipi-immersion-opener-qa")
                            ? ["Thank you very much."]
                            : ProcessInfo.processInfo.arguments.contains("-vipi-immersion-request-qa")
                                ? ["I need a phone charger."]
                                : ProcessInfo.processInfo.arguments.contains("-vipi-immersion-single-qa")
                                    ? ["I like music."]
                                    : [
                                        "I am reading a book now.", "I am drinking water now.",
                                        "Where is the phone charger?", "I like music."
                                    ]
            let immersionHistory = ProcessInfo.processInfo.arguments.contains("-vipi-immersion-history-qa")
            let auditOnly = ProcessInfo.processInfo.arguments.contains("-vipi-timeline-audit")
            let endIndex = immersionQA && !immersionHistory ? immersionMessages.count : 70
            let startIndex = auditOnly && endIndex >= 53 ? 53 : 1
            for index in startIndex...endIndex {
                let extra =
                    index <= 20
                    ? String(repeating: " We can meet by the station and decide where to walk.", count: index % 5)
                    : ""
                try value.send(
                    immersionQA
                        ? immersionMessages[(index - 1) % immersionMessages.count]
                        : "History message \(index). We are making plans for tomorrow." + extra, peer: peer)
                try await Task.sleep(for: .milliseconds(2))
            }
            chat = value
        } catch { status = "Fixture failed: \(error.localizedDescription)" }
    }
    private func seedStreaks(_ vault: MessageVault) throws {
        let today = ConversationStreak.today()
        let group = TimelineTransport.streakGroup
        let other = TimelineTransport.streakMember
        let store = GroupsStore(vault: vault)
        try vault.transaction {
            try vault.put(
                "peer-device", peer.uuidString.lowercased(),
                Data(TimelineTransport.actionDevice.uuidString.lowercased().utf8))
            let threads = [(id: peer, name: "Alex", days: 105)] + TimelineTransport.streakFriends
            for (order, friend) in threads.enumerated() {
                for offset in 0..<friend.days {
                    let start = (today - Int64(offset)) * ConversationStreak.millisecondsPerDay
                    for (index, sender) in [friend.id, owner].enumerated() {
                        let outgoing = sender == owner, id = UUID(), kind = outgoing ? "outgoing" : "incoming"
                        let at = start + Int64(10 - order) * 1_000 + Int64(index)
                        let envelope = ChatEnvelope(
                            id: id, sender: sender, recipient: outgoing ? friend.id : owner, createdAt: at, type: 3,
                            ciphertext: Data([1]))
                        let row = StoredChat(
                            envelope: envelope, text: outgoing ? "See you at the café!" : "Coffee tomorrow?",
                            state: "delivered", seen: true)
                        try vault.put(kind, id.uuidString.lowercased(), JSONEncoder().encode(row))
                        try ConversationHistory.record(vault, kind: kind, id: id, peer: friend.id, createdAt: at)
                    }
                    if order == 0 && offset < 7 {
                        for sender in [peer, other] {
                            try store.saveMessageInTransaction(
                                .init(
                                    id: UUID(), groupID: group, epoch: 1, membershipRevision: 1, sender: sender,
                                    text: sender == peer ? "Which book is next?" : "I have a suggestion.",
                                    createdAt: start + 2_000, delivery: .received))
                        }
                    }
                }
            }
        }
    }
    private func seedMessageActions(_ vault: MessageVault) throws {
        let first = UUID(), second = UUID(), last = UUID(), time = Int64(Date().timeIntervalSince1970 * 1000) - 480_000
        let question = "Meet at the library on Saturday?"
        let quote = ChatFeatures.Reply.quoting(id: first, sender: peer, text: question)
        let link = ChatFeatures.Preview(url: "https://example.com/", title: "Saturday at the library")
        try vault.transaction {
            try vault.put(
                "peer-device", peer.uuidString.lowercased(),
                Data(TimelineTransport.actionDevice.uuidString.lowercased().utf8))
            func record(_ id: UUID, _ outgoing: Bool, _ body: String, _ date: Int64, _ features: ChatFeatures? = nil)
                throws
            {
                let envelope = ChatEnvelope(
                    id: id, sender: outgoing ? owner : peer, recipient: outgoing ? peer : owner, createdAt: date,
                    type: 2, ciphertext: Data(repeating: 4, count: 32))
                let row = StoredChat(envelope: envelope, text: body, state: "delivered", features: features)
                let kind = outgoing ? "outgoing" : "incoming"
                try vault.put(kind, id.uuidString.lowercased(), JSONEncoder().encode(row))
                try ConversationHistory.record(vault, kind: kind, id: id, peer: peer, createdAt: date)
            }
            try record(first, false, question, time)
            try record(
                second, true, "Yes! Here’s the schedule: https://example.com/", time + 70_000,
                .init(reply: quote, link_preview: link))
            try record(last, false, "Perfect. Coffee afterwards?", time + 130_000)
            try MessageReactions.apply(
                vault, scope: .direct, conversation: peer, actor: peer, device: TimelineTransport.actionDevice,
                event: UUID(),
                reaction: .init(message_id: second, target_sender_id: owner, sequence: 1, emoji: "❤️"), targetKnown: true
            )
        }
    }
    private func seedWave6Interactions(_ vault: MessageVault) throws {
        let now = Int64(Date().timeIntervalSince1970 * 1_000)
        let incomingID = UUID(), outgoingID = UUID(), linkID = UUID()
        let linkURL = "https://example.com/kyoto-guide"
        let linkText = "Read this guide: \(linkURL)"
        let linkFeatures = ChatFeatures(link_preview: .init(url: linkURL, title: "Kyoto Travel Guide"))
        let splitPayload = TabSplitCollabCodec.makeCreatePayload(
            splitID: UUID(),
            groupID: nil,
            title: "Osteria Dinner",
            currency: "USD",
            totalMinor: 6_400,
            creditorID: owner,
            mode: .equal,
            sharesMinor: [owner.uuidString.lowercased(): 3_200, peer.uuidString.lowercased(): 3_200],
            creditorRails: [],
            nowMs: now - 120_000
        )
        let tripPayload = VipiCollabPayload(
            version: 1,
            id: UUID().uuidString.lowercased(),
            kind: .trip,
            op: .create,
            hlc: VipiCollabHLC.next(nowMs: now - 60_000, last: nil, actorID: owner.uuidString).rawValue,
            title: "Kyoto Weekend"
        )
        try vault.transaction {
            try MessageRequests.markAcceptedInTransaction(vault, peer: peer)
            try vault.put(
                "peer-device", peer.uuidString.lowercased(),
                Data(TimelineTransport.actionDevice.uuidString.lowercased().utf8))
            func record(_ id: UUID, _ outgoing: Bool, _ body: String, _ date: Int64, _ features: ChatFeatures? = nil)
                throws
            {
                let envelope = ChatEnvelope(
                    id: id, sender: outgoing ? owner : peer, recipient: outgoing ? peer : owner, createdAt: date,
                    type: 2, ciphertext: Data(repeating: 7, count: 32))
                let row = StoredChat(envelope: envelope, text: body, state: "delivered", features: features)
                let kind = outgoing ? "outgoing" : "incoming"
                try vault.put(kind, id.uuidString.lowercased(), JSONEncoder().encode(row))
                try ConversationHistory.record(vault, kind: kind, id: id, peer: peer, createdAt: date)
                _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                    vault, peer: peer, messageID: id, text: body, createdAt: date,
                    outgoing: outgoing, attachments: [], features: features)
            }
            try record(incomingID, false, "Ready for Kyoto tomorrow?", now - 180_000)
            try record(linkID, false, linkText, now - 120_000, linkFeatures)
            try record(outgoingID, true, "Yes, packed and ready!", now - 60_000)
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .direct(peer), payload: splitPayload, now: now - 120_000)
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .direct(peer), payload: tripPayload, now: now - 60_000)
        }
    }
    private func seedVoiceLayout(_ vault: MessageVault) async throws {
        let repository = try AttachmentRepository(account: vault.account)
        let now = Int64(Date().timeIntervalSince1970 * 1_000)
        for (index, seconds) in [180, 8].enumerated() {
            let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".wav")
            defer { try? FileManager.default.removeItem(at: url) }
            let format = AVAudioFormat(standardFormatWithSampleRate: 8_000, channels: 1)!
            let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 8_000)!
            buffer.frameLength = 8_000
            buffer.floatChannelData![0].update(repeating: 0, count: 8_000)
            do {
                let file = try AVAudioFile(forWriting: url, settings: format.settings)
                for _ in 0..<seconds { try file.write(from: buffer) }
            }
            let manifest = try await repository.prepare(source: url, kind: .voice)
            let outgoing = index == 0
            let kind = outgoing ? "outgoing" : "incoming"
            let id = UUID()
            let created = now - Int64(2 - index) * 60_000
            let envelope = ChatEnvelope(
                id: id, sender: outgoing ? vault.account : peer, recipient: outgoing ? peer : vault.account,
                createdAt: created, type: 3, ciphertext: Data(repeating: 1, count: 64))
            let record = StoredChat(
                envelope: envelope, text: "Voice message", state: outgoing ? "read" : "received",
                seen: true, attachments: [manifest])
            try vault.transaction {
                try vault.put(kind, id.uuidString.lowercased(), JSONEncoder().encode(record))
                try ConversationHistory.record(vault, kind: kind, id: id, peer: peer, createdAt: created)
            }
        }
    }
    private func finish() {
        do {
            try chat?.close()
            chat = nil
            let root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
                .appendingPathComponent("Messages")
            let directory = root.appendingPathComponent(owner.uuidString.lowercased())
            if FileManager.default.fileExists(atPath: directory.path) {
                try FileManager.default.removeItem(at: directory)
            }
            try KeychainStore.deleteChecked(account: "profile-" + user)
            try KeychainStore.deleteChecked(account: "messages-" + owner.uuidString.lowercased())
            finished = true
            status = "Synthetic conversation removed"
        } catch { status = "Fixture cleanup failed: \(error.localizedDescription)" }
    }
}

/// XCTest can terminate the app before Swift defer/onDisappear runs. Enumerate
/// attributes only, then read/remove solely our synthetic profile namespace.
private func removeAbandonedTimelineFixtures() throws {
    let query: [String: Any] = [
        kSecClass as String: kSecClassGenericPassword,
        kSecAttrService as String: "co.fallsoft.vipi.private", kSecReturnAttributes as String: true,
        kSecMatchLimit as String: kSecMatchLimitAll
    ]
    var result: CFTypeRef?
    let status = SecItemCopyMatching(query as CFDictionary, &result)
    if status == errSecItemNotFound { return }
    guard status == errSecSuccess else { throw NSError(domain: NSOSStatusErrorDomain, code: Int(status)) }
    for item in (result as? [[String: Any]]) ?? [] {
        guard let key = item[kSecAttrAccount as String] as? String, key.hasPrefix("profile-timeline-ui-"),
            UUID(uuidString: String(key.dropFirst("profile-timeline-ui-".count))) != nil,
            let data = try KeychainStore.read(account: key),
            let profile = try? JSONDecoder().decode(ChatProfile.self, from: data), profile.username == "timeline_qa"
        else { continue }
        let root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Messages")
        let directory = root.appendingPathComponent(profile.id.uuidString.lowercased())
        try AttachmentRepository.eraseFiles(account: profile.id)
        if FileManager.default.fileExists(atPath: directory.path) { try FileManager.default.removeItem(at: directory) }
        try KeychainStore.deleteChecked(account: "messages-" + profile.id.uuidString.lowercased())
        try KeychainStore.deleteChecked(account: key)
    }
}

private final class TimelineTransport: ChatTransport {
    static let actionDevice = UUID()
    static let streakFriends: [(id: UUID, name: String, days: Int)] = [
        (UUID(), "Maya", 2), (UUID(), "Sam", 7), (UUID(), "Lina", 30), (UUID(), "Amir", 1024)
    ]
    static let streakGroup = UUID(uuidString: "83872d1c-e5d1-4ae0-934a-0a16edec6075")!
    static let streakMember = UUID(uuidString: "910a1a95-723e-4060-9b31-91a724881981")!
    let owner: UUID, peer: UUID
    init(owner: UUID, peer: UUID) {
        self.owner = owner
        self.peer = peer
    }
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        var value: [String: Any]
        switch path {
        case "/v1/devices/chat-features"
        where ProcessInfo.processInfo.arguments.contains("-vipi-message-actions-qa")
            || ProcessInfo.processInfo.arguments.contains("-vipi-streaks-qa"):
            value = ["version": 1, "device_id": device?.id.uuidString ?? ""]
        case _
        where path.hasSuffix("/chat-features")
            && (ProcessInfo.processInfo.arguments.contains("-vipi-message-actions-qa")
                || ProcessInfo.processInfo.arguments.contains("-vipi-streaks-qa")):
            value = ["version": 1, "device_id": Self.actionDevice.uuidString]
        case ChatFeedback.route where method == "GET": value = ["available": true]
        case ChatFeedback.route where method == "PUT":
            guard let body, let choice = try JSONDecoder().decode([String: String].self, from: body)["choice"],
                FundingChoice(rawValue: choice) != nil, let ack = NoContentResponse() as? T
            else { throw MessageVault.Failure.invalidRecord }
            return ack
        case "/v1/me":
            value = ["id": owner.uuidString, "username": "timeline_qa", "display_name": "Timeline QA"]
            if ProcessInfo.processInfo.arguments.contains("-vipi-streaks-qa") { value["group_protocol_version"] = 1 }
        case "/v1/groups" where ProcessInfo.processInfo.arguments.contains("-vipi-streaks-qa"):
            let members: [[String: Any]] = [
                (owner, "Me", "owner"), (peer, "Alex", "member"), (Self.streakMember, "Maya", "member")
            ].map { person, name, role in
                [
                    "user_id": person.uuidString, "display_name": name, "username": name.lowercased(), "role": role,
                    "joined_epoch": 1
                ]
            }
            let group: [String: Any] = [
                "id": Self.streakGroup.uuidString, "title": "Book club", "epoch": 1, "state": "active",
                "members": members, "invitations": []
            ]
            value = ["groups": [group], "invitations": []]
        case "/v1/people/alex": value = ["id": peer.uuidString, "username": "alex", "display_name": "Alex"]
        case _ where ProcessInfo.processInfo.arguments.contains("-vipi-streaks-qa") && path.hasPrefix("/v1/people/"):
            guard let friend = Self.streakFriends.first(where: { path == "/v1/people/" + $0.name.lowercased() }) else {
                throw MessageVault.Failure.invalidRecord
            }
            value = ["id": friend.id.uuidString, "username": friend.name.lowercased(), "display_name": friend.name]
        case "/v1/devices":
            guard let body, let input = try JSONSerialization.jsonObject(with: body) as? [String: Any],
                let id = input["device_id"]
            else { throw ServiceFailure(status: 0, code: "invalid_fixture") }
            value = ["id": id, "active": true]
        case "/v1/keys": value = ["revision": 1, "remaining": 20]
        case "/v1/messages/pending": value = ["messages": [], "next_cursor": NSNull()]
        default:
            guard path.hasPrefix("/v1/blocks/") else { throw ServiceFailure(status: 0, code: "offline") }
            value = ["blocked": false]
        }
        return try JSONDecoder().decode(type, from: JSONSerialization.data(withJSONObject: value))
    }
}
#endif
