import Foundation
import Observation

/// This file belongs only to the full application. The account binding is
/// persisted before a claim goes onto the network and survives process death.
@MainActor @Observable final class InvitationInbox {
    private(set) var pending: InvitationContinuation?
    var notice: String?
    private let folder: URL
    private var file: URL { folder.appendingPathComponent("pending.json") }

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
        try FileManager.default.createDirectory(
            at: folder, withIntermediateDirectories: true,
            attributes: [.protectionKey: FileProtectionType.complete])
        var url = folder
        var attributes = URLResourceValues()
        attributes.isExcludedFromBackup = true
        try url.setResourceValues(attributes)
        try JSONEncoder().encode(incoming).write(to: file, options: [.atomic, .completeFileProtection])
        pending = incoming
        notice = nil
    }

    func receive(_ token: String, owner: String?) throws {
        try save(.init(id: UUID(), token: token, owner: owner))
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

    func claimFailed(_ error: Error, id: UUID) {
        guard pending?.id == id else { return }
        if let failure = error as? ServiceFailure,
            (failure.status == 404 && failure.code == "invite_unavailable")
                || ["own_username", "contact_blocked"].contains(failure.code)
        {
            cancel()
            if pending == nil { notice = String(localized: "This invitation is unavailable.") }
        } else {
            notice = String(localized: "Couldn’t open your invitation yet. Your link is saved.")
        }
    }

    func cancel() {
        guard let invite = pending else { return }
        do { try discard(invite) } catch { notice = String(localized: "Unlock your device and try again.") }
    }
}
