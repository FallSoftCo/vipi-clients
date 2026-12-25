import CryptoKit
import Foundation
import VipiCore

/// All group content, drafts and notification/read preferences live in the same
/// account-bound encrypted vault as direct chats. Never UserDefaults/plain files.
final class GroupsStore: @unchecked Sendable {
    static let historyKind = "group-history"
    static let historyMetaKind = "group-history-meta"
    static let queuedKind = "group-queued"
    static let latestSeqPrefix = "group-latest-seq:"
    private struct HistoryBackfillCursor: Codable {
        var before: String?
        var done: Bool = false
    }
    static func historyKey(group: UUID, createdAt: Int64, id: UUID) -> String {
        group.uuidString.lowercased() + "/" + String(format: "%019lld", max(0, createdAt)) + "/"
            + id.uuidString.lowercased()
    }
    let vault: MessageVault
    private let inboxLock = NSLock()
    private var inboxVersions: [UUID: Int] = [:]
    func inboxVersion(_ group: UUID) -> Int { inboxLock.withLock { inboxVersions[group, default: 0] } }
    func invalidateInbox(_ group: UUID) {
        inboxLock.withLock { inboxVersions[group, default: 0] += 1 }
    }
    private let encoder = JSONEncoder(), decoder = JSONDecoder()
    init(vault: MessageVault) { self.vault = vault }
    private func key(_ id: UUID) -> String { id.uuidString.lowercased() }
    struct CreationDraft: Codable {
        let title: String
        let selected: Set<UUID>
        var groupID: UUID?
    }
    func creationDraft() throws -> CreationDraft? {
        try vault.readTransaction {
            try vault.get("group-composer", "draft").map { try decoder.decode(CreationDraft.self, from: $0) }
        }
    }
    func saveCreationDraft(_ draft: CreationDraft) throws {
        try vault.transaction {
            if let bytes = try vault.get("group-composer", "draft"),
                let pending = try decoder.decode(CreationDraft.self, from: bytes).groupID, pending != draft.groupID
            {
                throw GroupsFailure.retryRequiresReview
            }
            try vault.put("group-composer", "draft", encoder.encode(draft))
        }
    }
    func clearCreationDraft(for groupID: UUID) throws {
        try vault.transaction {
            if let bytes = try vault.get("group-composer", "draft"),
                try decoder.decode(CreationDraft.self, from: bytes).groupID == groupID
            {
                try vault.remove("group-composer", "draft")
            }
        }
    }
    func snapshots() throws -> [GroupSnapshot] {
        try vault.readTransaction { try snapshotsInTransaction() }
    }
    func snapshotsInTransaction() throws -> [GroupSnapshot] {
        try vault.ids("group-roster").compactMap { id in
            try vault.get("group-roster", id).map { try decoder.decode(GroupSnapshot.self, from: $0) }
        }
    }
    func activeIDs() throws -> Set<UUID>? {
        try vault.readTransaction {
            try vault.get("group-active", "ids").map { Set(try decoder.decode([UUID].self, from: $0)) }
        }
    }
    func saveActiveIDs(_ ids: Set<UUID>) throws {
        try vault.transaction { try saveActiveIDsInTransaction(ids) }
    }
    func saveActiveIDsInTransaction(_ ids: Set<UUID>) throws {
        try vault.put("group-active", "ids", encoder.encode(Array(ids)))
    }
    @discardableResult
    func save(_ value: GroupSnapshot) throws -> GroupSnapshot {
        try vault.transaction { try saveInTransaction(value) }
    }
    @discardableResult
    func saveInTransaction(_ value: GroupSnapshot) throws -> GroupSnapshot {
        try value.validate()
        var effective = value
        if let bytes = try vault.get("group-roster", key(value.id)) {
            let old = try decoder.decode(GroupSnapshot.self, from: bytes)
            guard
                GroupProtocolNegotiation.isValidTransition(
                    from: old.effectiveProtocolVersion, to: value.effectiveProtocolVersion)
            else { throw GroupsFailure.invalidResponse }
            guard value.epoch >= old.epoch else { throw GroupsFailure.membershipChanged }
            if value.isCompactSummary && !old.isCompactSummary && old.epoch == value.epoch {
                effective.members = old.members
                effective.invitations = old.invitations
                effective.join_requests = old.join_requests
            }
        }
        try vault.put("group-roster", key(effective.id), encoder.encode(effective))
        for person in effective.members {
            try vault.put("group-member", key(effective.id) + "/" + key(person.id), encoder.encode(person))
        }
        return effective
    }
    func cachedMember(_ group: UUID, person: UUID) throws -> GroupMember? {
        try vault.readTransaction {
            try vault.get("group-member", key(group) + "/" + key(person)).map {
                try decoder.decode(GroupMember.self, from: $0)
            }
        }
    }
    func preferences(_ id: UUID) throws -> GroupLocalPreferences {
        try vault.readTransaction {
            try vault.get("group-preferences", key(id)).map { try decoder.decode(GroupLocalPreferences.self, from: $0) }
                ?? .init()
        }
    }
    @discardableResult
    func updatePreferences(
        _ id: UUID, isCurrent: (() -> Bool)? = nil, _ change: (inout GroupLocalPreferences) -> Void
    ) throws -> GroupLocalPreferences {
        if let isCurrent, !isCurrent() { throw CancellationError() }
        return try vault.transaction {
            if let isCurrent, !isCurrent() { throw CancellationError() }
            let original =
                try vault.get("group-preferences", key(id)).map {
                    try decoder.decode(GroupLocalPreferences.self, from: $0)
                } ?? GroupLocalPreferences()
            var value = original
            change(&value)
            if value != original {
                try vault.put("group-preferences", key(id), encoder.encode(value))
            }
            return value
        }
    }
    func messageInTransaction(_ group: UUID, id: UUID) throws -> GroupMessage? {
        try vault.get("group-message", key(group) + "/" + key(id)).map {
            try decoder.decode(GroupMessage.self, from: $0)
        }
    }
    func message(_ group: UUID, id: UUID) throws -> GroupMessage? {
        try vault.readTransaction {
            try messageInTransaction(group, id: id)
        }
    }
    func messages(_ group: UUID, shouldAbort: (() -> Bool)? = nil) throws -> [GroupMessage] {
        try vault.readTransaction(shouldAbort: shouldAbort) {
            try messagesInTransaction(group)
        }
    }
    func messagesInTransaction(_ group: UUID) throws -> [GroupMessage] {
        let prefix = key(group) + "/"
        var result: [GroupMessage] = []
        var cursor: String?
        while true {
            let page = try vault.pageIDs("group-message", prefix: prefix, before: cursor, limit: 100)
            for id in page {
                if let bytes = try vault.get("group-message", id) {
                    result.append(try decoder.decode(GroupMessage.self, from: bytes))
                }
            }
            if page.count < 100 { break }
            cursor = page.last
        }
        return GroupMessage.sorted(result)
    }
    func saveMessageInTransaction(_ value: GroupMessage) throws {
        let id = key(value.groupID) + "/" + key(value.id)
        var wasAlreadyReceived = false
        if let bytes = try vault.get("group-message", id) {
            let saved = try decoder.decode(GroupMessage.self, from: bytes)
            wasAlreadyReceived = saved.delivery == .received
            guard saved.id == value.id, saved.groupID == value.groupID, saved.epoch == value.epoch,
                saved.membershipRevision == value.membershipRevision,
                saved.sender == value.sender, saved.text == value.text, saved.features == value.features,
                saved.collabObj == value.collabObj, saved.createdAt == value.createdAt,
                saved.ignoredReactionEvent == value.ignoredReactionEvent
            else { throw MessageJournal.Failure.conflict }
        }
        let isSilentPatch = value.isNonTimelineEvent
        if !isSilentPatch {
            try ConversationStreak.observeGroup(vault, value)
        }
        let groupKey = key(value.groupID)
        if try vault.get(Self.historyMetaKind, groupKey) == nil,
            try vault.pageIDs("group-message", prefix: groupKey + "/", before: nil, limit: 1).isEmpty
        {
            let cursor = HistoryBackfillCursor(before: nil, done: true)
            try vault.put(Self.historyMetaKind, groupKey, encoder.encode(cursor))
        }
        try vault.put("group-message", id, encoder.encode(value))
        try recordLatestSeqIfNeededInTransaction(value)
        if value.sender == vault.account && value.delivery == .queued {
            try vault.put(Self.queuedKind, id, Data([1]))
        } else {
            try vault.remove(Self.queuedKind, id)
        }
        if value.sender == vault.account, let collab = value.collabObj {
            try VipiCollabStore.applyOutgoingInTransaction(
                vault, ref: .group(value.groupID), payload: collab, now: value.createdAt)
        }
        if !isSilentPatch {
            try vault.put(
                Self.historyKind,
                Self.historyKey(group: value.groupID, createdAt: value.createdAt, id: value.id),
                Data(key(value.id).utf8))
            try ChatMediaDrawerStore.indexGroupMessageInTransaction(vault, message: value)
            if value.sender != vault.account && value.delivery == .received && !wasAlreadyReceived {
                var prefs =
                    try vault.get("group-preferences", groupKey).map {
                        try decoder.decode(GroupLocalPreferences.self, from: $0)
                    } ?? GroupLocalPreferences()
                var prefsChanged = false
                let pushMuted =
                    (try? vault.get("group-roster", groupKey))
                    .flatMap { try? decoder.decode(GroupSnapshot.self, from: $0) }
                    .map { $0.resolvedPushLevel == .muted } ?? false
                if ChatListRules.shouldAutoUnarchive(
                    archived: prefs.archived,
                    isIncoming: true,
                    isNewMessage: true,
                    isSilent: Self.shouldSuppressGroupAutoUnarchive(value),
                    isMuted: prefs.muted || pushMuted
                ) {
                    prefs.archived = false
                    prefsChanged = true
                }
                if prefs.isAtOrBeforeWatermark(id: value.id, createdAt: value.createdAt),
                    !prefs.outOfOrderReadIDs.contains(value.id),
                    !prefs.legacyReadIDs.contains(value.id)
                {
                    prefs.explicitUnreadIDs.insert(value.id)
                    if prefs.explicitUnreadIDs.count > GroupLocalPreferences.maxExplicitUnreadIDs {
                        let ranked = try prefs.explicitUnreadIDs.map { uid -> (UUID, Int64) in
                            (uid, try messageInTransaction(value.groupID, id: uid)?.createdAt ?? 0)
                        }.sorted { a, b in
                            a.1 != b.1 ? a.1 > b.1 : a.0.uuidString < b.0.uuidString
                        }
                        prefs.explicitUnreadIDs = Set(
                            ranked.prefix(GroupLocalPreferences.maxExplicitUnreadIDs).map(\.0))
                    }
                    prefsChanged = true
                }
                if prefsChanged {
                    try vault.put("group-preferences", groupKey, encoder.encode(prefs))
                }
            }
        }
        invalidateInbox(value.groupID)
    }
    private static func shouldSuppressGroupAutoUnarchive(_ value: GroupMessage) -> Bool {
        value.silent == true || value.heldUntilMs != nil
    }
    private static func isCountableGroupUnread(
        _ message: GroupMessage,
        account: UUID,
        prefs: GroupLocalPreferences,
        heldIDs: Set<UUID>
    ) -> Bool {
        !message.isNonTimelineEvent
            && message.sender != account
            && message.delivery == .received
            && !heldIDs.contains(message.id)
            && !prefs.isRead(id: message.id, createdAt: message.createdAt)
    }
    private func isEligibleForInbox(_ value: GroupMessage) -> Bool {
        !value.isNonTimelineEvent && value.withheldReason == nil
            && (value.sender == vault.account ? value.delivery == .accepted : value.delivery == .received)
    }
    private func recordLatestSeqIfNeededInTransaction(_ value: GroupMessage) throws {
        guard value.broadcastSeq != nil, isEligibleForInbox(value) else { return }
        let metaKey = Self.latestSeqPrefix + key(value.groupID)
        if let rawID = try vault.get("metadata", metaKey),
            let existingID = UUID(uuidString: String(decoding: rawID, as: UTF8.self)),
            let existing = try messageInTransaction(value.groupID, id: existingID),
            existing.broadcastSeq != nil, isEligibleForInbox(existing),
            !GroupMessage.isOrderedAfterForInbox(value, existing)
        {
            return
        }
        try vault.put("metadata", metaKey, Data(key(value.id).utf8))
    }
    func enqueueMessage(_ value: GroupMessage, isCurrent: (() -> Bool)? = nil) throws {
        try vault.transaction {
            if let isCurrent, !isCurrent() { throw CancellationError() }
            try saveMessageInTransaction(value)
            guard value.features?.reaction == nil && value.collabObj == nil else { return }
            let id = key(value.groupID)
            if let bytes = try vault.get("group-preferences", id) {
                var preferences = try decoder.decode(GroupLocalPreferences.self, from: bytes)
                if preferences.draft == value.text {
                    preferences.draft = ""
                    try vault.put("group-preferences", id, encoder.encode(preferences))
                }
            }
            try vault.remove("compose-features", "group:" + id)
            try vault.remove("compose-preview-muted", "group:" + id)
        }
    }
    func saveMessage(_ value: GroupMessage, isCurrent: (() -> Bool)? = nil) throws {
        try vault.transaction {
            if let isCurrent, !isCurrent() { throw CancellationError() }
            try saveMessageInTransaction(value)
        }
    }
    /// Returns pending outgoing queued messages across `groupIDs` in O(queued) via `group-queued`.
    func queuedMessages(for groupIDs: Set<UUID>, account: UUID, limit: Int = 50) throws -> [GroupMessage] {
        guard !groupIDs.isEmpty else { return [] }
        let needsBackfill = try vault.readTransaction {
            try vault.get("metadata", "group-queued-index") == nil
        }
        if needsBackfill {
            try vault.transaction {
                if try vault.get("metadata", "group-queued-index") == nil {
                    for id in try vault.ids("group-message") {
                        guard let bytes = try vault.get("group-message", id),
                            let msg = try? decoder.decode(GroupMessage.self, from: bytes)
                        else { continue }
                        if msg.sender == account && msg.delivery == .queued {
                            try vault.put(Self.queuedKind, id, Data([1]))
                        }
                    }
                    try vault.put("metadata", "group-queued-index", Data([1]))
                }
            }
        }
        let allowedPrefixes = Set(groupIDs.map { key($0) + "/" })
        return try vault.readTransaction {
            var result: [GroupMessage] = []
            for queuedKey in try vault.ids(Self.queuedKind) {
                guard let slash = queuedKey.firstIndex(of: "/"),
                    allowedPrefixes.contains(String(queuedKey[...slash]))
                else { continue }
                guard let bytes = try vault.get("group-message", queuedKey),
                    let message = try? decoder.decode(GroupMessage.self, from: bytes),
                    message.sender == account, message.delivery == .queued
                else { continue }
                result.append(message)
            }
            return Array(GroupMessage.sorted(result).prefix(limit))
        }
    }
    func unread(_ group: UUID, account: UUID) throws -> Int {
        let groupKey = key(group)
        return try vault.readTransaction {
            let prefs =
                try vault.get("group-preferences", groupKey).map {
                    try decoder.decode(GroupLocalPreferences.self, from: $0)
                } ?? GroupLocalPreferences()
            let heldIDs = try EtiquetteHoldStore.heldMessageIDsInTransaction(
                vault, conversationKey: EtiquetteHoldStore.groupConversationKey(group))
            if try Self.isHistoryBackfillDoneInTransaction(vault, group: group) {
                var count = 0
                var countedExplicit: Set<UUID> = []
                var page = try vault.pageIDs(Self.historyKind, prefix: groupKey + "/", before: nil, limit: 32)
                var cursor: String? = nil
                while !page.isEmpty {
                    var reachedWatermark = false
                    for hKey in page {
                        guard let idBytes = try vault.get(Self.historyKind, hKey) else { continue }
                        let msgKey = String(decoding: idBytes, as: UTF8.self)
                        guard let raw = try vault.get("group-message", groupKey + "/" + msgKey),
                            let message = try? decoder.decode(GroupMessage.self, from: raw)
                        else { continue }
                        if prefs.isAtOrBeforeWatermark(id: message.id, createdAt: message.createdAt) {
                            reachedWatermark = true
                            break
                        }
                        if Self.isCountableGroupUnread(message, account: account, prefs: prefs, heldIDs: heldIDs) {
                            count += 1
                            countedExplicit.insert(message.id)
                        }
                    }
                    if reachedWatermark || page.count < 32 { break }
                    cursor = page.last
                    page = try vault.pageIDs(Self.historyKind, prefix: groupKey + "/", before: cursor, limit: 32)
                }
                for explicitID in prefs.explicitUnreadIDs where !countedExplicit.contains(explicitID) {
                    guard let message = try messageInTransaction(group, id: explicitID),
                        Self.isCountableGroupUnread(message, account: account, prefs: prefs, heldIDs: heldIDs)
                    else { continue }
                    count += 1
                }
                return count
            }
            return try messagesInTransaction(group).filter {
                Self.isCountableGroupUnread($0, account: account, prefs: prefs, heldIDs: heldIDs)
            }.count
        }
    }
    func markRead(_ group: UUID, visible: Set<UUID>) throws {
        let groupKey = key(group)
        var changed = false
        try vault.transaction {
            _ = try EtiquetteHoldStore.clearConversationInTransaction(
                vault, conversationKey: EtiquetteHoldStore.groupConversationKey(group))
            var prefs =
                try vault.get("group-preferences", groupKey).map {
                    try decoder.decode(GroupLocalPreferences.self, from: $0)
                } ?? GroupLocalPreferences()
            guard !visible.isEmpty || !prefs.legacyReadIDs.isEmpty || prefs.manual_unread else { return }
            if prefs.manual_unread {
                prefs.manual_unread = false
                changed = true
            }
            var resolved: [(id: UUID, createdAt: Int64)] = []
            var unmatched: [UUID] = []
            var newlyReadIDs: Set<UUID> = []
            for id in visible {
                newlyReadIDs.insert(id)
                if let msg = try messageInTransaction(group, id: id) {
                    if !prefs.isRead(id: msg.id, createdAt: msg.createdAt) {
                        changed = true
                    }
                    resolved.append((msg.id, msg.createdAt))
                } else {
                    if !prefs.outOfOrderReadIDs.contains(id) || prefs.explicitUnreadIDs.contains(id) {
                        changed = true
                    }
                    unmatched.append(id)
                }
            }
            for oooID in prefs.outOfOrderReadIDs where !newlyReadIDs.contains(oooID) {
                if let msg = try messageInTransaction(group, id: oooID) {
                    resolved.append((msg.id, msg.createdAt))
                }
            }
            if !prefs.legacyReadIDs.isEmpty {
                for legacyID in prefs.legacyReadIDs {
                    newlyReadIDs.insert(legacyID)
                    if let msg = try messageInTransaction(group, id: legacyID) {
                        resolved.append((msg.id, msg.createdAt))
                    } else {
                        unmatched.append(legacyID)
                    }
                }
                changed = true
            }
            guard changed else { return }
            let oldestUnread =
                resolved.isEmpty
                ? nil
                : try findOldestUnreadInTransaction(
                    group: group, groupKey: groupKey, resolved: resolved,
                    newlyReadIDs: newlyReadIDs, prefs: prefs)
            prefs.markRead(messages: resolved, unmatchedIDs: unmatched, oldestUnread: oldestUnread)
            try vault.put("group-preferences", groupKey, encoder.encode(prefs))
        }
        if changed {
            invalidateInbox(group)
        }
    }
    private func findOldestUnreadInTransaction(
        group: UUID,
        groupKey: String,
        resolved: [(id: UUID, createdAt: Int64)],
        newlyReadIDs: Set<UUID>,
        prefs: GroupLocalPreferences
    ) throws -> (createdAt: Int64, id: UUID)? {
        var oldestUnread: (createdAt: Int64, id: UUID)? = nil
        func considerUnread(_ msg: GroupMessage) {
            guard !msg.isNonTimelineEvent,
                msg.sender != vault.account, msg.delivery == .received,
                !newlyReadIDs.contains(msg.id),
                !prefs.isRead(id: msg.id, createdAt: msg.createdAt)
            else { return }
            if let current = oldestUnread {
                if msg.createdAt < current.createdAt
                    || (msg.createdAt == current.createdAt
                        && msg.id.uuidString.lowercased() < current.id.uuidString.lowercased())
                {
                    oldestUnread = (msg.createdAt, msg.id)
                }
            } else {
                oldestUnread = (msg.createdAt, msg.id)
            }
        }
        guard try Self.isHistoryBackfillDoneInTransaction(vault, group: group) else {
            for msg in try messagesInTransaction(group) { considerUnread(msg) }
            return oldestUnread
        }
        let minResolved = resolved.min { a, b in
            a.createdAt != b.createdAt
                ? a.createdAt < b.createdAt
                : a.id.uuidString.lowercased() < b.id.uuidString.lowercased()
        }
        for explicitID in prefs.explicitUnreadIDs where !newlyReadIDs.contains(explicitID) {
            if let msg = try messageInTransaction(group, id: explicitID) { considerUnread(msg) }
        }
        var cursor: String? = nil
        var done = false
        while !done {
            let page = try vault.pageIDs(Self.historyKind, prefix: groupKey + "/", before: cursor, limit: 32)
            if page.isEmpty { break }
            for hKey in page {
                guard let idBytes = try vault.get(Self.historyKind, hKey) else { continue }
                let msgKey = String(decoding: idBytes, as: UTF8.self)
                guard let raw = try vault.get("group-message", groupKey + "/" + msgKey),
                    let msg = try? decoder.decode(GroupMessage.self, from: raw)
                else { continue }
                if prefs.isAtOrBeforeWatermark(id: msg.id, createdAt: msg.createdAt) {
                    done = true
                    break
                }
                considerUnread(msg)
                if let minR = minResolved, let oldest = oldestUnread,
                    oldest.createdAt < minR.createdAt
                        || (oldest.createdAt == minR.createdAt
                            && oldest.id.uuidString.lowercased() <= minR.id.uuidString.lowercased())
                {
                    done = true
                    break
                }
            }
            if page.count < 32 { break }
            cursor = page.last
        }
        return oldestUnread
    }
    /// Marks every received message and any manual unread flag in `group` as read in one transaction.
    func markAllRead(_ group: UUID) throws {
        var changed = false
        try vault.transaction {
            changed = try Self.markAllReadInTransaction(
                vault: vault, group: group, decoder: decoder, encoder: encoder)
        }
        if changed {
            invalidateInbox(group)
        }
    }

    @discardableResult
    static func markAllReadInTransaction(
        vault: MessageVault,
        group: UUID,
        decoder: JSONDecoder = JSONDecoder(),
        encoder: JSONEncoder = JSONEncoder(),
        shouldAbort: (() -> Bool)? = nil
    ) throws -> Bool {
        if shouldAbort?() == true { throw CancellationError() }
        let groupKey = group.uuidString.lowercased()
        var prefs =
            try vault.get("group-preferences", groupKey).map {
                try decoder.decode(GroupLocalPreferences.self, from: $0)
            } ?? GroupLocalPreferences()
        let clearedHeld = try EtiquetteHoldStore.clearConversationInTransaction(
            vault, conversationKey: EtiquetteHoldStore.groupConversationKey(group))
        var changed =
            clearedHeld || prefs.manual_unread || !prefs.explicitUnreadIDs.isEmpty
            || !prefs.legacyReadIDs.isEmpty || !prefs.outOfOrderReadIDs.isEmpty
        prefs.manual_unread = false
        prefs.explicitUnreadIDs.removeAll()
        prefs.legacyReadIDs.removeAll()
        prefs.outOfOrderReadIDs.removeAll()
        if let newest = try latestReceivedMessageInTransaction(
            vault: vault, group: group, groupKey: groupKey, decoder: decoder, shouldAbort: shouldAbort),
            !prefs.isAtOrBeforeWatermark(id: newest.id, createdAt: newest.createdAt)
        {
            prefs.advanceWatermark(timestamp: newest.createdAt, messageID: newest.id)
            changed = true
        }
        if shouldAbort?() == true { throw CancellationError() }
        if changed {
            try vault.put("group-preferences", groupKey, encoder.encode(prefs))
        }
        return changed
    }

    private static func latestReceivedMessageInTransaction(
        vault: MessageVault,
        group: UUID,
        groupKey: String,
        decoder: JSONDecoder,
        shouldAbort: (() -> Bool)? = nil
    ) throws -> (createdAt: Int64, id: UUID)? {
        var cursor: String? = nil
        while true {
            if shouldAbort?() == true { throw CancellationError() }
            let page = try vault.pageIDs(Self.historyKind, prefix: groupKey + "/", before: cursor, limit: 32)
            if page.isEmpty { break }
            for hKey in page {
                if shouldAbort?() == true { throw CancellationError() }
                guard let idBytes = try vault.get(Self.historyKind, hKey) else { continue }
                let msgKey = String(decoding: idBytes, as: UTF8.self)
                guard let raw = try vault.get("group-message", groupKey + "/" + msgKey),
                    let msg = try? decoder.decode(GroupMessage.self, from: raw),
                    !msg.isNonTimelineEvent && msg.sender != vault.account && msg.delivery == .received
                else { continue }
                return (msg.createdAt, msg.id)
            }
            if page.count < 32 { break }
            cursor = page.last
        }
        guard !(try Self.isHistoryBackfillDoneInTransaction(vault, group: group)) else { return nil }
        var legacyCursor: String? = nil
        var latestReceived: GroupMessage? = nil
        while true {
            if shouldAbort?() == true { throw CancellationError() }
            let page = try vault.pageIDs("group-message", prefix: groupKey + "/", before: legacyCursor, limit: 100)
            for id in page {
                if shouldAbort?() == true { throw CancellationError() }
                guard let bytes = try vault.get("group-message", id),
                    let msg = try? decoder.decode(GroupMessage.self, from: bytes),
                    !msg.isNonTimelineEvent && msg.sender != vault.account && msg.delivery == .received
                else { continue }
                if latestReceived == nil || GroupMessage.isOrderedAfterForInbox(msg, latestReceived!) {
                    latestReceived = msg
                }
            }
            if page.count < 100 { break }
            legacyCursor = page.last
        }
        return latestReceived.map { ($0.createdAt, $0.id) }
    }
    /// Returns timestamp-ordered newest-first group messages via the `group-history` secondary index.
    func historyPage(group: UUID, before: String? = nil, limit: Int = 50) throws -> [GroupMessage] {
        try historyPageWithCursor(group: group, before: before, limit: limit).messages
    }
    /// Paginated newest-first reader returning the next keyset cursor and whether more pages exist.
    func historyPageWithCursor(
        group: UUID, before: String? = nil, limit: Int = 50, shouldAbort: (() -> Bool)? = nil
    ) throws -> (messages: [GroupMessage], nextCursor: String?, hasMore: Bool) {
        let clamped = max(1, min(100, limit))
        let groupKey = key(group)
        return try vault.readTransaction(shouldAbort: shouldAbort) {
            let fetchLimit = min(100, clamped + 1)
            let cursors = try vault.pageIDs(
                Self.historyKind, prefix: groupKey + "/", before: before, limit: fetchLimit)
            let hasMore = cursors.count > clamped
            let pageCursors = hasMore ? Array(cursors.prefix(clamped)) : cursors
            var result: [GroupMessage] = []
            result.reserveCapacity(pageCursors.count)
            for cursor in pageCursors {
                guard let idBytes = try vault.get(Self.historyKind, cursor) else { continue }
                let msgKey = String(decoding: idBytes, as: UTF8.self)
                if let raw = try vault.get("group-message", groupKey + "/" + msgKey),
                    let message = try? decoder.decode(GroupMessage.self, from: raw),
                    !message.isNonTimelineEvent
                {
                    result.append(message)
                }
            }
            return (
                GroupMessage.sortedNewestFirst(result),
                hasMore ? pageCursors.last : nil,
                hasMore
            )
        }
    }
    static func isHistoryBackfillDoneInTransaction(_ vault: MessageVault, group: UUID) throws -> Bool {
        let groupKey = group.uuidString.lowercased()
        guard let bytes = try vault.get(historyMetaKind, groupKey),
            let state = try? JSONDecoder().decode(HistoryBackfillCursor.self, from: bytes)
        else { return false }
        return state.done
    }
    /// Lazily backfills `group-history` from legacy `group-message` records in bounded chunks.
    @discardableResult
    static func backfillHistoryChunk(_ vault: MessageVault, group: UUID, chunkSize: Int = 40) throws -> Bool {
        let limit = max(1, min(100, chunkSize))
        let groupKey = group.uuidString.lowercased()
        return try vault.transaction {
            let decoder = JSONDecoder()
            var state =
                try vault.get(historyMetaKind, groupKey).flatMap {
                    try? decoder.decode(HistoryBackfillCursor.self, from: $0)
                } ?? HistoryBackfillCursor()
            if state.done { return true }
            let page = try vault.pageIDs("group-message", prefix: groupKey + "/", before: state.before, limit: limit)
            for id in page {
                guard let raw = try vault.get("group-message", id),
                    let message = try? decoder.decode(GroupMessage.self, from: raw),
                    !message.isNonTimelineEvent
                else { continue }
                let hKey = historyKey(group: message.groupID, createdAt: message.createdAt, id: message.id)
                if try vault.get(historyKind, hKey) == nil {
                    try vault.put(historyKind, hKey, Data(message.id.uuidString.lowercased().utf8))
                }
            }
            state.before = page.last ?? state.before
            state.done = page.count < limit
            try vault.put(historyMetaKind, groupKey, JSONEncoder().encode(state))
            return state.done
        }
    }
    /// Atomically purges derived `group-history`, `drawer-*`, and `saved-message` indexes for a group
    /// inside the caller's transaction, returning any cancelled local reminder notification IDs.
    @discardableResult
    static func purgeDerivedIndexesInTransaction(_ vault: MessageVault, group: UUID) throws -> [String] {
        let groupKey = group.uuidString.lowercased()
        try removePrefixedKeysInTransaction(vault, kind: historyKind, prefix: groupKey + "/")
        try vault.remove(historyMetaKind, groupKey)
        if let prefsBytes = try vault.get("group-preferences", groupKey),
            var prefs = try? JSONDecoder().decode(GroupLocalPreferences.self, from: prefsBytes),
            prefs.pinned_at_ms != nil || prefs.archived || prefs.manual_unread
        {
            prefs.pinned_at_ms = nil
            prefs.archived = false
            prefs.manual_unread = false
            try vault.put("group-preferences", groupKey, JSONEncoder().encode(prefs))
        }
        try ChatMediaDrawerStore.purgeGroupInTransaction(vault, group: group)
        try VipiCollabStore.purgeGroupInTransaction(vault, group: group)
        _ = try EtiquetteHoldStore.clearConversationInTransaction(
            vault, conversationKey: EtiquetteHoldStore.groupConversationKey(group))
        return try SavedMessageStore.purgeGroupInTransaction(vault, group: group)
    }
    @discardableResult
    func deleteMessageInTransaction(_ group: UUID, id: UUID) throws -> EtiquetteHoldStore.ConversationMeta? {
        let groupKey = key(group)
        let msgKey = key(id)
        let rowKey = groupKey + "/" + msgKey
        if let raw = try vault.get("group-message", rowKey),
            let saved = try? decoder.decode(GroupMessage.self, from: raw)
        {
            try vault.remove(
                Self.historyKind,
                Self.historyKey(group: group, createdAt: saved.createdAt, id: id))
        }
        try vault.remove("group-message", rowKey)
        try vault.remove(Self.queuedKind, rowKey)
        invalidateInbox(group)
        return try EtiquetteHoldStore.removeMessageInTransaction(
            vault,
            conversationKey: EtiquetteHoldStore.groupConversationKey(group),
            messageID: id)
    }

    /// Deletes a group transactionally and cancels scheduled reminder notifications outside the SQLite lock.
    @discardableResult
    static func deleteGroup(_ vault: MessageVault, group: UUID) throws -> [String] {
        let cancelledReminders = try vault.transaction {
            try deleteGroupInTransaction(vault, group: group)
        }
        #if !VIPI_NOTIFICATION_EXTENSION
        DeferredAlertScheduler.cancelForGroup(account: vault.account, groupID: group)
        if !cancelledReminders.isEmpty {
            MessageReminderScheduler.cancel(identifiers: cancelledReminders)
        }
        #endif
        return cancelledReminders
    }
    /// Atomically deletes all locally stored messages, derived indexes, translation caches, membership,
    /// control-plane, quarantine, and active-group entries for a group inside the caller's transaction.
    /// Callers MUST cancel any returned reminder notification IDs outside the SQLite lock.
    @discardableResult
    static func deleteGroupInTransaction(_ vault: MessageVault, group: UUID) throws -> [String] {
        let groupKey = group.uuidString.lowercased()
        let prefix = groupKey + "/"
        let decoder = JSONDecoder()

        // Collect render IDs before deleting group-message rows so derivative translation caches purge cleanly.
        var removedRenderIDs: Set<String> = []
        var before: String? = nil
        while true {
            let page = try vault.pageIDs("group-message", prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for rowKey in page {
                let msgKey = String(rowKey.dropFirst(prefix.count))
                removedRenderIDs.insert("group:\(groupKey):\(msgKey)")
            }
            if page.count < 100 { break }
            before = page.last
        }
        for renderID in removedRenderIDs {
            let planPrefix = vault.opaqueID(scope: "word-plan-message-v1", value: renderID) + "/"
            try removePrefixedKeysInTransaction(vault, kind: "message-word-plan", prefix: planPrefix)
            let hashPrefix = SHA256.hash(data: Data(renderID.utf8)).map { String(format: "%02x", $0) }.joined() + "/"
            for namespace in [
                "full-message-translation", "full-message-translation-failure", "message-input-language"
            ] {
                try removePrefixedKeysInTransaction(vault, kind: namespace, prefix: hashPrefix)
            }
        }
        if !removedRenderIDs.isEmpty {
            try SpacedExposureStore.wipeInTransaction(vault, attachmentIDs: [], messageIDs: removedRenderIDs)
        }

        let cancelledReminders = try purgeDerivedIndexesInTransaction(vault, group: group)
        for kind in [
            "group-message", "group-member", "group-fanout", "group-fanout-lc", "group-fanout-pp",
            "group-quarantine-proof", "group-queued", "group-approved-history",
            "group-control-outgoing", "group-control-outgoing-change", "group-control-logical",
            "group-control-pending", "group-join-plan", "group-logical", "group-quarantine",
            "group-recovery-descriptor", "group-recovery-links", "group-recovery-receipt",
            "group-recovery-archive", "group-recovery-archived-record", "group-sk-quarantine",
            "group-sk-control-quarantine", "group-sk-peer-gen", "group-control-outbox",
            "group-sk-skip", "group-failed-control", "group-broadcast-pending"
        ] {
            try removePrefixedKeysInTransaction(vault, kind: kind, prefix: prefix)
        }
        let senderKeySuffix = "/" + groupKey
        for key in try vault.ids("sender-key") where key.hasSuffix(senderKeySuffix) {
            try vault.remove("sender-key", key)
        }
        for key in try vault.ids("group-mutation") where key.contains(groupKey) {
            try vault.remove("group-mutation", key)
        }
        struct HeldGroupProbe: Decodable {
            struct Item: Decodable { let group_id: UUID }
            let item: Item
        }
        for kind in ["group-held-envelope", "group-held-control"] {
            for key in try vault.ids(kind) {
                guard let bytes = try vault.get(kind, key),
                    let probe = try? decoder.decode(HeldGroupProbe.self, from: bytes),
                    probe.item.group_id == group
                else { continue }
                try vault.remove(kind, key)
            }
        }
        struct BudgetProbe: Decodable { let group: UUID }
        for key in try vault.ids("group-hold-budget") {
            guard let bytes = try vault.get("group-hold-budget", key),
                let entry = try? decoder.decode(BudgetProbe.self, from: bytes),
                entry.group == group
            else { continue }
            try vault.remove("group-hold-budget", key)
        }
        if let activeBytes = try vault.get("group-active", "ids"),
            var active = try? decoder.decode([UUID].self, from: activeBytes)
        {
            let beforeCount = active.count
            active.removeAll { $0 == group }
            if active.count != beforeCount {
                try vault.put("group-active", "ids", JSONEncoder().encode(active))
            }
        }
        try vault.remove("group-roster", groupKey)
        try vault.remove("group-approved", groupKey)
        try vault.remove("group-preferences", groupKey)
        try vault.remove("group-membership-conflict", groupKey)
        try vault.remove("group-last-rejection", groupKey)
        try vault.remove("group-invite-link", groupKey)
        try vault.remove("group-title-key", groupKey)
        try vault.remove("group-sk-meta", groupKey)
        try vault.remove("group-sk-count", groupKey)
        try vault.remove("group-broadcast-cursor", groupKey)
        try vault.remove("metadata", Self.latestSeqPrefix + groupKey)
        try PeerLearningStore.wipeGroupInTransaction(vault, group: group)
        try CustomSoundStore.wipeGroupInTransaction(vault, groupID: group)
        let storageKey = ConversationRef.group(group).storageKey
        try vault.remove("compose-features", storageKey)
        try vault.remove("compose-preview-muted", storageKey)
        try vault.remove("conversation-language", storageKey)
        let streakKey = "group/" + groupKey
        try vault.remove("streak-cursor", streakKey)
        try vault.remove("streak-reset", streakKey)
        try removePrefixedKeysInTransaction(vault, kind: "streak-days", prefix: streakKey + "/")
        let reactionPrefix = "group/" + groupKey + "/"
        for kind in ["reaction-state", "reaction-unresolved", "reaction-sequence"] {
            try removePrefixedKeysInTransaction(vault, kind: kind, prefix: reactionPrefix)
        }
        return cancelledReminders
    }
    private static func removePrefixedKeysInTransaction(
        _ vault: MessageVault, kind: String, prefix: String
    ) throws {
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(kind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page { try vault.remove(kind, key) }
            if page.count < 100 { break }
            before = page.last
        }
    }
}
