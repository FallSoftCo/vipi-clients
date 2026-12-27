import Foundation
import Observation
import CoreFoundation

enum ChatForegroundEvent: Equatable {
    case inbox, typing(UUID, Bool), receipts(UUID)
    case hello(invitationsRevision: Int64?)
    case groupInvitationsChanged(invitationsRevision: Int64)
    case deliveryStatus(messageID: UUID, state: String, acceptedAtMs: Int64?)
    case groupChanged(groupID: UUID, seq: Int, epoch: Int)
    case skdmRequested(groupID: UUID, requesterID: UUID, requesterDeviceID: UUID)

    static func decode(_ text: String) -> Self? {
        guard text.utf8.count <= 131_072,
            let object = try? JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any],
            let event = object["event"] as? String
        else { return nil }
        if event == "hello" || event == "delivery_ready" {
            let rev: Int64?
            if let num = object["invitations_revision"] as? NSNumber,
                CFGetTypeID(num) != CFBooleanGetTypeID(), num.int64Value >= 0
            {
                rev = num.int64Value
            } else {
                rev = nil
            }
            return .hello(invitationsRevision: rev)
        }
        if event == "group_invitations_changed" {
            guard let num = object["invitations_revision"] as? NSNumber,
                CFGetTypeID(num) != CFBooleanGetTypeID(), num.int64Value >= 0
            else { return nil }
            return .groupInvitationsChanged(invitationsRevision: num.int64Value)
        }
        if event == "delivery_status" {
            guard let rawID = object["message_id"] as? String, let messageID = UUID(uuidString: rawID),
                messageID.uuidString.lowercased() == rawID,
                let state = object["state"] as? String, !state.isEmpty
            else { return nil }
            let acceptedAt: Int64?
            if let num = object["accepted_at_ms"] as? NSNumber,
                CFGetTypeID(num) != CFBooleanGetTypeID(), num.int64Value >= 0
            {
                acceptedAt = num.int64Value
            } else {
                acceptedAt = nil
            }
            return .deliveryStatus(messageID: messageID, state: state, acceptedAtMs: acceptedAt)
        }
        if event == "delivery" {
            guard object["messages"] is [[String: Any]] else { return nil }
            return .inbox
        }
        if event == "inbox_changed" { return object.count == 1 ? .inbox : nil }
        if event == "group_changed" {
            guard object.count == 4,
                let rawGroup = object["group_id"] as? String, let groupID = UUID(uuidString: rawGroup),
                groupID.uuidString.lowercased() == rawGroup,
                let seqNum = object["seq"] as? NSNumber, CFGetTypeID(seqNum) != CFBooleanGetTypeID(),
                let epochNum = object["epoch"] as? NSNumber, CFGetTypeID(epochNum) != CFBooleanGetTypeID(),
                seqNum.intValue >= 0, epochNum.intValue >= 1
            else { return nil }
            return .groupChanged(groupID: groupID, seq: seqNum.intValue, epoch: epochNum.intValue)
        }
        if event == "skdm_requested" {
            guard object.count == 4,
                let rawGroup = object["group_id"] as? String, let groupID = UUID(uuidString: rawGroup),
                groupID.uuidString.lowercased() == rawGroup,
                let rawRequester = object["requester_id"] as? String,
                let requesterID = UUID(uuidString: rawRequester),
                requesterID.uuidString.lowercased() == rawRequester,
                let rawDevice = object["requester_device_id"] as? String,
                let requesterDeviceID = UUID(uuidString: rawDevice),
                requesterDeviceID.uuidString.lowercased() == rawDevice
            else { return nil }
            return .skdmRequested(groupID: groupID, requesterID: requesterID, requesterDeviceID: requesterDeviceID)
        }
        guard let raw = object["peer"] as? String, let peer = UUID(uuidString: raw),
            peer.uuidString.lowercased() == raw
        else { return nil }
        if event == "receipts_changed", object.count == 2 { return .receipts(peer) }
        if event == "typing", object.count == 3, let active = object["active"] as? NSNumber,
            CFGetTypeID(active) == CFBooleanGetTypeID()
        {
            return .typing(peer, active.boolValue)
        }
        return nil
    }
}

struct ChatReadReply: Decodable, Sendable {
    let acknowledged: [UUID]
    let read: [UUID]
}
private actor ChatReadLedger {
    let vault: MessageVault
    private let isBackgrounded: @Sendable () -> Bool
    init(_ vault: MessageVault, isBackgrounded: @escaping @Sendable () -> Bool) {
        self.vault = vault
        self.isBackgrounded = isBackgrounded
    }
    private func ensureForeground() throws {
        try Task.checkCancellation()
        guard !isBackgrounded() else { throw CancellationError() }
    }
    func note(_ ids: [UUID], peer: UUID) throws {
        try ensureForeground()
        try vault.transaction(shouldAbort: isBackgrounded) {
            for id in ids {
                let key = id.uuidString.lowercased()
                guard let bytes = try vault.get("incoming", key) else { continue }
                var message = try JSONDecoder().decode(StoredChat.self, from: bytes)
                guard message.features?.reaction == nil, message.envelope.sender == peer, message.seen != true else {
                    continue
                }
                message.seen = true
                try vault.put("incoming", key, JSONEncoder().encode(message))
                try vault.put("read-pending", "q." + key, Data(peer.uuidString.utf8))
            }
        }
    }
    func checking(_ ids: [UUID], peer: UUID) throws -> [UUID] {
        try ensureForeground()
        return try vault.readTransaction(shouldAbort: isBackgrounded) {
            try ids.filter { id in
                guard let bytes = try vault.get("outgoing", id.uuidString.lowercased()) else { return false }
                let message = try JSONDecoder().decode(StoredChat.self, from: bytes)
                return message.features?.reaction == nil && message.envelope.recipient == peer
                    && ["accepted", "delivered"].contains(message.state)
            }
        }
    }
    func pending(before: String?) throws -> (groups: [UUID: [UUID]], next: String?) {
        try ensureForeground()
        return try vault.readTransaction(shouldAbort: isBackgrounded) {
            let keys = try vault.pageIDs("read-pending", prefix: "q.", before: before, limit: 64)
            var groups: [UUID: [UUID]] = [:]
            for key in keys {
                guard let id = UUID(uuidString: String(key.dropFirst(2))),
                    let data = try vault.get("read-pending", key),
                    let peer = UUID(uuidString: String(decoding: data, as: UTF8.self))
                else { throw MessageVault.Failure.invalidRecord }
                groups[peer, default: []].append(id)
            }
            return (groups, keys.count == 64 ? keys.last : nil)
        }
    }
    func apply(_ reply: ChatReadReply, for peer: UUID, seen: [UUID], check: [UUID]) throws -> Bool {
        try ensureForeground()
        guard Set(reply.acknowledged).isSubset(of: Set(seen)), Set(reply.read).isSubset(of: Set(check)) else {
            throw MessageVault.Failure.invalidRecord
        }
        return try vault.transaction(shouldAbort: isBackgrounded) {
            for id in reply.acknowledged { try vault.remove("read-pending", "q." + id.uuidString.lowercased()) }
            var changed = false
            for id in reply.read {
                let key = id.uuidString.lowercased()
                guard let bytes = try vault.get("outgoing", key) else { continue }
                var message = try JSONDecoder().decode(StoredChat.self, from: bytes)
                guard message.features?.reaction == nil, message.envelope.recipient == peer,
                    ["delivered", "accepted"].contains(message.state)
                else { continue }
                try ConversationStreak.observe(
                    vault, scope: .direct, id: peer, sender: vault.account, at: message.envelope.createdAt)
                message.state = "read"
                try vault.put("outgoing", key, JSONEncoder().encode(message))
                try vault.remove("pending", key)
                changed = true
            }
            return changed
        }
    }
}

@MainActor @Observable final class ChatActivityEvents {
    private let ledger: ChatReadLedger
    private let eligible: (UUID) -> Bool
    private let sendTyping: (UUID, Bool) async throws -> Void
    private let receipts: (UUID, [UUID], [UUID]) async throws -> ChatReadReply
    private let changed: () -> Void
    private let isBackgrounded: @Sendable () -> Bool
    private var remote: [UUID: Task<Void, Never>] = [:]
    @ObservationIgnored private var currentPeer: UUID?
    @ObservationIgnored private var seen: [UUID] = []
    @ObservationIgnored private var notedPeer: UUID?
    @ObservationIgnored private var notedSeen: Set<UUID> = []
    @ObservationIgnored private var pendingNoteIDs: Set<UUID> = []
    @ObservationIgnored private var checking: [UUID] = []
    @ObservationIgnored private var typingPeer: UUID?
    @ObservationIgnored private var activeAt = Date.distantPast
    @ObservationIgnored private var idle: Task<Void, Never>?
    @ObservationIgnored private var sender: Task<Void, Never>?
    @ObservationIgnored private var noteTask: Task<Void, Never>?
    @ObservationIgnored private var noteGeneration: UInt64 = 0
    @ObservationIgnored private var worker: Task<Void, Never>?
    @ObservationIgnored private var workerGeneration: UInt64 = 0
    @ObservationIgnored private var typing: [UUID: Bool] = [:]
    @ObservationIgnored private var dirty = false
    @ObservationIgnored private var paused = false
    @ObservationIgnored private var closed = false
    init(
        vault: MessageVault, eligible: @escaping (UUID) -> Bool,
        sendTyping: @escaping (UUID, Bool) async throws -> Void,
        receipts: @escaping (UUID, [UUID], [UUID]) async throws -> ChatReadReply, changed: @escaping () -> Void,
        isBackgrounded: @escaping @Sendable () -> Bool = { false }
    ) {
        ledger = ChatReadLedger(vault, isBackgrounded: isBackgrounded)
        self.eligible = eligible
        self.sendTyping = sendTyping
        self.receipts = receipts
        self.changed = changed
        self.isBackgrounded = isBackgrounded
    }
    func isTyping(_ peer: UUID) -> Bool { !paused && remote[peer] != nil && eligible(peer) }
    func event(_ event: ChatForegroundEvent) {
        guard !closed else { return }
        switch event {
        case .inbox: wake()
        case let .receipts(peer): if peer == currentPeer { wake() }
        case .groupChanged, .skdmRequested, .hello, .groupInvitationsChanged, .deliveryStatus: break
        case let .typing(peer, active):
            guard !paused, !isBackgrounded() else { return }
            remote.removeValue(forKey: peer)?.cancel()
            if active && peer == currentPeer && eligible(peer) {
                remote[peer] = Task { [weak self] in
                    do {
                        try await Task.sleep(for: .seconds(7))
                        self?.remote.removeValue(forKey: peer)
                    } catch {}
                }
            }
        }
    }
    func composer(_ peer: UUID, active: Bool) {
        guard !closed, !paused, !isBackgrounded(), active ? eligible(peer) : typingPeer == peer else { return }
        if active && typingPeer == peer {
            if Date().timeIntervalSince(activeAt) >= 4 {
                typing[peer] = true
                activeAt = Date()
            }
        } else {
            if let previous = typingPeer { typing[previous] = false }
            typingPeer = active ? peer : nil
            if active {
                typing[peer] = true
                activeAt = Date()
            }
        }
        idle?.cancel()
        if active {
            idle = Task { [weak self] in
                do {
                    try await Task.sleep(for: .milliseconds(2500))
                    self?.composer(peer, active: false)
                } catch {}
            }
        }
        if sender == nil && !typing.isEmpty {
            sender = Task { [weak self] in
                guard let self else { return }
                defer { sender = nil }
                while !Task.isCancelled, !paused, !isBackgrounded(), let (peer, value) = typing.first {
                    typing.removeValue(forKey: peer)
                    if eligible(peer) { try? await sendTyping(peer, value) }
                }
            }
        }
    }
    func visible(_ peer: UUID, incoming: [UUID], outgoing: [UUID]) {
        let ids = Array(incoming.prefix(64)), candidates = Array(outgoing.prefix(64))
        guard !closed, !paused, !isBackgrounded(),
            !(currentPeer == peer && seen == ids && checking == candidates)
        else { return }
        if currentPeer != peer {
            remote.values.forEach { $0.cancel() }
            remote.removeAll()
            notedPeer = nil
            notedSeen.removeAll()
            pendingNoteIDs.removeAll()
            noteGeneration &+= 1
            noteTask?.cancel()
            noteTask = nil
        }
        currentPeer = peer
        seen = ids
        checking = candidates
        guard eligible(peer), !ids.isEmpty || !candidates.isEmpty else { return }
        let newIDs = ids.filter { !(notedPeer == peer && notedSeen.contains($0)) }
        if newIDs.isEmpty {
            if !candidates.isEmpty { wake() }
            return
        }
        pendingNoteIDs.formUnion(newIDs)
        drainPendingNotesIfNeeded()
    }
    private func drainPendingNotesIfNeeded() {
        guard !closed, !paused, !isBackgrounded(), noteTask == nil,
            let peer = currentPeer, eligible(peer), !pendingNoteIDs.isEmpty
        else { return }
        let gen = noteGeneration
        noteTask = Task { [weak self] in
            guard let self else { return }
            defer {
                if self.noteGeneration == gen {
                    self.noteTask = nil
                }
            }
            var notedAny = false
            while !closed, !paused, !isBackgrounded(), !Task.isCancelled,
                noteGeneration == gen, currentPeer == peer
            {
                let remaining = pendingNoteIDs.subtracting(notedPeer == peer ? notedSeen : [])
                if remaining.isEmpty {
                    pendingNoteIDs.removeAll()
                    break
                }
                let batch = Array(remaining)
                do {
                    try await ledger.note(batch, peer: peer)
                    guard !closed, !Task.isCancelled, noteGeneration == gen, currentPeer == peer else { return }
                    if notedPeer != peer {
                        notedPeer = peer
                        notedSeen.removeAll()
                    }
                    notedSeen.formUnion(batch)
                    pendingNoteIDs.subtract(batch)
                    notedAny = true
                } catch {
                    return
                }
            }
            if notedAny || !checking.isEmpty {
                guard !closed, !Task.isCancelled, noteGeneration == gen, currentPeer == peer else { return }
                wake()
            }
        }
    }
    func outgoingAccepted(_ id: UUID, peer: UUID) {
        if peer == currentPeer && checking.contains(id) { wake() }
    }
    func pauseForBackground() {
        guard !paused else { return }
        paused = true
        if worker != nil || noteTask != nil {
            dirty = true
        }
        workerGeneration &+= 1
        worker?.cancel()
        worker = nil
        noteGeneration &+= 1
        noteTask?.cancel()
        noteTask = nil
        idle?.cancel()
        idle = nil
        sender?.cancel()
        sender = nil
        remote.values.forEach { $0.cancel() }
        remote.removeAll()
        typing.removeAll()
        typingPeer = nil
    }
    func resumeFromBackground() {
        guard !closed, paused else { return }
        paused = false
        guard !isBackgrounded() else { return }
        drainPendingNotesIfNeeded()
        if dirty {
            wake()
        }
    }
    func wake() {
        guard !closed else { return }
        dirty = true
        guard !paused, !isBackgrounded(), worker == nil else { return }
        let gen = workerGeneration
        worker = Task { [weak self] in
            guard let self else { return }
            defer {
                if self.workerGeneration == gen {
                    self.worker = nil
                }
            }
            while dirty && !paused && !closed && !isBackgrounded() && !Task.isCancelled {
                do {
                    try await Task.sleep(for: .milliseconds(175))
                    guard !paused, !closed, !isBackgrounded(), !Task.isCancelled else {
                        if !closed { dirty = true }
                        return
                    }
                    dirty = false
                    try await flush()
                } catch is CancellationError {
                    if !closed { dirty = true }
                    return
                } catch {
                    if Task.isCancelled || paused || closed || isBackgrounded() {
                        if !closed { dirty = true }
                        return
                    }
                }
            }
        }
    }
    private func flush() async throws {
        guard !paused, !closed, !isBackgrounded() else {
            if !closed { dirty = true }
            return
        }
        try Task.checkCancellation()
        let peer = currentPeer
        var check: [UUID] = []
        if let peer, eligible(peer) { check = try await ledger.checking(checking, peer: peer) }
        try Task.checkCancellation()
        guard !paused, !closed, !isBackgrounded() else {
            if !closed { dirty = true }
            return
        }
        var before: String?
        repeat {
            try Task.checkCancellation()
            guard !paused, !closed, !isBackgrounded() else {
                if !closed { dirty = true }
                return
            }
            let page = try await ledger.pending(before: before)
            var groups = page.groups
            if let peer, !check.isEmpty, groups[peer] == nil { groups[peer] = [] }
            for (recipient, pending) in groups where eligible(recipient) {
                var remainingSeen = pending
                var queries = recipient == peer ? check : []
                while eligible(recipient) {
                    try Task.checkCancellation()
                    guard !paused, !closed, !isBackgrounded() else {
                        if !closed { dirty = true }
                        return
                    }
                    let reply = try await receipts(recipient, remainingSeen, queries)
                    try Task.checkCancellation()
                    guard !paused, !closed, !isBackgrounded() else {
                        if !closed { dirty = true }
                        return
                    }
                    if try await ledger.apply(reply, for: recipient, seen: remainingSeen, check: queries) {
                        guard !paused, !closed, !isBackgrounded(), !Task.isCancelled else { return }
                        changed()
                    }
                    let acked = Set(reply.acknowledged)
                    let nextRemaining = remainingSeen.filter { !acked.contains($0) }
                    // Continue only on strict forward progress so partial caches drain without spinning.
                    guard !acked.isEmpty, !nextRemaining.isEmpty, nextRemaining.count < remainingSeen.count else {
                        break
                    }
                    remainingSeen = nextRemaining
                    queries = []
                }
            }
            check = []
            before = page.next
        } while before != nil
    }
    func close() {
        closed = true
        paused = true
        workerGeneration &+= 1
        noteGeneration &+= 1
        notedPeer = nil
        notedSeen.removeAll()
        pendingNoteIDs.removeAll()
        noteTask?.cancel()
        noteTask = nil
        idle?.cancel()
        idle = nil
        sender?.cancel()
        sender = nil
        worker?.cancel()
        worker = nil
        remote.values.forEach { $0.cancel() }
        remote.removeAll()
    }
}
