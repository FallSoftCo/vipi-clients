import Foundation
import VipiCore

/// Canonical `VipiCore.GroupV2BroadcastPayload` wire encoder/decoder for Groups v2 broadcasts,
/// round-tripping `attachment` (single object or 1..4 array), `chat_features`, `collab_obj`,
/// `payment_profile`, `payment_request`, and `call_me` identically to Android.
enum GroupsV2BroadcastCodec: Sendable {
    static func encodePayloadInTransaction(
        message: GroupMessage,
        roster: GroupSnapshot,
        account: UUID,
        deviceID: UUID,
        behavior: GroupLargeRoomBehavior,
        vault: MessageVault,
        nowMs: Int64
    ) throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]

        let attachmentJSON: String?
        if let attachments = message.attachments, !attachments.isEmpty {
            let limited = Array(attachments.prefix(GroupsV2Policy.maxAttachmentsPerMessage))
            if limited.count == 1 {
                attachmentJSON = String(decoding: try encoder.encode(limited[0]), as: UTF8.self)
            } else {
                attachmentJSON = String(decoding: try encoder.encode(limited), as: UTF8.self)
            }
        } else {
            attachmentJSON = nil
        }

        let collabJSON = try message.collabObj?.validated().map {
            String(decoding: try encoder.encode(EncodedCollabObject($0)), as: UTF8.self)
        }
        let paymentRequestJSON = try message.paymentRequest?.validated().map {
            String(decoding: try encoder.encode(EncodedPaymentRequest($0)), as: UTF8.self)
        }
        let callMeJSON = try message.callMe?.validated().map {
            String(decoding: try encoder.encode(EncodedCallMePayload($0)), as: UTF8.self)
        }

        func buildWirePayload(features: ChatFeatures?, paymentProfileJSON: String?) throws -> Data {
            let featuresJSON = try features.map {
                String(decoding: try encoder.encode(WireChatFeatures($0)), as: UTF8.self)
            }
            let payload = GroupV2BroadcastPayload(
                messageID: message.id.uuidString.lowercased(),
                groupID: roster.id.uuidString.lowercased(),
                senderID: account.uuidString.lowercased(),
                senderDeviceID: deviceID.uuidString.lowercased(),
                epoch: roster.epoch,
                membershipRevision: message.membershipRevision,
                createdAtMs: message.createdAt,
                text: message.text,
                attachmentJSON: attachmentJSON,
                chatFeaturesJSON: featuresJSON,
                collabObjJSON: collabJSON,
                paymentProfileJSON: paymentProfileJSON,
                paymentRequestJSON: paymentRequestJSON,
                callMeJSON: callMeJSON)
            return try payload.encode()
        }

        var fitted = try ChatFeatures.fit(message.features) { candidate in
            try buildWirePayload(features: candidate, paymentProfileJSON: nil)
        }
        if behavior.broadcastPaymentProfile, message.features?.reaction == nil {
            if let pp = try PeerPaymentProfileStore.outboundProfileForPiggybackInTransaction(
                vault, peer: roster.id, peerDevice: deviceID, requireDirectTrust: false, now: nowMs)
            {
                let ppJSON = String(decoding: try encoder.encode(EncodedPaymentProfile(pp)), as: UTF8.self)
                if let decorated = try? buildWirePayload(features: fitted.0, paymentProfileJSON: ppJSON),
                    decorated.count <= 58_000
                {
                    fitted.1 = decorated
                }
            }
        }
        return fitted.1
    }

    static let maxClockSkewMs: Int64 = 300_000
    static let maxBroadcastTTLMs: Int64 = 7 * 86_400_000

    static func parseBroadcastTimestampMs(_ raw: String) -> Int64? {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        var date = formatter.date(from: raw)
        if date == nil {
            formatter.formatOptions = [.withInternetDateTime]
            date = formatter.date(from: raw)
        }
        guard let date, date.timeIntervalSince1970 >= 0, date.timeIntervalSince1970 < 10_000_000_000 else {
            return nil
        }
        return Int64((date.timeIntervalSince1970 * 1000).rounded())
    }

    static func applyMessagePlaintextInTransaction(
        _ clear: Data,
        item: GroupBroadcastItem,
        group: GroupSnapshot,
        store: GroupsStore,
        nowMs: Int64
    ) throws -> (GroupMessage, inserted: Bool) {
        let gid = group.id.uuidString.lowercased()
        let senderKey = item.sender_id.uuidString.lowercased()
        let payload = try GroupV2BroadcastPayload.decode(clear)
        guard payload.groupID == gid,
            payload.messageID == item.message_id.uuidString.lowercased(),
            payload.senderID == senderKey,
            payload.senderDeviceID == item.sender_device_id.uuidString.lowercased(),
            payload.epoch == item.epoch,
            payload.createdAtMs > 0,
            nowMs >= 0,
            nowMs <= Int64.max - Self.maxClockSkewMs,
            payload.createdAtMs <= nowMs + Self.maxClockSkewMs,
            payload.createdAtMs <= Int64.max - Self.maxBroadcastTTLMs,
            nowMs <= payload.createdAtMs + Self.maxBroadcastTTLMs,
            let itemCreatedAtMs = Self.parseBroadcastTimestampMs(item.created_at),
            abs(payload.createdAtMs - itemCreatedAtMs) <= Self.maxClockSkewMs,
            payload.text.utf8.count <= 32_768
        else { throw GroupsFailure.invalidMessage }

        let decoder = JSONDecoder()
        let attachments = decodeAttachments(payload.attachmentJSON, decoder: decoder)
        let wireFeatures = payload.chatFeaturesJSON.flatMap { raw in
            try? decoder.decode(WireChatFeatures.self, from: Data(raw.utf8))
        }
        let features = wireFeatures?.value?.validated(in: payload.text)
        let ignoredReactionEvent =
            payload.text == "Reaction" && wireFeatures?.rawHadReaction == true && features?.reaction == nil
        let validCollab = payload.collabObjJSON.flatMap { raw in
            (try? decoder.decode(EncodedCollabObject.self, from: Data(raw.utf8)))?.value?.validated()
        }
        let paymentProfile = payload.paymentProfileJSON.flatMap { raw in
            (try? decoder.decode(EncodedPaymentProfile.self, from: Data(raw.utf8)))?.value
        }
        let validPaymentReq: PaymentRequestPayload?
        if let raw = payload.paymentRequestJSON,
            let candidate = (try? decoder.decode(EncodedPaymentRequest.self, from: Data(raw.utf8)))?.value?
                .validated(),
            candidate.creditorID == senderKey
        {
            validPaymentReq = candidate
        } else {
            validPaymentReq = nil
        }
        let validCallMe = payload.callMeJSON.flatMap { raw in
            (try? decoder.decode(EncodedCallMePayload.self, from: Data(raw.utf8)))?.value?.validated()
        }

        let hasText = !payload.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        guard
            hasText || !(attachments ?? []).isEmpty || features != nil || validCollab != nil
                || paymentProfile != nil || validPaymentReq != nil || validCallMe != nil
        else { throw GroupsFailure.invalidMessage }

        let message = GroupMessage(
            id: item.message_id,
            groupID: group.id,
            epoch: item.epoch,
            membershipRevision: payload.membershipRevision,
            sender: item.sender_id,
            text: payload.text,
            createdAt: payload.createdAtMs,
            delivery: .received,
            features: features,
            collabObj: validCollab,
            silent: item.silent ? true : nil,
            attachments: attachments,
            broadcastSeq: item.seq,
            paymentRequest: validPaymentReq,
            callMe: validCallMe)

        let behavior = group.largeRoomBehavior
        if ignoredReactionEvent, (attachments ?? []).isEmpty, validCollab == nil,
            validPaymentReq == nil, validCallMe == nil
        {
            return (message, false)
        }
        let existed = try store.messageInTransaction(group.id, id: message.id) != nil
        try store.saveMessageInTransaction(message)
        if let reaction = message.features?.reaction {
            let target = try store.messageInTransaction(group.id, id: reaction.message_id)
            let known =
                target?.sender == reaction.target_sender_id && target?.features?.reaction == nil
                && (target?.delivery == .accepted || target?.delivery == .received)
            try MessageReactions.apply(
                store.vault, scope: .group, conversation: group.id, actor: message.sender,
                device: item.sender_device_id, event: message.id, reaction: reaction, targetKnown: known)
        } else {
            try MessageReactions.resolve(
                store.vault, id: MessageReactions.key(.group, group.id, message.id, message.sender))
        }
        if behavior.broadcastPaymentProfile, let pp = paymentProfile {
            try PeerPaymentProfileStore.receiveInTransaction(
                store.vault, peer: item.sender_id, profile: pp, requireDirectTrust: false)
        }
        if let validCollab {
            try VipiCollabStore.applyIncomingInTransaction(
                store.vault, ref: .group(group.id), payload: validCollab, sender: item.sender_id, now: nowMs)
        }
        if let validCallMe {
            _ = try? CallMeStore.receiveInTransaction(
                store.vault, peer: item.sender_id, payload: validCallMe, createdAt: payload.createdAtMs, now: nowMs)
        }
        return (message, !existed)
    }

    static func decodeAttachments(_ rawJSON: String?, decoder: JSONDecoder = JSONDecoder()) -> [AttachmentManifest]? {
        guard let rawJSON else { return nil }
        let data = Data(rawJSON.utf8)
        let decoded: [AttachmentManifest]?
        if rawJSON.trimmingCharacters(in: .whitespacesAndNewlines).hasPrefix("[") {
            decoded = try? decoder.decode([AttachmentManifest].self, from: data)
        } else if let single = try? decoder.decode(AttachmentManifest.self, from: data) {
            decoded = [single]
        } else {
            decoded = nil
        }
        guard let decoded, !decoded.isEmpty else { return nil }
        return (try? MessageAttachments.validate(decoded)) != nil ? decoded : nil
    }
}
