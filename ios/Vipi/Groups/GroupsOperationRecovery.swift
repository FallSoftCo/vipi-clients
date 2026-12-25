import CryptoKit
import Foundation

/// Lossless JSON wrapper used for server recovery responses returned by
/// `POST /v1/groups/{id}/operations/{request}/cancel`.
struct GroupRecoveryRawJSON: Codable, Equatable, Sendable {
    indirect enum Value: Codable, Equatable, Sendable {
        case null
        case bool(Bool)
        case int(Int64)
        case double(Double)
        case string(String)
        case array([Value])
        case object([String: Value])

        init(from decoder: Decoder) throws {
            let single = try decoder.singleValueContainer()
            if single.decodeNil() {
                self = .null
            } else if let b = try? single.decode(Bool.self) {
                self = .bool(b)
            } else if let i = try? single.decode(Int64.self) {
                self = .int(i)
            } else if let d = try? single.decode(Double.self) {
                self = .double(d)
            } else if let s = try? single.decode(String.self) {
                self = .string(s)
            } else if let a = try? single.decode([Value].self) {
                self = .array(a)
            } else if let o = try? single.decode([String: Value].self) {
                self = .object(o)
            } else {
                throw DecodingError.dataCorruptedError(in: single, debugDescription: "Unsupported JSON value")
            }
        }

        func encode(to encoder: Encoder) throws {
            var single = encoder.singleValueContainer()
            switch self {
            case .null: try single.encodeNil()
            case .bool(let b): try single.encode(b)
            case .int(let i): try single.encode(i)
            case .double(let d): try single.encode(d)
            case .string(let s): try single.encode(s)
            case .array(let a): try single.encode(a)
            case .object(let o): try single.encode(o)
            }
        }
    }

    let root: Value

    init(from decoder: Decoder) throws {
        root = try Value(from: decoder)
    }

    func encode(to encoder: Encoder) throws {
        try root.encode(to: encoder)
    }

    func encodedData() throws -> Data {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        return try encoder.encode(root)
    }
}

/// Immutable descriptor captured WITH the original group mutation/join journal before dispatch.
/// Never reconstruct its `original_device_id` from a later device replacement, or its control
/// from newly encrypted bytes. Legacy pending records without this descriptor remain retry-only.
struct PreparedGroupOperation: Equatable, Sendable {
    let group: UUID
    let request: UUID
    let body: Data
    let expectedEpoch: Int
    let originalDevice: UUID

    private static let requiredFields: [String: Set<String>] = [
        "rename": ["title"],
        "invite": ["target_id"],
        "accept": ["invite_id"],
        "decline": ["invite_id"],
        "cancel-invite": ["invite_id"],
        "role": ["target_id", "role"],
        "remove": ["target_id"],
        "leave": [],
        "control": []
    ]

    private static func validFieldSet(action: String, keys: Set<String>) -> Bool {
        switch action {
        case "rename":
            return keys == ["title"] || keys == ["encrypted_title"]
        case "invite":
            return keys == ["target_id"] || keys == ["target_id", "encrypted_title"]
        default:
            return requiredFields[action] == keys
        }
    }

    private static func strictInt(_ dict: [String: Any], _ key: String) throws -> Int {
        guard let num = dict[key] as? NSNumber, CFGetTypeID(num) != CFBooleanGetTypeID() else {
            throw GroupsFailure.invalidResponse
        }
        let int64 = num.int64Value
        guard num.doubleValue == Double(int64), int64 >= Int64(Int.min), int64 <= Int64(Int.max) else {
            throw GroupsFailure.invalidResponse
        }
        return Int(int64)
    }

    private static func strictUUID(_ dict: [String: Any], _ key: String) throws -> UUID {
        guard let raw = dict[key] as? String, let id = UUID(uuidString: raw) else {
            throw GroupsFailure.invalidResponse
        }
        return id
    }

    static func capture(
        group: UUID,
        request: UUID,
        action: String,
        expectedEpoch: Int,
        originalDevice: UUID,
        fields: [String: String] = [:],
        originalControl: GroupFanout? = nil
    ) throws -> PreparedGroupOperation {
        guard expectedEpoch > 0, requiredFields[action] != nil,
            validFieldSet(action: action, keys: Set(fields.keys))
        else { throw GroupsFailure.invalidMessage }
        if let title = fields["title"] {
            _ = try GroupSelection.name(title)
        }
        if let encodedTitle = fields["encrypted_title"] {
            guard let decoded = Data(base64Encoded: encodedTitle) else { throw GroupsFailure.invalidMessage }
            let maxBytes = action == "rename" ? 2048 : 65_536
            guard (28...maxBytes).contains(decoded.count) else { throw GroupsFailure.invalidMessage }
        }
        if let roleRaw = fields["role"] {
            guard GroupRole(rawValue: roleRaw) != nil else { throw GroupsFailure.invalidMessage }
        }
        for (k, v) in fields where k.hasSuffix("_id") {
            guard UUID(uuidString: v) != nil else { throw GroupsFailure.invalidMessage }
        }
        var payload: [String: Any] = fields
        payload["action"] = action
        payload["expected_epoch"] = expectedEpoch
        payload["original_device_id"] = originalDevice.uuidString.lowercased()
        if let control = originalControl {
            guard ["control", "role", "remove", "leave", "rename"].contains(action),
                control.groupID == group, control.epoch == expectedEpoch
            else { throw GroupsFailure.invalidMessage }
            if action == "control" {
                guard control.messageID == request else { throw GroupsFailure.invalidMessage }
            }
            guard let wire = try JSONSerialization.jsonObject(with: control.body) as? [String: Any],
                try strictUUID(wire, "id") == control.messageID,
                try strictInt(wire, "epoch") == expectedEpoch,
                action == "control" || wire["invited_user_id"] == nil
            else { throw GroupsFailure.invalidMessage }
            payload["control"] = wire
        } else if action == "control" {
            throw GroupsFailure.invalidMessage
        }
        let bodyData = try JSONSerialization.data(withJSONObject: payload, options: [.sortedKeys])
        return PreparedGroupOperation(
            group: group, request: request, body: bodyData, expectedEpoch: expectedEpoch,
            originalDevice: originalDevice)
    }

    func jsonData() throws -> Data {
        let obj: [String: Any] = [
            "version": 1,
            "group_id": group.uuidString.lowercased(),
            "request_id": request.uuidString.lowercased(),
            "body": String(decoding: body, as: UTF8.self)
        ]
        return try JSONSerialization.data(withJSONObject: obj, options: [.sortedKeys])
    }

    static func parse(_ data: Data) throws -> PreparedGroupOperation {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
            Set(obj.keys) == ["version", "group_id", "request_id", "body"],
            try strictInt(obj, "version") == 1,
            let rawBody = obj["body"] as? String
        else { throw GroupsFailure.invalidResponse }
        let group = try strictUUID(obj, "group_id")
        let request = try strictUUID(obj, "request_id")
        let rawData = Data(rawBody.utf8)
        guard let bodyDict = try JSONSerialization.jsonObject(with: rawData) as? [String: Any],
            let action = bodyDict["action"] as? String, requiredFields[action] != nil
        else { throw GroupsFailure.invalidResponse }
        let reserved: Set<String> = ["action", "expected_epoch", "original_device_id", "control"]
        var fields: [String: String] = [:]
        for (k, v) in bodyDict where !reserved.contains(k) {
            guard let str = v as? String else { throw GroupsFailure.invalidResponse }
            fields[k] = str
        }
        let expectedEpoch = try strictInt(bodyDict, "expected_epoch")
        let originalDevice = try strictUUID(bodyDict, "original_device_id")
        var control: GroupFanout? = nil
        if let controlDict = bodyDict["control"] as? [String: Any] {
            let controlID = try strictUUID(controlDict, "id")
            let controlEpoch = try strictInt(controlDict, "epoch")
            let controlBytes = try JSONSerialization.data(withJSONObject: controlDict, options: [.sortedKeys])
            control = GroupFanout(groupID: group, messageID: controlID, epoch: controlEpoch, body: controlBytes)
        }
        _ = try capture(
            group: group, request: request, action: action, expectedEpoch: expectedEpoch,
            originalDevice: originalDevice, fields: fields, originalControl: control)
        return PreparedGroupOperation(
            group: group, request: request, body: rawData, expectedEpoch: expectedEpoch,
            originalDevice: originalDevice)
    }

    func resolution(from responseData: Data) throws -> GroupOperationResolution {
        guard let obj = try JSONSerialization.jsonObject(with: responseData) as? [String: Any],
            try Self.strictUUID(obj, "group_id") == group,
            try Self.strictUUID(obj, "request_id") == request,
            let status = obj["status"] as? String
        else { throw GroupsFailure.invalidResponse }
        switch status {
        case "cancelled":
            guard try Self.strictInt(obj, "expected_epoch") == expectedEpoch, obj["result"] == nil else {
                throw GroupsFailure.invalidResponse
            }
            return .cancelled(original: self, receipt: responseData)
        case "admitted":
            guard let resultObj = obj["result"] as? [String: Any] else {
                throw GroupsFailure.invalidResponse
            }
            let resultBytes = try JSONSerialization.data(withJSONObject: resultObj, options: [.sortedKeys])
            return .admitted(original: self, originalResult: resultBytes, receipt: responseData)
        default:
            throw GroupsFailure.invalidResponse
        }
    }
}

enum GroupOperationResolution: Sendable {
    case cancelled(original: PreparedGroupOperation, receipt: Data)
    case admitted(original: PreparedGroupOperation, originalResult: Data, receipt: Data)

    var original: PreparedGroupOperation {
        switch self {
        case .cancelled(let original, _): return original
        case .admitted(let original, _, _): return original
        }
    }

    var receipt: Data {
        switch self {
        case .cancelled(_, let receipt): return receipt
        case .admitted(_, _, let receipt): return receipt
        }
    }
}

struct GroupRecoveryReview: Equatable, Sendable {
    let entry: GroupsRecoveryJournal.Entry
    let current: GroupSnapshot
}

/// Account-encrypted, immutable recovery journal stored inside `MessageVault`.
/// Never rolls back Signal ratchets or edits existing sessions/identities.
final class GroupsRecoveryJournal: @unchecked Sendable {
    struct Link: Codable, Equatable, Sendable {
        let kind: String
        let id: String
        let sha256: String
    }

    struct Entry: Equatable, Sendable {
        let original: PreparedGroupOperation
        let links: [Link]
        let receipt: Data?

        var cancelled: Bool {
            guard let receipt, let resolved = try? original.resolution(from: receipt) else { return false }
            if case .cancelled = resolved { return true }
            return false
        }
    }

    private let vault: MessageVault
    private let encoder = JSONEncoder(), decoder = JSONDecoder()

    init(vault: MessageVault) {
        self.vault = vault
    }

    private func recordKey(_ op: PreparedGroupOperation) -> String {
        recordKey(group: op.group, request: op.request)
    }

    private func recordKey(group: UUID, request: UUID) -> String {
        group.uuidString.lowercased() + "/" + request.uuidString.lowercased()
    }

    func entries(group: UUID) throws -> [Entry] {
        let prefix = group.uuidString.lowercased() + "/"
        return try vault.readTransaction {
            try vault.ids("group-recovery-descriptor")
                .filter { $0.hasPrefix(prefix) }
                .map { try loadInTransaction(recordKey: $0) }
        }
    }

    private func loadInTransaction(recordKey: String) throws -> Entry {
        guard let descBytes = try vault.get("group-recovery-descriptor", recordKey),
            let linksBytes = try vault.get("group-recovery-links", recordKey)
        else { throw GroupsFailure.invalidResponse }
        let original = try PreparedGroupOperation.parse(descBytes)
        guard self.recordKey(original) == recordKey else { throw GroupsFailure.invalidResponse }
        let links = try decoder.decode([Link].self, from: linksBytes)
        guard (1...3).contains(links.count),
            Set(links.map { $0.kind + "/" + $0.id }).count == links.count
        else { throw GroupsFailure.invalidResponse }
        let receipt = try vault.get("group-recovery-receipt", recordKey)
        return Entry(original: original, links: links, receipt: receipt)
    }

    func remember(
        original: PreparedGroupOperation, planKind: String, planID: String, fanout: GroupFanout?
    ) throws {
        try vault.transaction {
            let key = recordKey(original)
            guard try vault.get("group-recovery-archive", key) == nil,
                ["group-mutation", "group-join-plan"].contains(planKind)
            else { throw GroupsFailure.retryRequiresReview }
            var refs: [(String, String)] = [(planKind, planID)]
            if let fanout {
                guard fanout.groupID == original.group else { throw GroupsFailure.invalidMessage }
                let controlKey =
                    fanout.groupID.uuidString.lowercased() + "/" + fanout.messageID.uuidString.lowercased()
                refs.append(("group-control-outgoing", controlKey))
                refs.append(("group-control-outgoing-change", controlKey))
            }
            var links: [Link] = []
            for (kind, id) in refs {
                guard let bytes = try vault.get(kind, id) else { throw GroupsFailure.invalidResponse }
                links.append(Link(kind: kind, id: id, sha256: Self.sha256Hex(bytes)))
            }
            if try vault.get("group-recovery-descriptor", key) != nil {
                let saved = try loadInTransaction(recordKey: key)
                guard try Self.canonicalJSON(saved.original.body) == Self.canonicalJSON(original.body),
                    saved.links == links,
                    saved.receipt == nil
                else { throw GroupsFailure.retryRequiresReview }
            } else {
                guard try vault.ids("group-recovery-descriptor").count < 128 else {
                    throw GroupsFailure.holdCapacity
                }
                try vault.put("group-recovery-descriptor", key, original.jsonData())
                try vault.put("group-recovery-links", key, encoder.encode(links))
            }
        }
    }

    func record(entry: Entry, resolution: GroupOperationResolution) throws {
        try vault.transaction {
            guard resolution.original.group == entry.original.group,
                resolution.original.request == entry.original.request,
                resolution.original.body == entry.original.body
            else { throw GroupsFailure.invalidResponse }
            let key = recordKey(entry.original)
            let current = try loadInTransaction(recordKey: key)
            guard current.original.body == entry.original.body, current.links == entry.links else {
                throw GroupsFailure.retryRequiresReview
            }
            if let existingReceipt = current.receipt {
                guard try Self.canonicalJSON(existingReceipt) == Self.canonicalJSON(resolution.receipt) else {
                    throw MessageJournal.Failure.conflict
                }
            }
            _ = try current.original.resolution(from: resolution.receipt)
            try vault.put("group-recovery-receipt", key, resolution.receipt)
        }
    }

    func completedInTransaction(group: UUID, request: UUID) throws {
        let key = recordKey(group: group, request: request)
        for kind in ["group-recovery-descriptor", "group-recovery-links", "group-recovery-receipt"] {
            try vault.remove(kind, key)
        }
    }

    func archiveCancelled(
        entry: Entry, reviewed: GroupSnapshot, commitInTransaction: () throws -> Void = {}
    ) throws {
        try vault.transaction {
            let key = recordKey(entry.original)
            let current = try loadInTransaction(recordKey: key)
            guard current.original.body == entry.original.body, current.links == entry.links, current.cancelled,
                let receiptData = current.receipt,
                reviewed.id == entry.original.group, reviewed.epoch >= entry.original.expectedEpoch
            else { throw GroupsFailure.retryRequiresReview }
            try reviewed.validate()
            guard try vault.ids("group-recovery-archive").count < 128 else { throw GroupsFailure.holdCapacity }
            let allowedKinds: Set<String> = [
                "group-mutation", "group-join-plan", "group-control-outgoing", "group-control-outgoing-change"
            ]
            var records: [(Link, Data)] = []
            for link in current.links {
                guard allowedKinds.contains(link.kind), let bytes = try vault.get(link.kind, link.id),
                    Self.sha256Hex(bytes) == link.sha256
                else { throw GroupsFailure.retryRequiresReview }
                records.append((link, bytes))
            }
            var archivedBytes: Int64 = 0
            for existingKey in try vault.ids("group-recovery-archived-record") {
                archivedBytes += Int64((try vault.get("group-recovery-archived-record", existingKey))?.count ?? 0)
            }
            let addedBytes = records.reduce(Int64(0)) { $0 + Int64($1.1.count) }
            guard archivedBytes + addedBytes <= 16 * 1024 * 1024 else { throw GroupsFailure.holdCapacity }
            for (link, _) in records where link.kind == "group-control-outgoing" {
                guard try vault.get("group-control-logical", link.id) == nil else {
                    throw GroupsFailure.retryRequiresReview
                }
            }
            let archiveRecord: [String: Any] = [
                "original": try JSONSerialization.jsonObject(with: current.original.jsonData()),
                "receipt": try JSONSerialization.jsonObject(with: receiptData),
                "reviewed": try JSONSerialization.jsonObject(with: encoder.encode(reviewed)),
                "links": try JSONSerialization.jsonObject(with: encoder.encode(current.links))
            ]
            let archiveData = try JSONSerialization.data(withJSONObject: archiveRecord, options: [.sortedKeys])
            try vault.put("group-recovery-archive", key, archiveData)
            for (link, bytes) in records {
                try vault.put("group-recovery-archived-record", key + "/" + link.kind, bytes)
            }
            try commitInTransaction()
            for (link, _) in records {
                try vault.remove(link.kind, link.id)
            }
            try completedInTransaction(group: current.original.group, request: current.original.request)
        }
    }

    private static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private static func canonicalJSON(_ data: Data) throws -> Data {
        let parsed = try JSONDecoder().decode(GroupRecoveryRawJSON.self, from: data)
        return try parsed.encodedData()
    }
}

extension GroupsSession {
    func hasRecoverableChange(_ group: UUID) -> Bool {
        _ = revision
        return ((try? recovery.entries(group: group)) ?? []).count == 1
    }

    func checkOriginalDevice(_ original: UUID?) throws {
        guard original == nil || original == api.originalDeviceID else {
            throw GroupsFailure.retryRequiresReview
        }
    }

    func rememberMutation(_ plan: GroupMutationPlan, scope: String, fanout: GroupFanout?) throws {
        guard let originalDevice = plan.originalDevice else { return }
        let action: String
        var fields: [String: String] = [:]
        if plan.suffix == "/leave" {
            action = "leave"
        } else if plan.suffix.isEmpty && plan.method == "PATCH" {
            action = "rename"
            if let enc = plan.fields["encrypted_title"] {
                fields["encrypted_title"] = enc
            } else if let title = plan.fields["title"] {
                fields["title"] = title
            } else {
                throw GroupsFailure.retryRequiresReview
            }
        } else if plan.suffix == "/invitations" && plan.method == "POST" {
            action = "invite"
            guard let target = plan.fields["user_id"] else { throw GroupsFailure.retryRequiresReview }
            fields["target_id"] = target
            if let enc = plan.fields["encrypted_title"] { fields["encrypted_title"] = enc }
        } else if plan.suffix.hasPrefix("/members/") && plan.method == "DELETE" {
            action = "remove"
            let rawID = String(plan.suffix.dropFirst("/members/".count))
            guard let target = UUID(uuidString: rawID) else { throw GroupsFailure.retryRequiresReview }
            fields["target_id"] = target.uuidString.lowercased()
        } else if plan.suffix.hasPrefix("/members/") && plan.method == "PATCH" {
            action = "role"
            let rawID = String(plan.suffix.dropFirst("/members/".count))
            guard let target = UUID(uuidString: rawID), let role = plan.fields["role"] else {
                throw GroupsFailure.retryRequiresReview
            }
            fields["target_id"] = target.uuidString.lowercased()
            fields["role"] = role
        } else if plan.suffix.hasPrefix("/invitations/") && plan.method == "DELETE" {
            action = "cancel-invite"
            let rawID = String(plan.suffix.dropFirst("/invitations/".count))
            guard let inviteID = UUID(uuidString: rawID) else { throw GroupsFailure.retryRequiresReview }
            fields["invite_id"] = inviteID.uuidString.lowercased()
        } else {
            throw GroupsFailure.retryRequiresReview
        }
        let op = try PreparedGroupOperation.capture(
            group: plan.group.id, request: plan.request, action: action, expectedEpoch: plan.group.epoch,
            originalDevice: originalDevice, fields: fields, originalControl: fanout)
        try recovery.remember(original: op, planKind: "group-mutation", planID: scope, fanout: fanout)
    }

    func completeMutation(
        plan: GroupMutationPlan, scope: String, fanout: GroupFanout?,
        snapshot: GroupSnapshot?, accepted: GroupFanout.Acceptance?
    ) throws {
        var active = Set(groups.map(\.id))
        if plan.suffix == "/leave" {
            active.remove(plan.group.id)
        } else if let snapshot {
            active.insert(snapshot.id)
        }
        let existingTitle = self.snapshot(plan.group.id)?.title
        let cancelledReminders: [String] = try store.vault.transaction {
            if let fanout {
                guard let accepted else { throw GroupsFailure.invalidResponse }
                try controls.acceptedInTransaction(accepted, fanout: fanout)
            }
            if let newKey = plan.titleKey {
                try GroupTitleCrypto.saveKeyInTransaction(
                    newKey, epoch: snapshot?.epoch ?? (plan.group.epoch + 1), for: plan.group.id, in: store.vault)
            }
            if var resolved = snapshot {
                GroupTitleCrypto.resolveInTransaction(&resolved, in: store.vault)
                if resolved.title.isEmpty {
                    resolved.title =
                        (existingTitle?.isEmpty == false ? existingTitle : nil) ?? String(localized: "Encrypted group")
                }
                let saved = try store.snapshotsInTransaction().first { $0.id == resolved.id }
                if saved == nil || resolved.epoch >= saved!.epoch {
                    try store.saveInTransaction(resolved)
                }
            }
            try store.saveActiveIDsInTransaction(active)
            let reminders: [String] =
                plan.suffix == "/leave"
                ? try GroupsStore.purgeDerivedIndexesInTransaction(store.vault, group: plan.group.id) : []
            if let fanout { try controls.reconciledInTransaction(fanout) }
            try store.vault.remove("group-mutation", scope)
            try recovery.completedInTransaction(group: plan.group.id, request: plan.request)
            return reminders
        }
        if !cancelledReminders.isEmpty {
            MessageReminderScheduler.cancel(identifiers: cancelledReminders)
        }
        if plan.suffix == "/leave" {
            DeferredAlertScheduler.cancelForGroup(account: account, groupID: plan.group.id)
            invalidatePreferencesCache(plan.group.id)
        }
        try reloadSavedGroups()
    }

    func completeJoin(
        plan: GroupJoinApprovalPlan, scope: String, fanout: GroupFanout, accepted: GroupFanout.Acceptance
    ) throws {
        try store.vault.transaction {
            try controls.acceptedInTransaction(accepted, fanout: fanout)
            try controls.reconciledInTransaction(fanout)
            try store.vault.remove("group-join-plan", scope)
            try recovery.completedInTransaction(group: plan.group.id, request: plan.id)
        }
        revision += 1
    }

    @discardableResult func checkSavedGroupChange(_ group: UUID) async -> Bool {
        await perform {
            let entries = try recovery.entries(group: group)
            guard entries.count == 1, let entry = entries.first else {
                throw GroupsFailure.retryRequiresReview
            }
            let outcome: GroupOperationResolution
            if let receipt = entry.receipt {
                outcome = try entry.original.resolution(from: receipt)
            } else {
                outcome = try await api.resolve(entry.original)
            }
            try recovery.record(entry: entry, resolution: outcome)
            revision += 1
            switch outcome {
            case .cancelled:
                let current = try await api.detail(group)
                guard !closed else { return false }
                let updatedEntries = try recovery.entries(group: group)
                guard updatedEntries.count == 1, let refreshed = updatedEntries.first else {
                    throw GroupsFailure.retryRequiresReview
                }
                recoveryReview = GroupRecoveryReview(entry: refreshed, current: current)
            case .admitted(_, let originalResult, _):
                guard let link = entry.links.first else { throw GroupsFailure.invalidResponse }
                let decoder = JSONDecoder()
                switch link.kind {
                case "group-mutation":
                    let plan: GroupMutationPlan = try store.vault.readTransaction {
                        guard let bytes = try store.vault.get(link.kind, link.id) else {
                            throw GroupsFailure.invalidResponse
                        }
                        return try decoder.decode(GroupMutationPlan.self, from: bytes)
                    }
                    guard plan.group.id == group, plan.request == entry.original.request else {
                        throw GroupsFailure.invalidResponse
                    }
                    let fanout: GroupFanout? = try store.vault.readTransaction {
                        guard let controlLink = entry.links.first(where: { $0.kind == "group-control-outgoing" }) else {
                            return nil
                        }
                        guard let bytes = try store.vault.get(controlLink.kind, controlLink.id) else {
                            throw GroupsFailure.invalidResponse
                        }
                        return try decoder.decode(GroupFanout.self, from: bytes)
                    }
                    if plan.suffix == "/leave" {
                        let flag = try decoder.decode(GroupsAPI.Flag.self, from: originalResult)
                        guard flag.left == true else { throw GroupsFailure.invalidResponse }
                        try completeMutation(
                            plan: plan, scope: link.id, fanout: fanout, snapshot: nil,
                            accepted: flag.control_acceptance)
                    } else {
                        let changed = try decoder.decode(GroupsAPI.Changed.self, from: originalResult)
                        try completeMutation(
                            plan: plan, scope: link.id, fanout: fanout, snapshot: changed.snapshot,
                            accepted: changed.control_acceptance)
                    }
                case "group-join-plan":
                    let plan: GroupJoinApprovalPlan = try store.vault.readTransaction {
                        guard let bytes = try store.vault.get(link.kind, link.id) else {
                            throw GroupsFailure.invalidResponse
                        }
                        return try decoder.decode(GroupJoinApprovalPlan.self, from: bytes)
                    }
                    guard plan.group.id == group, plan.id == entry.original.request else {
                        throw GroupsFailure.invalidResponse
                    }
                    let controlLinks = entry.links.filter { $0.kind == "group-control-outgoing" }
                    guard controlLinks.count == 1, let controlLink = controlLinks.first else {
                        throw GroupsFailure.invalidResponse
                    }
                    let fanout: GroupFanout = try store.vault.readTransaction {
                        guard let bytes = try store.vault.get(controlLink.kind, controlLink.id) else {
                            throw GroupsFailure.invalidResponse
                        }
                        return try decoder.decode(GroupFanout.self, from: bytes)
                    }
                    let acceptance = try decoder.decode(GroupFanout.Acceptance.self, from: originalResult)
                    try completeJoin(plan: plan, scope: link.id, fanout: fanout, accepted: acceptance)
                default:
                    throw GroupsFailure.invalidResponse
                }
                notice = String(
                    localized:
                        "Vipi had already applied this exact saved change. Its original outcome is now reconciled.")
            }
            return true
        } ?? false
    }

    @discardableResult func confirmCancelledGroupChange() async -> Bool {
        await perform {
            guard let review = recoveryReview else { throw GroupsFailure.retryRequiresReview }
            let current = try await api.detail(review.current.id)
            if current != review.current {
                recoveryReview = GroupRecoveryReview(entry: review.entry, current: current)
                throw GroupsFailure.membershipChanged
            }
            let fallbackTitle = snapshot(current.id)?.title
            try recovery.archiveCancelled(entry: review.entry, reviewed: current) {
                var resolved = current
                GroupTitleCrypto.resolveInTransaction(&resolved, in: store.vault)
                if resolved.title.isEmpty {
                    resolved.title =
                        (fallbackTitle?.isEmpty == false ? fallbackTitle : nil) ?? String(localized: "Encrypted group")
                }
                try store.saveInTransaction(resolved)
            }
            recoveryReview = nil
            try reloadSavedGroups()
            notice = String(
                localized:
                    "The earlier change was cancelled and saved privately. You can now choose a new change with a new request."
            )
            return true
        } ?? false
    }
}
