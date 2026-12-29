import Foundation

@MainActor final class GroupsAPI {
    struct ListResponse: Decodable {
        let groups: [GroupSnapshot]
        let invitations: [GroupInvitation]
    }
    struct Flag: Decodable {
        let left: Bool?
        let declined: Bool?
        let control_acceptance: GroupFanout.Acceptance?
    }
    struct Changed: Decodable {
        let snapshot: GroupSnapshot
        let control_acceptance: GroupFanout.Acceptance?
        private enum Keys: String, CodingKey { case control_acceptance }
        init(from decoder: Decoder) throws {
            snapshot = try GroupSnapshot(from: decoder)
            control_acceptance = try decoder.container(keyedBy: Keys.self).decodeIfPresent(
                GroupFanout.Acceptance.self, forKey: .control_acceptance)
        }
    }
    let transport: any ChatTransport
    let device: DeviceCredential
    var originalDeviceID: UUID { device.id }
    init(transport: any ChatTransport, device: DeviceCredential) {
        self.transport = transport
        self.device = device
    }
    func list() async throws -> ListResponse { try await transport.request("GET", "/v1/groups", device: device) }
    func detail(_ id: UUID) async throws -> GroupSnapshot {
        try await transport.request("GET", path(id), device: device)
    }
    func create(_ id: UUID, title: String, initialMemberIDs: Set<UUID> = []) async throws -> GroupSnapshot {
        var body: [String: Any] = ["id": id.uuidString.lowercased(), "title": title]
        Self.applyInitialMemberIDs(initialMemberIDs, to: &body)
        return try await transport.request("POST", "/v1/groups", body: data(body), device: device)
    }
    func create(_ id: UUID, encryptedTitle: Data, initialMemberIDs: Set<UUID> = []) async throws -> GroupSnapshot {
        var body: [String: Any] = [
            "id": id.uuidString.lowercased(),
            "encrypted_title": encryptedTitle.base64EncodedString()
        ]
        Self.applyInitialMemberIDs(initialMemberIDs, to: &body)
        return try await transport.request("POST", "/v1/groups", body: data(body), device: device)
    }
    private static func applyInitialMemberIDs(_ ids: Set<UUID>, to body: inout [String: Any]) {
        let sorted = ids.map { $0.uuidString.lowercased() }.sorted().prefix(64)
        if !sorted.isEmpty {
            body["initial_member_ids"] = Array(sorted)
        }
    }
    func change(
        _ group: GroupSnapshot, method: String, suffix: String = "", request: UUID, fields: [String: Any] = [:],
        control: GroupFanout? = nil
    ) async throws -> Changed {
        var body = fields
        body["request_id"] = request.uuidString.lowercased()
        body["expected_epoch"] = group.epoch
        if let control { body["control"] = try JSONSerialization.jsonObject(with: control.body) }
        return try await transport.request(method, path(group.id) + suffix, body: data(body), device: device)
    }
    func answer(_ invitation: GroupInvitation, accept: Bool, request: UUID) async throws -> GroupSnapshot? {
        let endpoint =
            path(invitation.group_id) + "/invitations/\(invitation.id.uuidString.lowercased())/"
            + (accept ? "accept" : "decline")
        let body = try data(["request_id": request.uuidString.lowercased(), "expected_epoch": invitation.epoch])
        if accept { return try await transport.request("POST", endpoint, body: body, device: device) }
        let _: Flag = try await transport.request("POST", endpoint, body: body, device: device)
        return nil
    }
    func leave(_ group: GroupSnapshot, request: UUID, control: GroupFanout) async throws -> GroupFanout.Acceptance {
        let value: Flag = try await transport.request(
            "POST", path(group.id) + "/leave",
            body: data([
                "request_id": request.uuidString.lowercased(), "expected_epoch": group.epoch,
                "control": try JSONSerialization.jsonObject(with: control.body)
            ]), device: device)
        guard value.left == true, let accepted = value.control_acceptance else { throw GroupsFailure.invalidResponse }
        return accepted
    }
    func recoverLeave(_ group: GroupSnapshot, request: UUID) async throws {
        let value: Flag = try await transport.request(
            "POST", path(group.id) + "/recover-leave",
            body: data(["request_id": request.uuidString.lowercased()]),
            device: device)
        guard value.left != false else { throw GroupsFailure.invalidResponse }
    }
    func resolve(_ original: PreparedGroupOperation) async throws -> GroupOperationResolution {
        let raw: GroupRecoveryRawJSON = try await transport.request(
            "POST",
            path(original.group) + "/operations/\(original.request.uuidString.lowercased())/cancel",
            body: original.body,
            device: device)
        return try original.resolution(from: raw.encodedData())
    }
    func send(_ fanout: GroupFanout) async throws -> GroupFanout.Acceptance {
        try await transport.request("POST", path(fanout.groupID) + "/messages", body: fanout.body, device: device)
    }
    func sendControl(_ fanout: GroupFanout) async throws -> GroupFanout.Acceptance {
        try await transport.request("POST", path(fanout.groupID) + "/controls", body: fanout.body, device: device)
    }
    func createInviteLink(
        _ id: UUID, claimTokenHash: String, encryptedPreview: Data?, instantJoin: Bool = false
    ) async throws -> GroupInviteLinkSummary {
        var body: [String: Any] = ["claim_token_hash": claimTokenHash]
        if let encryptedPreview { body["encrypted_preview"] = encryptedPreview.base64EncodedString() }
        if instantJoin { body["instant_join"] = true }
        return try await transport.request("POST", path(id) + "/invite-links", body: data(body), device: device)
    }
    func revokeInviteLinks(_ id: UUID) async throws {
        struct Revoked: Decodable { let revoked: Bool }
        let _: Revoked = try await transport.request("DELETE", path(id) + "/invite-links", device: device)
    }
    func previewInviteLink(claimToken: String) async throws -> GroupInviteLinkPreview {
        try await transport.request(
            "POST", "/v1/groups/invite-links/preview", body: data(["claim_token": claimToken]), device: device)
    }
    func joinInviteLink(claimToken: String, request: UUID) async throws -> GroupSnapshot {
        try await transport.request(
            "POST", "/v1/groups/invite-links/join",
            body: data(["claim_token": claimToken, "request_id": request.uuidString.lowercased()]),
            device: device)
    }
    private func path(_ id: UUID) -> String { "/v1/groups/" + id.uuidString.lowercased() }
    private func data(_ value: [String: Any]) throws -> Data {
        try JSONSerialization.data(withJSONObject: value, options: [.sortedKeys])
    }
}
