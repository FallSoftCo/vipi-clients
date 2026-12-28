import Foundation
import Observation
import VipiCore

struct PendingGroupInviteJoin: Identifiable {
    let id: UUID
    let invite: InvitationContinuation
    let preview: GroupInviteLinkPreview
}

struct OutgoingInvitation: Codable {
    let url: URL
    let owner_secret: String
    let expires_at: String
    var account: String?

    var expires: Date {
        let formatter = ISO8601DateFormatter()
        if let date = formatter.date(from: expires_at) { return date }
        formatter.formatOptions.insert(.withFractionalSeconds)
        return formatter.date(from: expires_at) ?? .distantPast
    }
}

/// This file belongs only to the full application. The account binding is
/// persisted before a claim goes onto the network and survives process death.
@MainActor @Observable final class InvitationInbox {
    private(set) var pending: InvitationContinuation?
    var notice: String?
    private let folder: URL
    private var file: URL { folder.appendingPathComponent("pending.json") }
    private var outgoingFile: URL { folder.appendingPathComponent("outgoing.json") }

    init(folder: URL = URL.applicationSupportDirectory.appendingPathComponent("Invitation", isDirectory: true)) {
        self.folder = folder
        do { try restore() } catch { notice = String(localized: "Unlock your device and reopen the invitation.") }
    }

    func restore() throws {
        do { pending = try JSONDecoder().decode(InvitationContinuation.self, from: Data(contentsOf: file)) } catch let
            error as CocoaError where error.code == .fileReadNoSuchFile
        { pending = nil }
    }

    private func save(_ incoming: InvitationContinuation) throws {
        try prepareFolder()
        try JSONEncoder().encode(incoming).write(to: file, options: [.atomic, .completeFileProtection])
        pending = incoming
        notice = nil
    }

    private func prepareFolder() throws {
        try FileManager.default.createDirectory(
            at: folder, withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.complete])
        var url = folder
        var attributes = URLResourceValues()
        attributes.isExcludedFromBackup = true
        try url.setResourceValues(attributes)
    }

    private func drafts() throws -> [OutgoingInvitation] {
        do {
            return try JSONDecoder().decode([OutgoingInvitation].self, from: Data(contentsOf: outgoingFile))
                .filter { $0.expires > Date() }
        } catch let error as CocoaError where error.code == .fileReadNoSuchFile {
            return []
        }
    }

    private func saveDrafts(_ drafts: [OutgoingInvitation]) throws {
        try prepareFolder()
        try JSONEncoder().encode(drafts).write(to: outgoingFile, options: [.atomic, .completeFileProtection])
    }

    func createDraftLink() async throws -> URL {
        guard try drafts().count < 4 else { throw ServiceFailure(status: 429, code: "draft_limit") }
        let draft = try await ServiceClient.draftInvitation()
        guard InvitationContinuation.token(in: draft.url) != nil, draft.expires > Date() else {
            throw ServiceFailure(status: 0, code: "invalid_response")
        }
        try saveDrafts(drafts() + [draft])
        return draft.url
    }

    func activateDrafts(using chat: ChatSession, isCurrent: () -> Bool) async throws {
        var stored = try drafts()
        for index in stored.indices where stored[index].account == nil {
            stored[index].account = chat.userID
        }
        guard stored.contains(where: { $0.account == chat.userID }), isCurrent() else { return }
        try saveDrafts(stored)
        for draft in stored where draft.account == chat.userID {
            guard isCurrent() else { return }
            do { try await chat.activateInvitation(draft) } catch let error as ServiceFailure
                where error.status == 404 && error.code == "invite_unavailable"
            {
                // Expired or already consumed by a previous activation.
            }
            guard isCurrent() else { return }
            try saveDrafts(drafts().filter { $0.url != draft.url })
        }
    }

    func receive(
        _ token: String,
        owner: String?,
        kind: InvitationContinuation.Kind = .friend,
        inviterName: String? = nil
    ) throws {
        try save(.init(id: UUID(), token: token, owner: owner, kind: kind, inviterName: inviterName))
    }

    func importClip(owner: String?) throws {
        guard var handoff = try ClipInvitationHandoff.read() else { return }
        if pending == nil {
            handoff.owner = owner
            try save(handoff)
        }
        // A new link received directly takes precedence over an older Clip.
        try ClipInvitationHandoff.consume(handoff.id)
    }

    func bind(to user: String) throws -> InvitationContinuation? {
        guard var invite = pending else { return nil }
        if let owner = invite.owner, owner != user {
            try discard(invite)
            return nil
        }
        if invite.owner == nil {
            invite.owner = user
            try save(invite)
        }
        return invite
    }

    func discard(_ invite: InvitationContinuation) throws {
        guard pending?.id == invite.id else { return }
        try FileManager.default.removeItem(at: file)
        pending = nil
        notice = nil
    }

    private static let terminalInvitationCodes: Set<String> = [
        "invite_unavailable",
        "group_invite_link_unavailable",
        "group_unavailable",
        "own_username",
        "contact_blocked",
        "invalid_group_invite_link"
    ]
    private static let groupUnavailableCodes: Set<String> = [
        "group_invite_link_unavailable",
        "group_unavailable",
        "invalid_group_invite_link"
    ]

    func claimFailed(_ error: Error, id: UUID) {
        guard pending?.id == id else { return }
        if let failure = error as? ServiceFailure,
            failure.status != 429, failure.status < 500, failure.status != 0,
            Self.terminalInvitationCodes.contains(failure.code)
        {
            let isGroupError =
                pending?.kind == .group || Self.groupUnavailableCodes.contains(failure.code)
            cancel()
            if pending == nil {
                notice =
                    isGroupError
                    ? String(localized: "This group invite link is no longer valid. Ask a group admin for a new link.")
                    : String(localized: "This invitation is unavailable.")
            }
        } else if let failure = error as? ServiceFailure,
            failure.status != 429, failure.status < 500, failure.status != 0,
            failure.code == "group_full"
        {
            cancel()
            if pending == nil {
                notice = String(
                    localized: "This group is already full (up to \(GroupsV2Policy.maxGroupMembersDefault) people).")
            }
        } else if let failure = error as? ServiceFailure, failure.code == "awaiting_inviter" {
            notice = String(localized: "Your invitation is saved. You can open the chat after your friend signs up.")
        } else if let failure = error as? ServiceFailure,
            let shared = VipiErrorCopy.message(for: failure, context: .invitation)
        {
            notice = shared
        } else {
            notice = String(localized: "Couldn’t open your invitation yet. Your link is saved.")
        }
    }

    func cancel() {
        guard let invite = pending else { return }
        do { try discard(invite) } catch { notice = String(localized: "Unlock your device and try again.") }
    }
}
