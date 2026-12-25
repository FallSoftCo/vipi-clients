import Foundation

/// Canonical inner plaintext sealed inside a pairwise Signal message on `POST /v1/groups/{id}/skdm`.
///
/// Canonical wire JSON keys (sorted alphabetically on encode):
/// - `"bootstrap_roster_zlib"` (optional standard Base64 string; omitted when nil)
/// - `"distribution_id"` (lowercase canonical UUID; MUST equal `"group_id"`)
/// - `"group_id"` (lowercase canonical UUID)
/// - `"key_generation"` (integer `>= 1`)
/// - `"kind"` (`"group-v2-skdm"`)
/// - `"sender_device_id"` (lowercase canonical UUID)
/// - `"sender_id"` (lowercase canonical UUID)
/// - `"skdm_b64"` (non-empty standard Base64 of `SenderKeyDistributionMessage` bytes)
public struct GroupV2SKDMPayload: Sendable, Equatable, Hashable {
    public static let wireKind = "group-v2-skdm"

    public let groupID: String
    public let distributionID: String
    public let senderID: String
    public let senderDeviceID: String
    public let keyGeneration: Int
    public let skdmB64: String
    public let bootstrapRosterZlib: String?

    public init(
        groupID: String,
        distributionID: String? = nil,
        senderID: String,
        senderDeviceID: String,
        keyGeneration: Int,
        skdmB64: String,
        bootstrapRosterZlib: String? = nil
    ) {
        self.groupID = groupID
        self.distributionID = distributionID ?? groupID
        self.senderID = senderID
        self.senderDeviceID = senderDeviceID
        self.keyGeneration = keyGeneration
        self.skdmB64 = skdmB64
        self.bootstrapRosterZlib = bootstrapRosterZlib
    }

    /// Validates every invariant and returns canonical UTF-8 JSON string.
    public func encodeJSON() throws -> String {
        let canonicalGroupID = try groupsV2CanonicalizeStrictUUID(groupID)
        let canonicalDistributionID = try groupsV2CanonicalizeStrictUUID(distributionID)
        guard canonicalDistributionID == canonicalGroupID else {
            throw GroupsV2ValidationError.distributionIDMismatch
        }
        let canonicalSenderID = try groupsV2CanonicalizeStrictUUID(senderID)
        let canonicalSenderDeviceID = try groupsV2CanonicalizeStrictUUID(senderDeviceID)
        guard keyGeneration >= 1 && keyGeneration <= Int(Int32.max) else {
            throw GroupsV2ValidationError.invalidKeyGeneration
        }
        _ = try groupsV2ValidateStrictBase64(skdmB64, error: .invalidSKDM)
        if let bootstrap = bootstrapRosterZlib {
            _ = try groupsV2ValidateStrictBase64(bootstrap, error: .invalidBootstrapRoster)
        }

        var map: [String: CollabJsonValue] = [
            "distribution_id": .string(canonicalDistributionID),
            "group_id": .string(canonicalGroupID),
            "key_generation": .int(Int64(keyGeneration)),
            "kind": .string(Self.wireKind),
            "sender_device_id": .string(canonicalSenderDeviceID),
            "sender_id": .string(canonicalSenderID),
            "skdm_b64": .string(skdmB64)
        ]
        if let bootstrap = bootstrapRosterZlib {
            map["bootstrap_roster_zlib"] = .string(bootstrap)
        }
        return CollabJsonValue.object(map).canonicalJSONString
    }

    /// Validates every invariant and returns canonical UTF-8 JSON bytes.
    public func encode() throws -> Data {
        Data(try encodeJSON().utf8)
    }

    /// Decodes and returns the raw `SenderKeyDistributionMessage` bytes.
    public func skdmBytes() throws -> Data {
        try groupsV2ValidateStrictBase64(skdmB64, error: .invalidSKDM)
    }

    /// Decodes and returns the optional raw zlib `BootstrapRosterPacket` bytes, if present.
    public func bootstrapRosterZlibBytes() throws -> Data? {
        guard let bootstrap = bootstrapRosterZlib else { return nil }
        return try groupsV2ValidateStrictBase64(bootstrap, error: .invalidBootstrapRoster)
    }

    public static func decode(_ data: Data) throws -> GroupV2SKDMPayload {
        guard !data.isEmpty, let json = String(data: data, encoding: .utf8) else {
            throw GroupsV2ValidationError.invalidJSON
        }
        return try decodeJSON(json)
    }

    public static func decodeJSON(_ json: String) throws -> GroupV2SKDMPayload {
        let obj = try groupsV2DecodeRootJSONObject(json)

        let kind = try groupsV2RequireString(obj, key: "kind")
        guard kind == Self.wireKind else {
            throw GroupsV2ValidationError.invalidKind
        }
        let groupID = try groupsV2CanonicalizeStrictUUID(try groupsV2RequireString(obj, key: "group_id"))
        let distributionID = try groupsV2CanonicalizeStrictUUID(
            try groupsV2RequireString(obj, key: "distribution_id")
        )
        guard distributionID == groupID else {
            throw GroupsV2ValidationError.distributionIDMismatch
        }
        let senderID = try groupsV2CanonicalizeStrictUUID(try groupsV2RequireString(obj, key: "sender_id"))
        let senderDeviceID = try groupsV2CanonicalizeStrictUUID(
            try groupsV2RequireString(obj, key: "sender_device_id")
        )
        let keyGen64 = try groupsV2RequireInt64(obj, key: "key_generation")
        guard keyGen64 >= 1 && keyGen64 <= Int64(Int32.max) else {
            throw GroupsV2ValidationError.invalidKeyGeneration
        }
        let skdmB64 = try groupsV2RequireString(obj, key: "skdm_b64")
        _ = try groupsV2ValidateStrictBase64(skdmB64, error: .invalidSKDM)

        let bootstrapZlib: String?
        if let rawBootstrap = obj["bootstrap_roster_zlib"] {
            switch rawBootstrap {
            case .null:
                bootstrapZlib = nil
            case .string(let b64):
                _ = try groupsV2ValidateStrictBase64(b64, error: .invalidBootstrapRoster)
                bootstrapZlib = b64
            default:
                throw GroupsV2ValidationError.invalidBootstrapRoster
            }
        } else {
            bootstrapZlib = nil
        }

        return GroupV2SKDMPayload(
            groupID: groupID,
            distributionID: distributionID,
            senderID: senderID,
            senderDeviceID: senderDeviceID,
            keyGeneration: Int(keyGen64),
            skdmB64: skdmB64,
            bootstrapRosterZlib: bootstrapZlib
        )
    }
}

/// Canonical inner plaintext encrypted inside `GroupCipher.encrypt` on
/// `POST /v1/groups/{id}/broadcast` for `kind == "message"`.
///
/// Canonical wire JSON keys (sorted alphabetically on encode; absent optional fields omitted):
/// - `"attachment"` (optional `AttachmentManifest` JSON object or 1..4 object array)
/// - `"call_me"` (optional raw JSON object)
/// - `"chat_features"` (optional raw JSON object matching v1 `MessageJournal`)
/// - `"collab_obj"` (optional raw JSON object)
/// - `"created_at_ms"` (Int64 `>= 0`)
/// - `"epoch"` (Int `>= 0`)
/// - `"group_id"` (lowercase canonical UUID)
/// - `"kind"` (`"group-v2-message"`)
/// - `"membership_revision"` (Int `>= 1`)
/// - `"message_id"` (lowercase canonical UUID)
/// - `"notification_sound"` (optional raw JSON object carrying E2EE `CustomSoundManifest`)
/// - `"payment_profile"` (optional raw JSON object)
/// - `"payment_request"` (optional raw JSON object)
/// - `"sender_device_id"` (lowercase canonical UUID)
/// - `"sender_id"` (lowercase canonical UUID)
/// - `"text"` (String; may be empty only if at least one known v1.1 optional payload field is present)
///
/// Forward-compatibility wire contract:
/// - Unknown extra JSON keys on `GroupV2SKDMPayload` and `GroupV2BroadcastPayload` are safely ignored
///   on decode (and omitted on canonical re-encode).
/// - Future v1.2+ broadcast extensions MUST always supply a non-empty human-readable fallback `text`
///   (or a known v1.1 structured field); an empty `text` with only unknown extension keys
///   deterministically fails closed with `GroupsV2ValidationError.emptyContent` identically across
///   Swift and Kotlin so v1.1 clients never render empty ghost bubbles.
public struct GroupV2BroadcastPayload: Sendable, Equatable, Hashable {
    public static let wireKind = "group-v2-message"

    public let messageID: String
    public let groupID: String
    public let senderID: String
    public let senderDeviceID: String
    public let epoch: Int
    public let membershipRevision: Int
    public let createdAtMs: Int64
    public let text: String
    public let attachmentJSON: String?
    public let chatFeaturesJSON: String?
    public let collabObjJSON: String?
    public let paymentProfileJSON: String?
    public let paymentRequestJSON: String?
    public let callMeJSON: String?
    public let etiquetteJSON: String?
    public let notificationSoundJSON: String?

    public init(
        messageID: String,
        groupID: String,
        senderID: String,
        senderDeviceID: String,
        epoch: Int,
        membershipRevision: Int,
        createdAtMs: Int64,
        text: String,
        attachmentJSON: String? = nil,
        chatFeaturesJSON: String? = nil,
        collabObjJSON: String? = nil,
        paymentProfileJSON: String? = nil,
        paymentRequestJSON: String? = nil,
        callMeJSON: String? = nil,
        etiquetteJSON: String? = nil,
        notificationSoundJSON: String? = nil
    ) {
        self.messageID = messageID
        self.groupID = groupID
        self.senderID = senderID
        self.senderDeviceID = senderDeviceID
        self.epoch = epoch
        self.membershipRevision = membershipRevision
        self.createdAtMs = createdAtMs
        self.text = text
        self.attachmentJSON = attachmentJSON
        self.chatFeaturesJSON = chatFeaturesJSON
        self.collabObjJSON = collabObjJSON
        self.paymentProfileJSON = paymentProfileJSON
        self.paymentRequestJSON = paymentRequestJSON
        self.callMeJSON = callMeJSON
        self.etiquetteJSON = etiquetteJSON
        self.notificationSoundJSON = notificationSoundJSON
    }

    /// Validates every invariant and returns canonical UTF-8 JSON string.
    public func encodeJSON() throws -> String {
        let canonicalMessageID = try groupsV2CanonicalizeStrictUUID(messageID)
        let canonicalGroupID = try groupsV2CanonicalizeStrictUUID(groupID)
        let canonicalSenderID = try groupsV2CanonicalizeStrictUUID(senderID)
        let canonicalSenderDeviceID = try groupsV2CanonicalizeStrictUUID(senderDeviceID)
        guard epoch >= 0 && epoch <= Int(Int32.max) else {
            throw GroupsV2ValidationError.invalidEpoch
        }
        guard membershipRevision >= 1 && membershipRevision <= Int(Int32.max) else {
            throw GroupsV2ValidationError.invalidRevision
        }
        guard createdAtMs >= 0 else {
            throw GroupsV2ValidationError.invalidTimestamp
        }

        let attachmentVal = try attachmentJSON.map { try groupsV2ParseAttachmentJSON($0) }
        let chatFeaturesVal = try chatFeaturesJSON.map { try groupsV2ParseRequiredObjectValue($0) }
        let collabObjVal = try collabObjJSON.map { try groupsV2ParseRequiredObjectValue($0) }
        let paymentProfileVal = try paymentProfileJSON.map { try groupsV2ParseRequiredObjectValue($0) }
        let paymentRequestVal = try paymentRequestJSON.map { try groupsV2ParseRequiredObjectValue($0) }
        let callMeVal = try callMeJSON.map { try groupsV2ParseRequiredObjectValue($0) }
        let etiquetteVal = try etiquetteJSON.map { try groupsV2ParseRequiredObjectValue($0) }
        let notificationSoundVal = try notificationSoundJSON.map { try groupsV2ParseRequiredObjectValue($0) }

        if text.isEmpty
            && attachmentVal == nil
            && chatFeaturesVal == nil
            && collabObjVal == nil
            && paymentProfileVal == nil
            && paymentRequestVal == nil
            && callMeVal == nil
        {
            throw GroupsV2ValidationError.emptyContent
        }

        var map: [String: CollabJsonValue] = [
            "created_at_ms": .int(createdAtMs),
            "epoch": .int(Int64(epoch)),
            "group_id": .string(canonicalGroupID),
            "kind": .string(Self.wireKind),
            "membership_revision": .int(Int64(membershipRevision)),
            "message_id": .string(canonicalMessageID),
            "sender_device_id": .string(canonicalSenderDeviceID),
            "sender_id": .string(canonicalSenderID),
            "text": .string(text)
        ]
        if let attachmentVal { map["attachment"] = attachmentVal }
        if let callMeVal { map["call_me"] = callMeVal }
        if let chatFeaturesVal { map["chat_features"] = chatFeaturesVal }
        if let collabObjVal { map["collab_obj"] = collabObjVal }
        if let etiquetteVal { map["etiquette"] = etiquetteVal }
        if let notificationSoundVal { map["notification_sound"] = notificationSoundVal }
        if let paymentProfileVal { map["payment_profile"] = paymentProfileVal }
        if let paymentRequestVal { map["payment_request"] = paymentRequestVal }
        return CollabJsonValue.object(map).canonicalJSONString
    }

    /// Validates every invariant and returns canonical UTF-8 JSON bytes.
    public func encode() throws -> Data {
        Data(try encodeJSON().utf8)
    }

    public static func decode(_ data: Data) throws -> GroupV2BroadcastPayload {
        guard !data.isEmpty, let json = String(data: data, encoding: .utf8) else {
            throw GroupsV2ValidationError.invalidJSON
        }
        return try decodeJSON(json)
    }

    public static func decodeJSON(_ json: String) throws -> GroupV2BroadcastPayload {
        let obj = try groupsV2DecodeRootJSONObject(json)

        let kind = try groupsV2RequireString(obj, key: "kind")
        guard kind == Self.wireKind else {
            throw GroupsV2ValidationError.invalidKind
        }
        let messageID = try groupsV2CanonicalizeStrictUUID(try groupsV2RequireString(obj, key: "message_id"))
        let groupID = try groupsV2CanonicalizeStrictUUID(try groupsV2RequireString(obj, key: "group_id"))
        let senderID = try groupsV2CanonicalizeStrictUUID(try groupsV2RequireString(obj, key: "sender_id"))
        let senderDeviceID = try groupsV2CanonicalizeStrictUUID(
            try groupsV2RequireString(obj, key: "sender_device_id")
        )

        let epoch64 = try groupsV2RequireInt64(obj, key: "epoch")
        guard epoch64 >= 0 && epoch64 <= Int64(Int32.max) else {
            throw GroupsV2ValidationError.invalidEpoch
        }
        let rev64 = try groupsV2RequireInt64(obj, key: "membership_revision")
        guard rev64 >= 1 && rev64 <= Int64(Int32.max) else {
            throw GroupsV2ValidationError.invalidRevision
        }
        let createdAtMs = try groupsV2RequireInt64(obj, key: "created_at_ms")
        guard createdAtMs >= 0 else {
            throw GroupsV2ValidationError.invalidTimestamp
        }
        let text = try groupsV2RequireString(obj, key: "text")

        let attachment = try groupsV2ExtractOptionalAttachment(obj["attachment"])?.canonicalJSONString
        let chatFeatures = try groupsV2ExtractOptionalObject(obj["chat_features"])?.canonicalJSONString
        let collabObj = try groupsV2ExtractOptionalObject(obj["collab_obj"])?.canonicalJSONString
        let paymentProfile = try groupsV2ExtractOptionalObject(obj["payment_profile"])?.canonicalJSONString
        let paymentRequest = try groupsV2ExtractOptionalObject(obj["payment_request"])?.canonicalJSONString
        let callMe = try groupsV2ExtractOptionalObject(obj["call_me"])?.canonicalJSONString
        let etiquette = try groupsV2ExtractOptionalObject(obj["etiquette"])?.canonicalJSONString
        let notificationSound = try groupsV2ExtractOptionalObject(obj["notification_sound"])?.canonicalJSONString

        if text.isEmpty
            && attachment == nil
            && chatFeatures == nil
            && collabObj == nil
            && paymentProfile == nil
            && paymentRequest == nil
            && callMe == nil
        {
            throw GroupsV2ValidationError.emptyContent
        }

        return GroupV2BroadcastPayload(
            messageID: messageID,
            groupID: groupID,
            senderID: senderID,
            senderDeviceID: senderDeviceID,
            epoch: Int(epoch64),
            membershipRevision: Int(rev64),
            createdAtMs: createdAtMs,
            text: text,
            attachmentJSON: attachment,
            chatFeaturesJSON: chatFeatures,
            collabObjJSON: collabObj,
            paymentProfileJSON: paymentProfile,
            paymentRequestJSON: paymentRequest,
            callMeJSON: callMe,
            etiquetteJSON: etiquette,
            notificationSoundJSON: notificationSound
        )
    }
}

private func groupsV2DecodeRootJSONObject(_ json: String) throws -> [String: CollabJsonValue] {
    guard let decoded = try? JSONDecoder().decode(CollabJsonValue.self, from: Data(json.utf8)),
        case .object(let dict) = decoded
    else {
        throw GroupsV2ValidationError.invalidJSON
    }
    return dict
}

private func groupsV2RequireString(_ obj: [String: CollabJsonValue], key: String) throws -> String {
    guard case .string(let value) = obj[key] else {
        throw GroupsV2ValidationError.invalidJSON
    }
    return value
}

private func groupsV2RequireInt64(_ obj: [String: CollabJsonValue], key: String) throws -> Int64 {
    guard case .int(let value) = obj[key] else {
        throw GroupsV2ValidationError.invalidJSON
    }
    return value
}

private func groupsV2CanonicalizeStrictUUID(_ raw: String) throws -> String {
    let bytes = Array(raw.utf8)
    guard bytes.count == 36 else {
        throw GroupsV2ValidationError.invalidUUID
    }
    var out = [UInt8](repeating: 0, count: 36)
    for i in 0..<36 {
        let b = bytes[i]
        if i == 8 || i == 13 || i == 18 || i == 23 {
            guard b == 0x2D else { throw GroupsV2ValidationError.invalidUUID }
            out[i] = 0x2D
        } else if (0x30...0x39).contains(b) || (0x61...0x66).contains(b) {
            out[i] = b
        } else if (0x41...0x46).contains(b) {
            out[i] = b + 32
        } else {
            throw GroupsV2ValidationError.invalidUUID
        }
    }
    return String(decoding: out, as: UTF8.self)
}

private func groupsV2ValidateStrictBase64(_ raw: String, error: GroupsV2ValidationError) throws -> Data {
    let bytes = Array(raw.utf8)
    guard !bytes.isEmpty && bytes.count % 4 == 0 else {
        throw error
    }
    for b in bytes {
        let ok =
            (0x41...0x5A).contains(b)
            || (0x61...0x7A).contains(b)
            || (0x30...0x39).contains(b)
            || b == 0x2B
            || b == 0x2F
            || b == 0x3D
        if !ok {
            throw error
        }
    }
    guard let decoded = Data(base64Encoded: raw), !decoded.isEmpty else {
        throw error
    }
    return decoded
}

private func groupsV2ParseRequiredObjectValue(_ rawJSON: String) throws -> CollabJsonValue {
    guard let decoded = try? JSONDecoder().decode(CollabJsonValue.self, from: Data(rawJSON.utf8)),
        case .object = decoded
    else {
        throw GroupsV2ValidationError.invalidJSON
    }
    return decoded
}

private func groupsV2ParseAttachmentJSON(_ rawJSON: String) throws -> CollabJsonValue {
    guard let decoded = try? JSONDecoder().decode(CollabJsonValue.self, from: Data(rawJSON.utf8)) else {
        throw GroupsV2ValidationError.invalidJSON
    }
    return try groupsV2ValidateAttachmentValue(decoded)
}

private func groupsV2ExtractOptionalObject(_ value: CollabJsonValue?) throws -> CollabJsonValue? {
    guard let value else { return nil }
    switch value {
    case .null:
        return nil
    case .object:
        return value
    default:
        throw GroupsV2ValidationError.invalidJSON
    }
}

private func groupsV2ExtractOptionalAttachment(_ value: CollabJsonValue?) throws -> CollabJsonValue? {
    guard let value else { return nil }
    if case .null = value { return nil }
    return try groupsV2ValidateAttachmentValue(value)
}

private func groupsV2ValidateAttachmentValue(_ value: CollabJsonValue) throws -> CollabJsonValue {
    switch value {
    case .object:
        return value
    case .array(let items):
        guard !items.isEmpty && items.count <= GroupsV2Policy.maxAttachmentsPerMessage else {
            throw GroupsV2ValidationError.invalidJSON
        }
        for item in items {
            guard case .object = item else {
                throw GroupsV2ValidationError.invalidJSON
            }
        }
        return value
    default:
        throw GroupsV2ValidationError.invalidJSON
    }
}
