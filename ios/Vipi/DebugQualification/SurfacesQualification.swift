#if DEBUG
import AVFoundation
import Security
import SwiftUI
import UIKit
import VipiCore

/// Isolated synthetic qualification harness exercising dark Wave 6, Groups,
/// Message Requests, Settings, Voice Call, and Immersion Reader screens over
/// real `ChatSession`, `MessageVault`, `GroupsSession`, `VoiceCallController`,
/// and `ImmersionBrowserModel` instances. Entire file is absent from Release builds.
struct SurfacesQualificationView: View {
    @Environment(AppState.self) private var appState
    @State private var chat: ChatSession?
    @State private var readerModel: ImmersionBrowserModel?
    @State private var readerArticle: BrowserReaderArticle?
    @State private var status = "Preparing surfaces fixture"
    @State private var owner = UUID()
    @State private var alex = UUID()
    @State private var maya = UUID()
    @State private var jordan = UUID()
    @State private var groupID = UUID()
    @State private var user = "surfaces-ui-" + UUID().uuidString

    private var args: [String] { ProcessInfo.processInfo.arguments }

    var body: some View {
        Group {
            if args.contains("-vipi-surfaces-reader"), let readerModel, let readerArticle {
                NavigationStack {
                    ImmersionReaderView(article: readerArticle, model: readerModel)
                        .navigationTitle("Reader")
                        .navigationBarTitleDisplayMode(.inline)
                }
            } else if args.contains("-vipi-surfaces-call"), let chat, let controller = chat.voiceCalls,
                let activeCall = controller.activeCall
            {
                NavigationStack {
                    FriendConversationView(chat: chat, peer: activeCall.peer)
                }
            } else if args.contains("-vipi-surfaces-groups-home"), let chat, let groups = chat.groups {
                NavigationStack {
                    GroupsHomeView(
                        groups: groups,
                        people: Array(chat.contacts.values),
                        chat: chat,
                        openCreatedGroup: { _ in },
                        reviewIdentity: { _ in }
                    )
                    .navigationTitle("Groups")
                }
            } else if let chat {
                HomeView(chat: chat)
            } else {
                Text(status).accessibilityIdentifier("surfaces-qa-status")
            }
        }
        .task { await prepareIfNeeded() }
    }

    private func prepareIfNeeded() async {
        guard chat == nil && readerModel == nil else { return }
        do {
            try removeAbandonedSurfacesFixtures()
            if args.contains("-vipi-surfaces-cleanup") {
                status = "Surfaces fixture removed"
                return
            }

            if args.contains("-vipi-surfaces-reader") {
                prepareReaderSurface()
                return
            }

            let transport = SurfacesTransport(
                owner: owner, alex: alex, maya: maya, jordan: jordan, groupID: groupID)
            let media = try CiphertextTransport(endpoint: URL(string: "https://127.0.0.1")!) { _ in "qa-token" }
            let value = try ChatSession(api: transport, userID: user, media: media)
            await value.start()
            guard value.ready, let vault = value.feedbackVault else {
                throw ServiceFailure(status: 0, code: "surfaces_not_ready")
            }
            _ = try await value.find("alex")

            if args.contains("-vipi-surfaces-call") {
                let controller = VoiceCallController(
                    chat: value,
                    callKit: SurfacesCallKitStub(),
                    autoSync: false
                )
                value.voiceCalls = controller
                let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
                let sampleClip = InstantClipItem(
                    id: "clip-1",
                    outgoing: false,
                    durationMs: 4_000,
                    mime: "audio/aac",
                    audioData: Data(repeating: 0x11, count: 64),
                    createdAtMs: nowMs - 2_000
                )
                controller.activeCall = ActiveVoiceCall(
                    callID: UUID(),
                    peer: alex,
                    peerName: "Alex",
                    peerAvatarJPEG: nil,
                    isOutgoing: true,
                    state: .instantClips,
                    isPreRingWarm: false,
                    connectedAtMs: nowMs - 15_000,
                    isMuted: false,
                    isSpeakerOn: false,
                    audioRoute: .earpiece,
                    healthState: .offerInstantClips,
                    tier1WeakSignal: false,
                    showBackOnlineWhisper: false,
                    missedSpeechSeconds: nil,
                    canResumeLiveFromClips: true,
                    dtlsFingerprintPrefix: "A1:B2:C3:D4",
                    instantClips: [sampleClip],
                    isRecordingClip: false,
                    playingClipID: nil,
                    clipPlaybackRate: 1.0,
                    statusHint: nil
                )
                chat = value
                return
            }

            _ = try await value.find("maya")

            try await seedSurfacesState(chat: value, vault: vault)
            await value.synchronize()
            value.notice = nil
            chat = value
        } catch {
            status = "Surfaces fixture failed: \(error.localizedDescription)"
        }
    }

    private func prepareReaderSurface() {
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in
                switch text {
                case "Kyoto Morning Walks": return "Paseos matutinos por Kioto"
                case "Early trains reach Arashiyama before the bamboo grove fills with visitors.":
                    return "Los trenes tempranos llegan a Arashiyama antes de que el bosque de bambú se llene."
                case "Carry a warm thermos of green tea along the river path.":
                    return "Lleva un termo caliente de té verde por el sendero del río."
                case "Best stops near the bridge": return "Mejores paradas cerca del puente"
                default: return "Traducido: " + text
                }
            })
        let speech = SpeechPlayback()
        let model = ImmersionBrowserModel(
            initialURL: URL(string: "https://example.com/kyoto-morning")!,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .fullMessages
        )
        let article = BrowserReaderArticle(
            requestId: "req-reader-qa",
            title: "Kyoto Morning Walks",
            byline: "By Kenji Sato",
            siteName: "Travel Notes",
            url: "https://example.com/kyoto-morning",
            isReaderable: true,
            paragraphs: [
                BrowserReaderParagraph(
                    id: "p1", kind: .paragraph,
                    text: "Early trains reach Arashiyama before the bamboo grove fills with visitors."),
                BrowserReaderParagraph(id: "h1", kind: .heading, text: "Best stops near the bridge"),
                BrowserReaderParagraph(
                    id: "q1", kind: .quote,
                    text: "Carry a warm thermos of green tea along the river path."),
                BrowserReaderParagraph(
                    id: "l1", kind: .listItem,
                    text: "Riverside coffee counter opens at 7:00 AM.")
            ]
        )
        model.readerArticle = article
        model.readerTranslatedTitle = "Paseos matutinos por Kioto"
        model.readerParagraphTranslations = [
            "p1": "Los trenes tempranos llegan a Arashiyama antes de que el bosque de bambú se llene.",
            "h1": "Mejores paradas cerca del puente",
            "q1": "Lleva un termo caliente de té verde por el sendero del río.",
            "l1": "La cafetería junto al río abre a las 7:00."
        ]
        readerArticle = article
        readerModel = model
    }

    private func seedSurfacesState(chat: ChatSession, vault: MessageVault) async throws {
        let now = Int64(Date().timeIntervalSince1970 * 1_000)

        // Prepare one real encrypted photo attachment with crisp high-contrast receipt text so real
        // Apple Vision OCR (`PhotoTextOverlayController` + `PhotoVisionOverlay`) runs on-device!
        let repo = try AttachmentRepository(account: vault.account)
        let tmpPhoto = FileManager.default.temporaryDirectory.appendingPathComponent("qa-photo-\(UUID()).jpg")
        defer { try? FileManager.default.removeItem(at: tmpPhoto) }
        let fmt = UIGraphicsImageRendererFormat()
        fmt.scale = 1
        let img = UIGraphicsImageRenderer(size: CGSize(width: 480, height: 360), format: fmt).image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 480, height: 360))
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.boldSystemFont(ofSize: 30),
                .foregroundColor: UIColor.black
            ]
            NSString(string: "KYOTO CAFE\nMATCHA LATTE $6.00\nRAMEN BOWL $14.00\nTOTAL $20.00")
                .draw(in: CGRect(x: 36, y: 48, width: 408, height: 264), withAttributes: attrs)
        }
        try img.jpegData(compressionQuality: 0.9)?.write(to: tmpPhoto)
        let photoManifest = try await repo.prepare(source: tmpPhoto, kind: .photo)

        let splitID = UUID()
        let splitPayload = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            groupID: nil,
            title: "Osteria Dinner",
            currency: "USD",
            totalMinor: 6_400,
            creditorID: alex,
            mode: .equal,
            sharesMinor: [alex.uuidString.lowercased(): 3_200, owner.uuidString.lowercased(): 3_200],
            creditorRails: [PaymentRail(kind: .venmo, handle: "@alex-vipi", currency: "USD", priority: 1)],
            nowMs: now - 300_000
        )
        let paymentReq = PaymentRequestPayload(
            splitID: splitID.uuidString.lowercased(),
            groupID: nil,
            title: "Osteria Dinner",
            amountMinor: 3_200,
            currency: "USD",
            memo: "Pasta & tiramisu",
            creditorID: alex.uuidString.lowercased(),
            creditorRails: [PaymentRail(kind: .venmo, handle: "@alex-vipi", currency: "USD", priority: 1)]
        )
        let tripPayload = TripCollabCodec.makeCreatePayload(
            title: "Kyoto Weekend",
            destination: "Kyoto, Japan",
            startDate: "2026-12-20",
            endDate: "2026-12-22",
            stops: [
                TripStopInput(day: 1, category: .food, title: "Nishiki Market", time: "10:00"),
                TripStopInput(day: 2, category: .activity, title: "Fushimi Inari", time: "08:30")
            ],
            actorID: owner,
            nowMs: now - 280_000
        )
        let checklistPayload = ChecklistCollabCodec.makeCreatePayload(
            title: "Packing List",
            claimable: true,
            items: ["Travel adapter", "JR Pass"],
            actorID: owner,
            nowMs: now - 260_000
        )
        let availabilityPayload = AvailabilityCollabCodec.makeCreatePayload(
            title: "Dinner Time",
            note: "Pick what works best",
            slots: [
                AvailabilitySlotInput(startMs: now + 86_400_000, label: "Fri 7:00 PM"),
                AvailabilitySlotInput(startMs: now + 172_800_000, label: "Sat 6:30 PM")
            ],
            actorID: owner,
            nowMs: now - 240_000
        )
        let decisionPayload = DecisionCollabCodec.makeCreatePayload(
            title: "Meetup spot",
            summary: "Meet at Kyoto Station Central Gate at 7 PM",
            eventDateMs: now + 86_400_000,
            actorID: owner,
            nowMs: now - 220_000
        )

        let groupStore = GroupsStore(vault: vault)
        let groupRoster = SurfacesTransport.makeGroupSnapshot(
            groupID: groupID, owner: owner, alex: alex, maya: maya)
        try groupStore.save(groupRoster)
        try groupStore.saveActiveIDs([groupID])
        let membership = GroupsMembership(vault: vault)
        let ownerOnly = GroupSnapshot(
            id: groupID, title: "Kyoto Squad", epoch: 1, state: "active",
            members: [groupRoster.members[0]], invitations: [])
        try membership.createdLocally(ownerOnly, expectedID: groupID)
        let addAlex = GroupRosterTransition(
            actor_id: owner, action: .add, target_id: alex, from_revision: 1, to_revision: 2, server_epoch: 1,
            previous_members: [.init(user_id: owner, role: .owner)],
            members: [.init(user_id: owner, role: .owner), .init(user_id: alex, role: .member)])
        let addMaya = GroupRosterTransition(
            actor_id: owner, action: .add, target_id: maya, from_revision: 2, to_revision: 3, server_epoch: 1,
            previous_members: [.init(user_id: owner, role: .owner), .init(user_id: alex, role: .member)],
            members: [
                .init(user_id: owner, role: .owner), .init(user_id: alex, role: .member),
                .init(user_id: maya, role: .member)
            ])

        try vault.transaction {
            try membership.applyInTransaction(addAlex, group: groupID, authenticatedSender: owner)
            try membership.applyInTransaction(addMaya, group: groupID, authenticatedSender: owner)
            try MessageRequests.markAcceptedInTransaction(vault, peer: alex)
            try MessageRequests.markAcceptedInTransaction(vault, peer: maya)
            try vault.put(
                "peer-device", alex.uuidString.lowercased(),
                Data(SurfacesTransport.peerDevice.uuidString.lowercased().utf8))
            try vault.put(
                "peer-device", maya.uuidString.lowercased(),
                Data(SurfacesTransport.mayaDevice.uuidString.lowercased().utf8))
            try vault.put(
                "contact", jordan.uuidString.lowercased(),
                JSONEncoder().encode(ChatProfile(id: jordan, username: "jordan_qa", display_name: "Jordan")))

            // 1. Seed 16 unread incoming messages + photo + payment request + collab plans in Alex's thread!
            func saveDirect(
                _ id: UUID, peer: UUID, outgoing: Bool, text: String, at: Int64, unread: Bool = false,
                attachments: [AttachmentManifest] = [], features: ChatFeatures? = nil,
                collab: VipiCollabPayload? = nil, paymentRequest: PaymentRequestPayload? = nil
            ) throws {
                let env = ChatEnvelope(
                    id: id, sender: outgoing ? owner : peer, recipient: outgoing ? peer : owner,
                    createdAt: at, type: 2, ciphertext: Data(repeating: 9, count: 32))
                let stored = StoredChat(
                    envelope: env, text: text, state: outgoing ? "delivered" : "received", seen: !unread,
                    attachments: attachments, features: features, collabObj: collab,
                    paymentRequest: paymentRequest)
                let kind = outgoing ? "outgoing" : "incoming"
                try vault.put(kind, id.uuidString.lowercased(), JSONEncoder().encode(stored))
                try ConversationHistory.record(
                    vault, kind: kind, id: id, peer: peer, createdAt: at, unread: unread)
                _ = try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                    vault, peer: peer, messageID: id, text: text, createdAt: at, outgoing: outgoing,
                    attachments: attachments, features: features)
            }

            try saveDirect(UUID(), peer: alex, outgoing: true, text: "Booked our train tickets!", at: now - 400_000)
            for idx in 1...14 {
                let body = idx == 5 ? "Are we still meeting at 7 PM?" : "Unread travel update #\(idx) for Kyoto"
                try saveDirect(
                    UUID(), peer: alex, outgoing: false, text: body,
                    at: now - Int64(200_000 - idx * 5_000), unread: true)
            }
            try saveDirect(
                UUID(), peer: alex, outgoing: false, text: "Osteria Dinner split request",
                at: now - 100_000, unread: true, paymentRequest: paymentReq)
            try saveDirect(
                UUID(), peer: alex, outgoing: true, text: "Kyoto Weekend",
                at: now - 90_000, collab: tripPayload)
            try saveDirect(
                UUID(), peer: alex, outgoing: true, text: "Packing List",
                at: now - 80_000, collab: checklistPayload)
            try saveDirect(
                UUID(), peer: alex, outgoing: true, text: "Dinner Time",
                at: now - 70_000, collab: availabilityPayload)
            try saveDirect(
                UUID(), peer: alex, outgoing: true, text: "Meet at Kyoto Station Central Gate at 7 PM",
                at: now - 60_000, collab: decisionPayload)
            try saveDirect(
                UUID(), peer: alex, outgoing: false, text: "Cafe receipt photo",
                at: now - 55_000, unread: true, attachments: [photoManifest])

            _ = try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .direct(alex), payload: splitPayload, now: now - 300_000)
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .direct(alex), payload: tripPayload, now: now - 90_000)
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .direct(alex), payload: checklistPayload, now: now - 80_000)
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .direct(alex), payload: availabilityPayload, now: now - 70_000)
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .direct(alex), payload: decisionPayload, now: now - 60_000)

            // 2. Seed unaccepted Message Request from Jordan!
            try saveDirect(
                UUID(), peer: jordan, outgoing: false, text: "Hi! Want to practice Japanese together?",
                at: now - 50_000, unread: true)

            // 3. Seed 65 messages in Kyoto Squad group to exercise paginated "Earlier messages" & Group Search!
            for idx in 1...65 {
                let sender = idx % 2 == 0 ? owner : alex
                let text = idx == 1 ? "Earliest Kyoto Squad planning note #1" : "Kyoto Squad message #\(idx)"
                try groupStore.saveMessageInTransaction(
                    GroupMessage(
                        id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 3, sender: sender,
                        text: text, createdAt: now - Int64(70 - idx) * 10_000,
                        delivery: sender == owner ? .accepted : .received))
            }
            let groupDecision = DecisionCollabCodec.makeCreatePayload(
                title: "Group hotel",
                summary: "Stay near Gion Shijo station",
                actorID: owner,
                nowMs: now - 30_000
            )
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .group(groupID), payload: groupDecision, now: now - 30_000)
        }
        try chat.reload()
    }
}

private func removeAbandonedSurfacesFixtures() throws {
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
        guard let key = item[kSecAttrAccount as String] as? String, key.hasPrefix("profile-surfaces-ui-"),
            let data = try KeychainStore.read(account: key),
            let profile = try? JSONDecoder().decode(ChatProfile.self, from: data)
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

private final class SurfacesTransport: ChatTransport {
    static let peerDevice = UUID()
    static let mayaDevice = UUID()
    let owner: UUID, alex: UUID, maya: UUID, jordan: UUID, groupID: UUID
    private var currentUsername = "surfaces_qa"

    init(owner: UUID, alex: UUID, maya: UUID, jordan: UUID, groupID: UUID) {
        self.owner = owner
        self.alex = alex
        self.maya = maya
        self.jordan = jordan
        self.groupID = groupID
    }

    static func makeGroupSnapshot(groupID: UUID, owner: UUID, alex: UUID, maya: UUID) -> GroupSnapshot {
        GroupSnapshot(
            id: groupID, title: "Kyoto Squad", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: owner, display_name: "Surfaces QA", username: "surfaces_qa", role: .owner,
                    joined_epoch: 1, device_id: nil, chat_features_version: 1),
                GroupMember(
                    user_id: alex, display_name: "Alex", username: "alex", role: .member,
                    joined_epoch: 1, device_id: peerDevice, chat_features_version: 1),
                GroupMember(
                    user_id: maya, display_name: "Maya", username: "maya", role: .member,
                    joined_epoch: 1, device_id: mayaDevice, chat_features_version: 1)
            ],
            invitations: [])
    }

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        let value: [String: Any]
        switch (method, path) {
        case ("GET", "/v1/me"):
            value = [
                "id": owner.uuidString, "username": currentUsername,
                "display_name": "Surfaces QA", "group_protocol_version": 1
            ]
        case ("PATCH", "/v1/me/username"):
            if let body, let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
                let next = obj["username"] as? String
            {
                currentUsername = next
            }
            value = [
                "id": owner.uuidString, "username": currentUsername,
                "display_name": "Surfaces QA", "group_protocol_version": 1
            ]
        case ("POST", "/v1/devices"):
            guard let body, let input = try JSONSerialization.jsonObject(with: body) as? [String: Any],
                let id = input["device_id"]
            else { throw ServiceFailure(status: 0, code: "invalid_fixture") }
            value = ["id": id, "active": true]
        case ("POST", "/v1/keys"), ("GET", "/v1/keys"):
            value = ["revision": 1, "remaining": 20]
        case ("GET", "/v1/messages/pending"):
            value = ["messages": [], "next_cursor": NSNull()]
        case ("GET", "/v1/people/alex"):
            value = ["id": alex.uuidString, "username": "alex", "display_name": "Alex"]
        case ("GET", "/v1/people/maya"):
            value = ["id": maya.uuidString, "username": "maya", "display_name": "Maya"]
        case ("GET", "/v1/groups"):
            let snapshot = Self.makeGroupSnapshot(groupID: groupID, owner: owner, alex: alex, maya: maya)
            let snapObj = try JSONSerialization.jsonObject(with: try JSONEncoder().encode(snapshot))
            let inviteObj: [String: Any] = [
                "id": UUID().uuidString.lowercased(),
                "group_id": UUID().uuidString.lowercased(),
                "title": "Weekend Hikers",
                "epoch": 1,
                "invited_by": alex.uuidString.lowercased(),
                "expires_at": "2027-01-01T00:00:00Z"
            ]
            value = ["groups": [snapObj], "invitations": [inviteObj]]
        case ("GET", "/v1/groups/\(groupID.uuidString.lowercased())"):
            let snapshot = Self.makeGroupSnapshot(groupID: groupID, owner: owner, alex: alex, maya: maya)
            return try JSONDecoder().decode(type, from: try JSONEncoder().encode(snapshot))
        case ("PUT", "/v1/devices/chat-features"), ("GET", "/v1/devices/chat-features"):
            value = ["version": 1, "device_id": device?.id.uuidString ?? ""]
        default:
            if path.hasPrefix("/v1/blocks/") {
                value = ["blocked": false]
            } else if path.hasSuffix("/chat-features") {
                value = ["version": 1, "device_id": Self.peerDevice.uuidString]
            } else if method == "POST", path.hasPrefix("/v1/groups/"), path.hasSuffix("/messages") {
                let reqObj = (body.flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
                let msgIDStr = (reqObj["id"] as? String) ?? UUID().uuidString.lowercased()
                let envelopes = (reqObj["envelopes"] as? [[String: Any]]) ?? []
                let deliveries: [[String: Any]] = envelopes.compactMap { env in
                    guard let envID = env["id"] as? String else { return nil }
                    return ["id": envID, "state": "accepted", "expires_at": "2027-01-01T00:00:00Z"]
                }
                value = [
                    "id": msgIDStr, "group_id": groupID.uuidString.lowercased(),
                    "epoch": 1, "admitted": true, "deliveries": deliveries
                ]
            } else if method == "POST", path.contains("/invitations/"), path.hasSuffix("/decline") {
                value = ["declined": true]
            } else if method == "POST", path.hasPrefix("/v1/groups/"), path.hasSuffix("/invite-links") {
                value = [
                    "id": UUID().uuidString.lowercased(),
                    "group_id": groupID.uuidString.lowercased(),
                    "created_by": owner.uuidString.lowercased(),
                    "created_at": "2026-12-14T00:00:00Z",
                    "expires_at": "2027-01-01T00:00:00Z",
                    "use_count": 0
                ]
            } else if method == "DELETE", path.hasPrefix("/v1/groups/"), path.hasSuffix("/invite-links") {
                value = ["revoked": true]
            } else {
                throw ServiceFailure(status: 404, code: "offline")
            }
        }
        return try JSONDecoder().decode(type, from: JSONSerialization.data(withJSONObject: value))
    }
}

@MainActor
private final class SurfacesCallKitStub: CallKitManaging {
    var onStartOutgoing: ((UUID) -> Void)?
    var onAnswerCall: ((UUID) -> Void)?
    var onEndCall: ((UUID) -> Void)?
    var onSetMuted: ((UUID, Bool) -> Void)?
    var onProviderDidReset: (() -> Void)?
    var onAudioSessionActivated: ((AVAudioSession) -> Void)?
    var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?

    func reportIncomingCallSynchronously(
        callUUID: UUID, peerDisplayName: String, peerHandle: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        completion(nil)
    }

    func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {}
    func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) { completion(nil) }
    func reportOutgoingCallConnecting(callUUID: UUID) {}
    func reportOutgoingCallConnected(callUUID: UUID) {}
    func requestEndCall(callUUID: UUID) {}
    func requestSetMuted(callUUID: UUID, muted: Bool) {}
    func reportCallEnded(callUUID: UUID, reason: CallHangupReason) {}
}
#endif
