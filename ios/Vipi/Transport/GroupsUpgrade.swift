import Foundation
import VipiCore

enum GroupsUpgrade {
    static let protocolVersion = GroupProtocolNegotiation.protocolV2
    static let supportedProtocolVersions = GroupProtocolNegotiation.protocolV1...GroupProtocolNegotiation.protocolV2
    static func isEnvelopeRequest(method: String, path: String) -> Bool {
        if method == "GET", path == "/v1/messages/pending" { return true }
        if method == "POST", path == "/v1/messages/receipts" { return true }
        let parts = path.split(separator: "/")
        guard parts.count >= 3, parts[0] == "v1", parts[1] == "messages", UUID(uuidString: String(parts[2])) != nil
        else { return false }
        return (method == "GET" && parts.count == 3) || (method == "POST" && parts.count == 4 && parts[3] == "receipt")
    }
    static func isProtocolAdvertisementRequest(method: String, path: String) -> Bool {
        if path == "/v1/groups" || path.hasPrefix("/v1/groups/") { return true }
        if (method == "GET" || method == "PUT" || method == "PATCH"), path == "/v1/me" { return true }
        if method == "PATCH", path == "/v1/me/username" { return true }
        if method == "POST", path == "/v1/me/complete-identity" { return true }
        if method == "GET", path == "/v1/me/username-availability" { return true }
        if method == "POST", path == "/v1/devices" { return true }
        if method == "PUT", path == "/v1/keys" { return true }
        return false
    }
    static let maximumPeople = 16
    static let maximumPeopleV2 = GroupsV2Policy.maxGroupMembersDefault
    static let muteDeliveryQualified = true
}
