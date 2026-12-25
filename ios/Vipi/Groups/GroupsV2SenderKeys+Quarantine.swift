import Foundation

extension GroupsV2SenderKeys {
    static let controlQuarantineKind = "group-sk-control-quarantine"
    static let peerKeyGenKind = "group-sk-peer-gen"
    static let quarantineTTLMs: Int64 = 7 * 86_400_000
    static let controlQuarantineTTLMs: Int64 = 7 * 86_400_000
    static let maxControlQuarantinedPerGroup = 100
    static let maxMessageCursorHoldbackLag = 500

    func seqQuarantineKey(groupID: UUID, seq: Int, messageID: UUID) -> String {
        let paddedSeq = String(format: "%019lld", Int64(max(0, seq)))
        return "\(groupID.uuidString.lowercased())/\(paddedSeq)/\(messageID.uuidString.lowercased())"
    }

    private func legacyQuarantineKey(groupID: UUID, messageID: UUID) -> String {
        "\(groupID.uuidString.lowercased())/\(messageID.uuidString.lowercased())"
    }

    // MARK: - Self-Healing Quarantine for Missing Sender Keys & Out-of-Order Controls

    func quarantineBroadcast(_ item: GroupV2QuarantinedBroadcast) throws {
        try vault.transaction {
            try quarantineBroadcastInTransaction(item)
        }
    }

    func quarantineBroadcastInTransaction(_ item: GroupV2QuarantinedBroadcast) throws {
        let prefix = item.group_id.uuidString.lowercased() + "/"
        let rowKey = seqQuarantineKey(groupID: item.group_id, seq: item.seq, messageID: item.message_id)
        let bucket = item.kind == "control" ? Self.controlQuarantineKind : Self.quarantineKind
        let maxEntries = item.kind == "control" ? Self.maxControlQuarantinedPerGroup : Self.maxQuarantinedPerGroup
        let existingBytes = try vault.get(bucket, rowKey)
        let preservedItem: GroupV2QuarantinedBroadcast
        if let existingBytes,
            let existing = try? JSONDecoder().decode(GroupV2QuarantinedBroadcast.self, from: existingBytes),
            existing.quarantined_at_ms < item.quarantined_at_ms
        {
            preservedItem = GroupV2QuarantinedBroadcast(
                group_id: item.group_id, seq: item.seq, message_id: item.message_id, sender_id: item.sender_id,
                sender_device_id: item.sender_device_id, epoch: item.epoch, kind: item.kind,
                cipher_type: item.cipher_type, ciphertext: item.ciphertext, attachment_ids: item.attachment_ids,
                silent: item.silent, created_at: item.created_at, expires_at: item.expires_at,
                quarantined_at_ms: existing.quarantined_at_ms)
        } else {
            preservedItem = item
        }
        let encoded = try JSONEncoder().encode(preservedItem)
        if existingBytes == nil {
            let existingKeys = try firstKeysInTransaction(bucket: bucket, prefix: prefix, limit: maxEntries)
            if existingKeys.count >= maxEntries, let oldest = existingKeys.last {
                // `pageIDs` returns keys ordered DESC; with 19-digit zero-padded `seq`, `.last` is
                // the oldest (lowest `seq`) quarantined entry in this bucket.
                try vault.remove(bucket, oldest)
            }
        }
        try vault.put(bucket, rowKey, encoded)
    }

    private func firstKeysInTransaction(bucket: String, prefix: String, limit: Int) throws -> [String] {
        var collected: [String] = []
        var cursor: String? = nil
        while collected.count < limit {
            let pageLimit = min(100, limit - collected.count)
            let page = try vault.pageIDs(bucket, prefix: prefix, before: cursor, limit: pageLimit)
            if page.isEmpty { break }
            collected.append(contentsOf: page)
            if page.count < pageLimit { break }
            cursor = page.last
        }
        return collected
    }

    func hasQuarantinedBroadcasts(groupID: UUID) throws -> Bool {
        let prefix = groupID.uuidString.lowercased() + "/"
        return try vault.readTransaction {
            if !(try vault.pageIDs(Self.controlQuarantineKind, prefix: prefix, before: nil, limit: 1)).isEmpty {
                return true
            }
            return !(try vault.pageIDs(Self.quarantineKind, prefix: prefix, before: nil, limit: 1)).isEmpty
        }
    }

    @discardableResult
    func pruneExpiredMessageQuarantine(
        groupID: UUID,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws -> Int {
        let prefix = groupID.uuidString.lowercased() + "/"
        let decoder = JSONDecoder()
        return try vault.transaction {
            var pruned = 0
            var cursor: String? = nil
            while true {
                let page = try vault.pageIDs(Self.quarantineKind, prefix: prefix, before: cursor, limit: 100)
                if page.isEmpty { break }
                for rowKey in page {
                    guard let bytes = try vault.get(Self.quarantineKind, rowKey),
                        let decoded = try? decoder.decode(GroupV2QuarantinedBroadcast.self, from: bytes)
                    else {
                        try vault.remove(Self.quarantineKind, rowKey)
                        pruned += 1
                        continue
                    }
                    if nowMs - decoded.quarantined_at_ms >= Self.quarantineTTLMs {
                        try vault.remove(Self.quarantineKind, rowKey)
                        _ = try EtiquetteHoldStore.removeMessageInTransaction(
                            vault,
                            conversationKey: EtiquetteHoldStore.groupConversationKey(groupID),
                            messageID: decoded.message_id)
                        pruned += 1
                    }
                }
                if page.count < 100 { break }
                cursor = page.last
            }
            return pruned
        }
    }

    func quarantinedBroadcasts(groupID: UUID, senderID: UUID? = nil) throws -> [GroupV2QuarantinedBroadcast] {
        let prefix = groupID.uuidString.lowercased() + "/"
        let decoder = JSONDecoder()
        return try vault.readTransaction {
            var items: [GroupV2QuarantinedBroadcast] = []
            var seenIDs = Set<UUID>()
            for kind in [Self.controlQuarantineKind, Self.quarantineKind] {
                var cursor: String? = nil
                while true {
                    let page = try vault.pageIDs(kind, prefix: prefix, before: cursor, limit: 100)
                    for rowKey in page {
                        if let bytes = try vault.get(kind, rowKey),
                            let decoded = try? decoder.decode(GroupV2QuarantinedBroadcast.self, from: bytes),
                            seenIDs.insert(decoded.message_id).inserted
                        {
                            if senderID == nil || decoded.sender_id == senderID {
                                items.append(decoded)
                            }
                        }
                    }
                    if page.count < 100 { break }
                    cursor = page.last
                }
            }
            return items.sorted { ($0.seq, $0.message_id.uuidString) < ($1.seq, $1.message_id.uuidString) }
        }
    }

    func quarantinedSenders(
        groupID: UUID,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws -> Set<UUID> {
        let items = try quarantinedBroadcasts(groupID: groupID, senderID: nil)
        return Set(
            items.compactMap { item in
                let ttl = item.kind == "control" ? Self.controlQuarantineTTLMs : Self.quarantineTTLMs
                return nowMs - item.quarantined_at_ms < ttl ? item.sender_id : nil
            })
    }

    /// Prunes quarantined controls that exceeded the 7-day TTL or belong to blocked / permanently
    /// `skippedBlocked` senders so a single undecryptable control never pins `safeSeq` forever.
    @discardableResult
    func pruneExpiredOrBlockedControlQuarantine(
        groupID: UUID,
        blockedPeers: Set<UUID> = [],
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws -> Int {
        try pruneExpiredOrBlockedQuarantine(
            bucket: Self.controlQuarantineKind,
            ttlMs: Self.controlQuarantineTTLMs,
            groupID: groupID,
            blockedPeers: blockedPeers,
            nowMs: nowMs)
    }

    /// Prunes quarantined `message` entries that exceeded the 7-day TTL or belong to blocked /
    /// permanently `skippedBlocked` senders so undecryptable messages never pin `safeSeq`.
    @discardableResult
    func pruneExpiredOrBlockedMessageQuarantine(
        groupID: UUID,
        blockedPeers: Set<UUID> = [],
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws -> Int {
        try pruneExpiredOrBlockedQuarantine(
            bucket: Self.quarantineKind,
            ttlMs: Self.quarantineTTLMs,
            groupID: groupID,
            blockedPeers: blockedPeers,
            nowMs: nowMs)
    }

    private func pruneExpiredOrBlockedQuarantine(
        bucket: String,
        ttlMs: Int64,
        groupID: UUID,
        blockedPeers: Set<UUID>,
        nowMs: Int64
    ) throws -> Int {
        let prefix = groupID.uuidString.lowercased() + "/"
        let decoder = JSONDecoder()
        return try vault.transaction {
            var pruned = 0
            var cursor: String? = nil
            while true {
                let page = try vault.pageIDs(bucket, prefix: prefix, before: cursor, limit: 100)
                if page.isEmpty { break }
                for rowKey in page {
                    guard let bytes = try vault.get(bucket, rowKey),
                        let decoded = try? decoder.decode(GroupV2QuarantinedBroadcast.self, from: bytes)
                    else {
                        try vault.remove(bucket, rowKey)
                        pruned += 1
                        continue
                    }
                    let expired = nowMs - decoded.quarantined_at_ms >= ttlMs
                    let senderKey = decoded.sender_id.uuidString.lowercased()
                    let blocked =
                        blockedPeers.contains(decoded.sender_id)
                        || (try? vault.get("blocked", senderKey)) != nil
                        || (try? skipStateInTransaction(groupID: groupID, userID: decoded.sender_id))?.reason
                            == .skippedBlocked
                    if expired || blocked {
                        try vault.remove(bucket, rowKey)
                        if bucket == Self.quarantineKind {
                            _ = try EtiquetteHoldStore.removeMessageInTransaction(
                                vault,
                                conversationKey: EtiquetteHoldStore.groupConversationKey(groupID),
                                messageID: decoded.message_id)
                        }
                        pruned += 1
                    }
                }
                if page.count < 100 { break }
                cursor = page.last
            }
            return pruned
        }
    }

    func minUnresolvedControlSeq(
        groupID: UUID,
        nowMs: Int64? = nil,
        blockedPeers: Set<UUID> = []
    ) throws -> Int? {
        try vault.readTransaction {
            try minUnresolvedSeqInTransaction(
                bucket: Self.controlQuarantineKind,
                ttlMs: Self.controlQuarantineTTLMs,
                groupID: groupID,
                nowMs: nowMs,
                blockedPeers: blockedPeers,
                maxLagBehindSeq: nil)
        }
    }

    /// Returns the lowest unresolved quarantined sequence across both `control` and `message`
    /// buckets so broadcast ACK never skips an unbootstrapped or missing-key message.
    /// Expired/blocked/`skippedBlocked` rows are ignored, and `message` rows lagging more than
    /// `maxMessageCursorHoldbackLag` behind `highestObservedSeq` stop holding back the cursor
    /// while remaining quarantined for SKDM replay.
    func minUnresolvedBroadcastSeq(
        groupID: UUID,
        nowMs: Int64,
        blockedPeers: Set<UUID> = [],
        highestObservedSeq: Int
    ) throws -> Int? {
        try vault.readTransaction {
            let minControl = try minUnresolvedSeqInTransaction(
                bucket: Self.controlQuarantineKind,
                ttlMs: Self.controlQuarantineTTLMs,
                groupID: groupID,
                nowMs: nowMs,
                blockedPeers: blockedPeers,
                maxLagBehindSeq: nil)
            let minMessage = try minUnresolvedSeqInTransaction(
                bucket: Self.quarantineKind,
                ttlMs: Self.quarantineTTLMs,
                groupID: groupID,
                nowMs: nowMs,
                blockedPeers: blockedPeers,
                maxLagBehindSeq: highestObservedSeq)
            switch (minControl, minMessage) {
            case (let c?, let m?): return min(c, m)
            case (let c?, nil): return c
            case (nil, let m?): return m
            case (nil, nil): return nil
            }
        }
    }

    private func minUnresolvedSeqInTransaction(
        bucket: String,
        ttlMs: Int64,
        groupID: UUID,
        nowMs: Int64?,
        blockedPeers: Set<UUID>,
        maxLagBehindSeq: Int?
    ) throws -> Int? {
        let prefix = groupID.uuidString.lowercased() + "/"
        let decoder = JSONDecoder()
        var earliest: Int?
        var cursor: String? = nil
        while true {
            let page = try vault.pageIDs(bucket, prefix: prefix, before: cursor, limit: 100)
            for rowKey in page {
                if let bytes = try vault.get(bucket, rowKey),
                    let decoded = try? decoder.decode(GroupV2QuarantinedBroadcast.self, from: bytes)
                {
                    if let nowMs, nowMs - decoded.quarantined_at_ms >= ttlMs {
                        continue
                    }
                    let senderKey = decoded.sender_id.uuidString.lowercased()
                    if blockedPeers.contains(decoded.sender_id)
                        || (try? vault.get("blocked", senderKey)) != nil
                        || (try? skipStateInTransaction(groupID: groupID, userID: decoded.sender_id))?.reason
                            == .skippedBlocked
                    {
                        continue
                    }
                    if let highest = maxLagBehindSeq, highest > decoded.seq,
                        highest - decoded.seq > Self.maxMessageCursorHoldbackLag
                    {
                        continue
                    }
                    earliest = earliest.map { min($0, decoded.seq) } ?? decoded.seq
                }
            }
            if page.count < 100 { break }
            cursor = page.last
        }
        return earliest
    }

    func removeQuarantinedBroadcast(groupID: UUID, seq: Int? = nil, messageID: UUID, kind: String? = nil) throws {
        try vault.transaction {
            try removeQuarantinedBroadcastInTransaction(
                groupID: groupID, seq: seq, messageID: messageID, kind: kind)
        }
    }

    func removeQuarantinedBroadcastInTransaction(
        groupID: UUID, seq: Int? = nil, messageID: UUID, kind: String? = nil
    ) throws {
        if let seq {
            let rowKey = seqQuarantineKey(groupID: groupID, seq: seq, messageID: messageID)
            if kind == "control" {
                try vault.remove(Self.controlQuarantineKind, rowKey)
            } else if kind != nil {
                try vault.remove(Self.quarantineKind, rowKey)
            } else {
                try vault.remove(Self.controlQuarantineKind, rowKey)
                try vault.remove(Self.quarantineKind, rowKey)
            }
        } else {
            let suffix = "/" + messageID.uuidString.lowercased()
            let prefix = groupID.uuidString.lowercased() + "/"
            for bucket in [Self.controlQuarantineKind, Self.quarantineKind] {
                var cursor: String? = nil
                while true {
                    let page = try vault.pageIDs(bucket, prefix: prefix, before: cursor, limit: 100)
                    for rowKey in page where rowKey.hasSuffix(suffix) {
                        try vault.remove(bucket, rowKey)
                    }
                    if page.count < 100 { break }
                    cursor = page.last
                }
            }
        }
        try vault.remove(Self.quarantineKind, legacyQuarantineKey(groupID: groupID, messageID: messageID))
    }
}
