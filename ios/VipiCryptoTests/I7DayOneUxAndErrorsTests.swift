import AVFoundation
import Foundation
import SwiftUI
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class I7DayOneUxAndErrorsTests: XCTestCase {
    private let allLocales = [
        "en", "ar", "de", "es", "fr", "it", "ja", "ko", "pt", "pt-BR", "pt-PT", "sw", "zh-Hans", "zh-Hant"
    ]

    // MARK: - Minimal Test Harnesses

    private final class I7StubTransport: ChatTransport {
        var handler: (@Sendable (String, String, Data?, [String: String]) async throws -> Data)?

        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            _ = device
            guard let handler else { throw ServiceFailure(status: 0, code: "offline") }
            let data = try await handler(method, path, body, query)
            return try JSONDecoder().decode(type, from: data)
        }
    }

    private final class DeniedOutgoingAudioRouter: CallAudioRouting {
        var currentRoute: CallAudioRoute = .earpiece
        var isSpeakerEnabled = false
        var localVad = false
        var zeroPcmFault = false
        var isNetworkTransitioning = false
        var onRouteChanged: ((CallAudioRoute) -> Void)?
        var onNetworkPathTransition: ((Bool, String) -> Void)?
        var onAudioInterruptionEnded: ((Bool) -> Void)?
        func requestRecordPermission() async -> Bool { false }
        func prepareForCall() {}
        func audioSessionActivatedByCallKit(_ session: AVAudioSession) { _ = session }
        func audioSessionDeactivatedByCallKit(_ session: AVAudioSession) { _ = session }
        func setSpeakerEnabled(_ enabled: Bool) { isSpeakerEnabled = enabled }
        func switchToPhoneMic() {}
        func playEarcon(_ cue: CallHealthEarconCue) { _ = cue }
        func ingestCapturedPcmForGuard(samples: [Int16], nowMs: Int64) { _ = (samples, nowMs) }
        func ingestMediaSourceTelemetry(
            audioLevel: Double?, energyDelta: Double?, durationDelta: Double?, isMuted: Bool, nowMs: Int64
        ) {
            _ = (audioLevel, energyDelta, durationDelta, isMuted, nowMs)
        }
        func startInstantClipRecording() async throws {
            throw ServiceFailure(status: 0, code: "microphone_permission_denied")
        }
        func stopInstantClipRecording() -> (data: Data, durationMs: Int, mime: String)? { nil }
        func cancelInstantClipRecording() {}
        func playInstantClip(data: Data, rate: Float, onFinish: @escaping @MainActor () -> Void) {
            _ = (data, rate)
            onFinish()
        }
        func stopInstantClipPlayback() {}
        func teardown() {}
    }

    private final class MinimalCallKit: CallKitManaging {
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
            _ = (callUUID, peerDisplayName, peerHandle)
            completion(nil)
        }
        func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
            _ = (callUUID, peerDisplayName, peerHandle)
        }
        func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
            completion(nil)
            onAnswerCall?(callUUID)
        }
        func reportOutgoingCallConnecting(callUUID: UUID) { _ = callUUID }
        func reportOutgoingCallConnected(callUUID: UUID) { _ = callUUID }
        func requestEndCall(callUUID: UUID) { _ = callUUID }
        func requestSetMuted(callUUID: UUID, muted: Bool) { _ = (callUUID, muted) }
        func reportCallEnded(callUUID: UUID, reason: CallHangupReason) { _ = (callUUID, reason) }
    }

    private final class IdleCallEngine: VoiceCallMediaEngine {
        var isLocalAudioEnabled = false
        var isRemotePlayoutEnabled = false
        var isPreRingWarm = false
        var isHealthChannelOpen = false
        var isClipsChannelOpen = false
        var currentLocalSdpFingerprint: String?
        var currentRemoteSdpFingerprint: String?
        var onLocalIceCandidate: ((IceCandidatePayload) -> Void)?
        var onConnectionStateChanged: ((VoiceEngineConnectionState) -> Void)?
        var onRemoteHealthPacket: ((VipiHealthPacket) -> Void)?
        var onLocalStatsSample: ((VoiceEngineStatsSnapshot) -> Void)?
        var onRemoteInstantClip: ((InstantClipWirePacket) -> Void)?
        func startOutgoingOffer(iceServers: [TurnIceServer], forceRelay: Bool) async throws -> String {
            _ = (iceServers, forceRelay)
            XCTFail("Engine must not start when mic permission is denied")
            return ""
        }
        func prepareIncomingOffer(sdp: String, iceServers: [TurnIceServer], forceRelay: Bool) async throws {
            _ = (sdp, iceServers, forceRelay)
        }
        func acceptIncomingAndCreateAnswer() async throws -> String { "" }
        func applyRemoteAnswer(sdp: String) async throws { _ = sdp }
        func applyRemoteOfferAndCreateAnswer(sdp: String) async throws -> String {
            _ = sdp
            return ""
        }
        func triggerIceRestart(packetLossPercent: Double, spottyTier1: Bool) async throws -> String {
            _ = (packetLossPercent, spottyTier1)
            return ""
        }
        func addRemoteIceCandidate(_ candidate: IceCandidatePayload) async { _ = candidate }
        func setLocalAudioEnabled(_ enabled: Bool) { isLocalAudioEnabled = enabled }
        func setRemotePlayoutEnabled(_ enabled: Bool) { isRemotePlayoutEnabled = enabled }
        func setDynamicRedPolicy(enableRed: Bool, spottyTier1: Bool) { _ = (enableRed, spottyTier1) }
        func sendHealthPacket(_ packet: VipiHealthPacket) { _ = packet }
        func sendInstantClip(_ packet: InstantClipWirePacket) -> Bool {
            _ = packet
            return false
        }
        func audioSessionDidActivate(_ session: AVAudioSession) { _ = session }
        func audioSessionDidDeactivate(_ session: AVAudioSession) { _ = session }
        func close() {}
    }

    private func makeTempDir(_ label: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-i7-\(label)-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func makeGroupsHarness(
        label: String
    ) throws -> (session: GroupsSession, account: UUID, transport: I7StubTransport) {
        let root = try makeTempDir(label)
        let account = UUID()
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        let store = GroupsStore(vault: vault)
        let transport = I7StubTransport()
        let session = try GroupsSession(
            account: account,
            api: GroupsAPI(transport: transport, device: core.device),
            store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        return (session, account, transport)
    }

    // MARK: - 1. A-E1/A-E2 Error Codes Across All 14 .lproj Bundles

    func testAllMappedBackendErrorCodesLocalizeAcrossAll14BundlesWithoutRawCodeLeaks() {
        let appBundle = Bundle.main
        var bundlesByLocale: [String: Bundle] = [:]
        for locale in allLocales {
            let bundle = appBundle.path(forResource: locale, ofType: "lproj").flatMap(Bundle.init(path:))
            XCTAssertNotNil(bundle, "Missing .lproj bundle for locale \(locale)")
            bundlesByLocale[locale] = bundle
        }

        let extraKeys = [
            "No friends yet — you can create a group now and share an invite link."
        ]
        let allMapped = VipiErrorCopy.mappedBackendCodes
        XCTAssertGreaterThanOrEqual(allMapped.count, 100)

        for (code, descriptor) in allMapped.sorted(by: { $0.key < $1.key }) {
            XCTAssertFalse(descriptor.key.isEmpty, "Empty key for \(code)")
            XCTAssertFalse(descriptor.key.contains(code), "Raw error code leaked in key for \(code)")
            for locale in allLocales {
                let fallback = locale == "en" ? descriptor.key : "__MISSING__"
                let localized =
                    bundlesByLocale[locale]?.localizedString(forKey: descriptor.key, value: fallback, table: nil)
                    ?? "__MISSING__"
                XCTAssertNotEqual(
                    localized, "__MISSING__", "Missing \(locale) string for code \(code): \(descriptor.key)")
                XCTAssertFalse(localized.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                XCTAssertFalse(localized.contains(code), "Raw code leaked in \(locale) for \(code)")
            }
        }

        for key in extraKeys {
            for locale in allLocales {
                let localized =
                    bundlesByLocale[locale]?.localizedString(forKey: key, value: "__MISSING__", table: nil)
                    ?? "__MISSING__"
                XCTAssertNotEqual(localized, "__MISSING__", "Missing \(locale) string for: \(key)")
                XCTAssertFalse(localized.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }

        // Terminal vs retryable classification on critical server codes.
        let terminalCodes = [
            "media_too_large", "request_too_large", "media_upload_invalid", "media_unavailable",
            "media_upload_cancelled", "media_already_sent", "media_direct_upload_required",
            "media_direct_download_required", "group_unavailable", "group_full",
            "group_invite_link_unavailable", "group_permission_denied", "group_protocol_upgrade_required",
            "account_deleted", "account_restricted", "device_revoked", "purchase_invalid",
            "purchases_unavailable", "conversation_unavailable", "report_id_conflict",
            "identity_link_unavailable", "invalid_inbox_cursor", "invalid_push_registration",
            "invalid_last_resort_kem_signature", "invalid_key_claim_batch", "signed_key_conflict",
            "last_resort_kem_conflict", "key_revision_conflict", "identity_replacement_required",
            "key_pool_full"
        ]
        for code in terminalCodes {
            XCTAssertEqual(
                VipiErrorCopy.descriptor(code: code)?.isTerminal, true,
                "\(code) must be terminal"
            )
            let directMsg = ChatSession.explanation(ServiceFailure(status: 400, code: code))
            XCTAssertNotEqual(directMsg, String(localized: "Can’t connect. Messages are saved here."))
        }
        XCTAssertEqual(
            VipiErrorCopy.descriptor(code: "identity_link_unavailable")?.key,
            "This feature isn’t available right now."
        )
        XCTAssertEqual(
            VipiErrorCopy.descriptor(code: "media_direct_upload_required")?.key,
            "This request couldn’t be completed. Update Vipi and try again."
        )
        XCTAssertEqual(
            VipiErrorCopy.descriptor(code: "media_direct_download_required")?.key,
            "This request couldn’t be completed. Update Vipi and try again."
        )

        let retryableCodes = [
            "auth_service_unavailable", "media_busy", "media_storage_full", "media_storage_unavailable",
            "media_draining", "media_transfer_timeout", "too_many_requests", "stale_group_epoch",
            "calling_turn_unavailable", "service_unavailable", "recovery_hold", "invitations_unavailable",
            "purchase_verification_unavailable", "group_join_requests_full"
        ]
        for code in retryableCodes {
            XCTAssertEqual(
                VipiErrorCopy.descriptor(code: code)?.isTerminal, false,
                "\(code) must be retryable"
            )
        }

        // Unknown status 0 returns nil so ChatSession/GroupsSession keep offline fallback.
        XCTAssertNil(VipiErrorCopy.descriptor(code: "totally_unknown_transport_err", status: 0))
        XCTAssertEqual(
            ChatSession.explanation(ServiceFailure(status: 0, code: "totally_unknown_transport_err")),
            String(localized: "Can’t connect. Messages are saved here.")
        )
        // Unknown HTTP 413 / 429 / 401 / 403 / 404 / 408 / 5xx map cleanly by status.
        for status in [413, 429, 401, 403, 404, 408, 500, 502, 503, 504, 507] {
            XCTAssertNotNil(VipiErrorCopy.descriptor(code: "unrecognized", status: status), "Missing status \(status)")
        }
        // Auth context keeps auth-specific rate-limit phrasing.
        XCTAssertEqual(
            VipiErrorCopy.message(for: ServiceFailure(status: 429, code: "too_many_requests"), context: .auth),
            String(localized: "Too many attempts. Wait a few minutes and try again.")
        )
    }

    func testInvitationInboxHandlesTerminalAndRetryableBackendErrors() throws {
        let dir = try makeTempDir("invite-errors")
        let inbox = InvitationInbox(folder: dir)
        let token = String(repeating: "a", count: 43)

        func seed() throws -> UUID {
            try inbox.receive(token, owner: nil, kind: .group)
            return try XCTUnwrap(inbox.pending?.id)
        }

        let id1 = try seed()
        inbox.claimFailed(ServiceFailure(status: 404, code: "group_unavailable"), id: id1)
        XCTAssertNil(inbox.pending)
        XCTAssertEqual(
            inbox.notice,
            String(localized: "This group invite link is no longer valid. Ask a group admin for a new link.")
        )

        let id2 = try seed()
        inbox.claimFailed(ServiceFailure(status: 400, code: "invalid_group_invite_link"), id: id2)
        XCTAssertNil(inbox.pending)
        XCTAssertEqual(
            inbox.notice,
            String(localized: "This group invite link is no longer valid. Ask a group admin for a new link.")
        )

        let id3 = try seed()
        inbox.claimFailed(ServiceFailure(status: 429, code: "too_many_requests"), id: id3)
        XCTAssertNotNil(inbox.pending, "Retryable 429 must keep saved invite link")
        XCTAssertEqual(
            inbox.notice,
            String(localized: "Too many attempts. Wait a few minutes and try again.")
        )

        let id4 = try seed()
        inbox.claimFailed(ServiceFailure(status: 503, code: "service_unavailable"), id: id4)
        XCTAssertNotNil(inbox.pending, "Retryable 503 must keep saved invite link")
        XCTAssertEqual(
            inbox.notice,
            VipiErrorCopy.message(for: ServiceFailure(status: 503, code: "service_unavailable"), context: .invitation)
        )
    }

    func testChatSessionTerminalDraftStateIncludesMediaCancelledAndAlreadySent() {
        XCTAssertEqual(ChatSession.terminalDraftState(ServiceFailure(status: 413, code: "media_too_large")), "failed")
        XCTAssertEqual(
            ChatSession.terminalDraftState(ServiceFailure(status: 413, code: "media_upload_invalid")), "failed")
        XCTAssertEqual(
            ChatSession.terminalDraftState(ServiceFailure(status: 409, code: "media_upload_cancelled")), "failed")
        XCTAssertEqual(
            ChatSession.terminalDraftState(ServiceFailure(status: 409, code: "media_already_sent")), "failed")

        let transient = [
            ServiceFailure(status: 429, code: "media_busy"),
            ServiceFailure(status: 507, code: "media_storage_unavailable"),
            ServiceFailure(status: 503, code: "media_draining")
        ]
        for err in transient {
            XCTAssertNil(ChatSession.terminalDraftState(err))
            XCTAssertTrue(ChatSession.isTransientSyncError(err))
        }
    }

    // MARK: - 2. RTL Voice-Note Scrubber Thumb & Progress Math

    func testVoiceNoteScrubberThumbMatchesScrubDirectionInLTRAndRTL() {
        let width: CGFloat = 200
        let diameter: CGFloat = 12

        // Boundary clamps & NaN safety.
        XCTAssertEqual(InlineVoiceNote.thumbLeadingInset(progress: -0.5, width: width), 0)
        XCTAssertEqual(InlineVoiceNote.thumbLeadingInset(progress: 1.5, width: width), width - diameter)
        XCTAssertEqual(InlineVoiceNote.thumbLeadingInset(progress: .nan, width: width), 0)
        XCTAssertEqual(InlineVoiceNote.scrubFraction(locationX: -40, width: width, isRTL: false), 0)
        XCTAssertEqual(InlineVoiceNote.scrubFraction(locationX: 240, width: width, isRTL: false), 1)
        XCTAssertEqual(InlineVoiceNote.scrubFraction(locationX: -40, width: width, isRTL: true), 1)
        XCTAssertEqual(InlineVoiceNote.scrubFraction(locationX: 240, width: width, isRTL: true), 0)
        XCTAssertEqual(InlineVoiceNote.scrubFraction(locationX: .nan, width: width, isRTL: true), 0)
        XCTAssertEqual(InlineVoiceNote.thumbLeadingInset(progress: 0.5, width: 8, thumbDiameter: diameter), 0)

        // Endpoints stay flush inside [0, width].
        XCTAssertEqual(InlineVoiceNote.thumbCenterX(progress: 0.0, width: width, isRTL: false), 6, accuracy: 0.001)
        XCTAssertEqual(InlineVoiceNote.thumbCenterX(progress: 1.0, width: width, isRTL: false), 194, accuracy: 0.001)
        XCTAssertEqual(InlineVoiceNote.thumbCenterX(progress: 0.0, width: width, isRTL: true), 194, accuracy: 0.001)
        XCTAssertEqual(InlineVoiceNote.thumbCenterX(progress: 1.0, width: width, isRTL: true), 6, accuracy: 0.001)

        // Interior points invert symmetrically and round-trip with scrubFraction.
        for p in [0.25, 0.5, 0.75] {
            let ltrCenter = InlineVoiceNote.thumbCenterX(progress: p, width: width, isRTL: false)
            let rtlCenter = InlineVoiceNote.thumbCenterX(progress: p, width: width, isRTL: true)
            XCTAssertEqual(ltrCenter + rtlCenter, width, accuracy: 0.001)
            XCTAssertEqual(
                InlineVoiceNote.scrubFraction(locationX: ltrCenter, width: width, isRTL: false), p, accuracy: 0.001)
            XCTAssertEqual(
                InlineVoiceNote.scrubFraction(locationX: rtlCenter, width: width, isRTL: true), p, accuracy: 0.001)
        }
    }

    // MARK: - 3. Solo Group Create (0 Invitees)

    func testSoloGroupCreateValidationAndSessionCreateWithZeroInvitees() async throws {
        XCTAssertTrue(
            GroupCreateView.canSubmitCreation(loaded: true, submitting: false, groupsBusy: false, title: "Notes"))
        XCTAssertFalse(
            GroupCreateView.canSubmitCreation(loaded: false, submitting: false, groupsBusy: false, title: "Notes"))
        XCTAssertFalse(
            GroupCreateView.canSubmitCreation(loaded: true, submitting: true, groupsBusy: false, title: "Notes"))
        XCTAssertFalse(
            GroupCreateView.canSubmitCreation(loaded: true, submitting: false, groupsBusy: true, title: "Notes"))
        XCTAssertFalse(
            GroupCreateView.canSubmitCreation(loaded: true, submitting: false, groupsBusy: false, title: "   "))
        XCTAssertFalse(
            GroupCreateView.canSubmitCreation(
                loaded: true, submitting: false, groupsBusy: false, title: String(repeating: "a", count: 81)))

        let harness = try makeGroupsHarness(label: "solo-create")
        let account = harness.account
        harness.transport.handler = { method, path, body, _ in
            if method == "POST", path == "/v1/groups", let body {
                let payload = try XCTUnwrap(JSONSerialization.jsonObject(with: body) as? [String: Any])
                let groupID = try XCTUnwrap(UUID(uuidString: payload["id"] as? String ?? ""))
                let encTitle = (payload["encrypted_title"] as? String).flatMap { Data(base64Encoded: $0) }
                let snapshot = GroupSnapshot(
                    id: groupID, title: "", epoch: 1, state: "active",
                    members: [
                        GroupMember(
                            user_id: account, display_name: "Me", username: "me",
                            role: .owner, joined_epoch: 1, device_id: nil)
                    ],
                    invitations: [], encrypted_title: encTitle, protocol_version: 2)
                return try JSONEncoder().encode(snapshot)
            }
            throw ServiceFailure(status: 403, code: "group_permission_denied")
        }
        defer { harness.session.close() }

        let created = await harness.session.create(title: "Solo room", invitees: [], expected: nil)
        XCTAssertNotNil(created)
        XCTAssertEqual(created?.members.count, 1)
        XCTAssertEqual(created?.members.first?.user_id, account)
        XCTAssertEqual(created?.title, "Solo room")
        let createdID = try XCTUnwrap(created?.id)
        XCTAssertTrue(harness.session.isActive(createdID))
        try harness.session.store.clearCreationDraft(for: createdID)

        // Real server rejection surfaces calm mapped copy rather than generic offline text.
        harness.transport.handler = { _, _, _, _ in
            throw ServiceFailure(status: 403, code: "group_permission_denied")
        }
        let rejected = await harness.session.create(title: "Blocked room", invitees: [], expected: nil)
        XCTAssertNil(rejected)
        XCTAssertEqual(
            harness.session.notice,
            VipiErrorCopy.message(for: ServiceFailure(status: 403, code: "group_permission_denied"), context: .group)
        )
    }

    func testGroupCreateSerializesInitialMemberIDsAndExcludesSelf() async throws {
        actor BodyRecorder {
            var bodies: [Data] = []
            func append(_ data: Data) { bodies.append(data) }
            func first() -> Data? { bodies.first }
            func last() -> Data? { bodies.last }
        }
        let harness = try makeGroupsHarness(label: "midpoint-create")
        let account = harness.account
        let euPeer = try XCTUnwrap(UUID(uuidString: "00000000-0000-4000-8000-000000000022"))
        let apPeer = try XCTUnwrap(UUID(uuidString: "00000000-0000-4000-8000-000000000011"))
        let recorder = BodyRecorder()
        harness.transport.handler = { method, path, body, _ in
            if method == "POST", path == "/v1/groups", let body {
                await recorder.append(body)
                let payload = try XCTUnwrap(JSONSerialization.jsonObject(with: body) as? [String: Any])
                let groupID = try XCTUnwrap(UUID(uuidString: payload["id"] as? String ?? ""))
                let encTitle = (payload["encrypted_title"] as? String).flatMap { Data(base64Encoded: $0) }
                let snapshot = GroupSnapshot(
                    id: groupID, title: "", epoch: 1, state: "active",
                    members: [
                        GroupMember(
                            user_id: account, display_name: "Me", username: "me",
                            role: .owner, joined_epoch: 1, device_id: nil)
                    ],
                    invitations: [], encrypted_title: encTitle, protocol_version: 2)
                return try JSONEncoder().encode(snapshot)
            }
            throw ServiceFailure(status: 403, code: "group_permission_denied")
        }
        defer { harness.session.close() }

        let created = await harness.session.create(
            title: "Tri-Continent", invitees: [euPeer, apPeer, account], expected: nil)
        XCTAssertNotNil(created)
        let firstRaw = await recorder.first()
        let firstData = try XCTUnwrap(firstRaw)
        let firstPayload = try XCTUnwrap(JSONSerialization.jsonObject(with: firstData) as? [String: Any])
        XCTAssertEqual(
            firstPayload["initial_member_ids"] as? [String],
            [apPeer.uuidString.lowercased(), euPeer.uuidString.lowercased()]
        )

        // Direct empty create omits initial_member_ids entirely.
        let soloID = UUID()
        _ = try await harness.session.api.create(soloID, title: "Empty room")
        let emptyRaw = await recorder.last()
        let emptyData = try XCTUnwrap(emptyRaw)
        let emptyPayload = try XCTUnwrap(JSONSerialization.jsonObject(with: emptyData) as? [String: Any])
        XCTAssertNil(emptyPayload["initial_member_ids"])
    }

    // MARK: - 4. join_requests display_name & @username

    func testJoinRequestsDisplayFormattingAndDecoding() throws {
        let reqID = UUID()
        let userID = UUID()
        let json = """
            {
              "id": "\(reqID.uuidString.lowercased())",
              "user_id": "\(userID.uuidString.lowercased())",
              "display_name": "Maya\\u0007 Lin",
              "username": "maya",
              "created_at_ms": 1700000000000,
              "expires_at": "2027-01-01T00:00:00Z",
              "state": "pending"
            }
            """
        let decoded = try JSONDecoder().decode(GroupJoinRequest.self, from: Data(json.utf8))
        let both = decoded.resolvedLabels(contact: nil)
        XCTAssertEqual(both.primary, "Maya Lin")
        XCTAssertEqual(both.secondary, "@maya")

        let usernameOnly = GroupJoinRequest(
            id: reqID, user_id: userID, expires_at: "2027-01-01T00:00:00Z", state: "pending",
            display_name: "   ", username: "@sam")
        XCTAssertEqual(usernameOnly.resolvedLabels(contact: nil).primary, "@sam")
        XCTAssertEqual(
            usernameOnly.resolvedLabels(contact: nil).secondary,
            String(localized: "Requested to join via invite link")
        )

        let displayOnly = GroupJoinRequest(
            id: reqID, user_id: userID, expires_at: "2027-01-01T00:00:00Z", state: "pending",
            display_name: "Tariq", username: "")
        XCTAssertEqual(displayOnly.resolvedLabels(contact: nil).primary, "Tariq")
        XCTAssertEqual(
            displayOnly.resolvedLabels(contact: nil).secondary,
            String(localized: "Requested to join via invite link")
        )

        let neither = GroupJoinRequest(
            id: reqID, user_id: userID, expires_at: "2027-01-01T00:00:00Z", state: "pending")
        XCTAssertEqual(neither.resolvedLabels(contact: nil).primary, String(localized: "Join request"))
        XCTAssertEqual(
            neither.resolvedLabels(contact: nil).secondary,
            String(localized: "Requested to join via invite link")
        )

        let legacyJson = """
            {
              "id": "\(reqID.uuidString.lowercased())",
              "user_id": "\(userID.uuidString.lowercased())",
              "expires_at": "2027-01-01T00:00:00Z",
              "state": "pending"
            }
            """
        let legacyDecoded = try JSONDecoder().decode(GroupJoinRequest.self, from: Data(legacyJson.utf8))
        XCTAssertNil(legacyDecoded.display_name)
        XCTAssertNil(legacyDecoded.username)

        let contact = ChatProfile(id: userID, username: "maya_local", display_name: "Maya Local")
        XCTAssertEqual(decoded.resolvedLabels(contact: contact).primary, "Maya Local")
        XCTAssertEqual(decoded.resolvedLabels(contact: contact).secondary, "@maya_local")

        // Strip BiDi override/isolate controls while preserving ZWJ emoji & Persian ZWNJ.
        let bidiAndZwj = GroupJoinRequest(
            id: reqID, user_id: userID, expires_at: "2027-01-01T00:00:00Z", state: "pending",
            display_name: "\u{202E}می\u{200C}روم \u{1F469}\u{200D}\u{1F4BB}\u{2066}",
            username: "\u{2066}maya\u{2069}")
        let cleaned = bidiAndZwj.resolvedLabels(contact: nil)
        XCTAssertEqual(cleaned.primary, "می\u{200C}روم \u{1F469}\u{200D}\u{1F4BB}")
        XCTAssertEqual(cleaned.secondary, "@maya")
        XCTAssertEqual(GroupPendingJoinRequestsSection.displayHandleText(cleaned.secondary), "\u{2066}@maya\u{2069}")
        XCTAssertEqual(GroupPendingJoinRequestsSection.displayHandleText(cleaned.primary), cleaned.primary)
    }

    // MARK: - 5. 375x667 iPhone SE Composer Height Policy

    func testComposerLayoutPolicyCapsSEHeightAndAllowsFullSizeOtherwise() {
        XCTAssertTrue(ComposerLayoutPolicy.isCompactHeight(667))
        XCTAssertTrue(ComposerLayoutPolicy.isCompactHeight(699))
        XCTAssertFalse(ComposerLayoutPolicy.isCompactHeight(700))
        XCTAssertFalse(ComposerLayoutPolicy.isCompactHeight(844))
        XCTAssertFalse(ComposerLayoutPolicy.isCompactHeight(0))

        XCTAssertEqual(
            ComposerLayoutPolicy.maxEditorLines(
                verticalSizeClass: .regular, isAccessibilitySize: false, containerHeight: 667),
            4)
        XCTAssertEqual(
            ComposerLayoutPolicy.maxEditorLines(
                verticalSizeClass: .regular, isAccessibilitySize: false, containerHeight: 844),
            6)
        XCTAssertEqual(
            ComposerLayoutPolicy.maxEditorLines(
                verticalSizeClass: .regular, isAccessibilitySize: true, containerHeight: 844),
            3)
        XCTAssertEqual(
            ComposerLayoutPolicy.maxEditorLines(
                verticalSizeClass: .compact, isAccessibilitySize: false, containerHeight: 375),
            2)

        XCTAssertEqual(ComposerLayoutPolicy.maxNoticeStackHeight(containerHeight: 667), 140)
        XCTAssertEqual(ComposerLayoutPolicy.maxNoticeStackHeight(containerHeight: 844), 220)
    }

    // MARK: - 6. Onboarding Screen 1 "Sign in" -> "Not now"

    func testOnboardingScreen1NotNowAdvancesToLanguagesWhileLaterPagesSkipAccount() {
        XCTAssertTrue(OnboardingView.shouldAdvanceOnAccountSheetSkip(pageRawValue: 0))
        XCTAssertFalse(OnboardingView.shouldAdvanceOnAccountSheetSkip(pageRawValue: 1))
        XCTAssertFalse(OnboardingView.shouldAdvanceOnAccountSheetSkip(pageRawValue: 2))
        XCTAssertFalse(OnboardingView.shouldAdvanceOnAccountSheetSkip(pageRawValue: 3))
    }

    // MARK: - 7. Outgoing Call Mic-Denied Sets Open Settings Flag

    func testOutgoingCallMicDeniedSetsOpenSettingsFlagAndLocalizedError() async throws {
        let root = try makeTempDir("call-mic-denied")
        let account = UUID()
        let peer = UUID()
        let vault = try MessageVault(account: account, directory: root)
        let core = try MessagingCore(vault: vault)
        try MessageRequests.accept(vault, peer: peer)
        let session = ChatSession(
            qualificationAPI: I7StubTransport(),
            userID: "i7-voice-\(UUID().uuidString)",
            ready: true,
            profile: ChatProfile(id: account, username: "alice", display_name: "Alice"),
            vault: vault)
        session.core = core
        session.history = try ConversationHistory(vault: vault)
        session.acceptedPeers.insert(peer)
        defer { try? session.close() }

        let controller = VoiceCallController(
            chat: session,
            engine: IdleCallEngine(),
            callKit: MinimalCallKit(),
            audioRouter: DeniedOutgoingAudioRouter(),
            clockMs: { 1_700_000_000_000 },
            autoSync: false)
        defer { controller.close() }

        let beforeRev = controller.lastErrorRevision
        do {
            try await controller.startOutgoingCall(peer: peer)
            XCTFail("Expected microphone_permission_denied")
        } catch let failure as ServiceFailure {
            XCTAssertEqual(failure.code, "microphone_permission_denied")
        }

        XCTAssertNil(controller.activeCall)
        XCTAssertTrue(controller.lastErrorIsMicDenied)
        XCTAssertFalse(controller.lastErrorIsFromClip)
        XCTAssertEqual(
            controller.lastError,
            ChatSession.explanation(ServiceFailure(status: 0, code: "microphone_permission_denied"))
        )
        XCTAssertEqual(controller.lastErrorRevision, beforeRev + 1)
    }
}
