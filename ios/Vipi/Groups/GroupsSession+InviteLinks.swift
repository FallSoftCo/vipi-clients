import Foundation

extension GroupsSession {
    func localInviteLinkURL(for group: GroupSnapshot) -> URL? {
        _ = revision
        guard let activeSummary = group.invite_link,
            let stored = try? GroupInviteLinkCrypto.loadStoredLink(for: group.id, in: store.vault),
            stored.id == activeSummary.id
        else { return nil }
        return InvitationContinuation.groupURL(token: stored.token)
    }

    func createOrResetInviteLink(_ group: GroupSnapshot, instantJoin: Bool = false) async -> URL? {
        await perform {
            let linkToken = try GroupInviteLinkCrypto.generateToken()
            let claim = GroupInviteLinkCrypto.claimToken(for: linkToken)
            let claimHash = GroupInviteLinkCrypto.claimTokenHashHex(for: claim)
            let titleKey = try GroupTitleCrypto.loadRecord(for: group.id, in: store.vault)?.key
            let encryptedPreview = try? GroupInviteLinkCrypto.encryptPreview(
                groupID: group.id, epoch: group.epoch, title: group.title, titleKey: titleKey, linkToken: linkToken)
            let summary = try await api.createInviteLink(
                group.id, claimTokenHash: claimHash, encryptedPreview: encryptedPreview,
                instantJoin: group.isV2 && instantJoin)
            try GroupInviteLinkCrypto.saveStoredLink(
                StoredGroupInviteLink(
                    id: summary.id, group_id: group.id, token: linkToken, expires_at: summary.expires_at),
                in: store.vault)
            var updated = group
            updated.invite_link = summary
            try put(updated)
            guard let url = InvitationContinuation.groupURL(token: linkToken) else {
                throw GroupsFailure.invalidResponse
            }
            return url
        }
    }

    @discardableResult
    func revokeInviteLink(_ group: GroupSnapshot) async -> Bool {
        await perform {
            try await api.revokeInviteLinks(group.id)
            try GroupInviteLinkCrypto.removeStoredLink(for: group.id, in: store.vault)
            var updated = group
            updated.invite_link = nil
            try put(updated)
            return true
        } ?? false
    }

    func previewGroupInviteLink(linkToken: String) async throws -> GroupInviteLinkPreview {
        let claim = GroupInviteLinkCrypto.claimToken(for: linkToken)
        var raw = try await api.previewInviteLink(claimToken: claim)
        let pkg = raw.encrypted_preview
            .flatMap { GroupInviteLinkCrypto.decryptPreview($0, linkToken: linkToken) }
            .flatMap { $0.group_id == raw.group_id ? $0 : nil }
        if let grpEnc = raw.group_encrypted_title, let key = pkg?.title_key,
            let latest = GroupTitleCrypto.decrypt(grpEnc, keyData: key)
        {
            raw.title = latest
        } else if let previewTitle = pkg?.title {
            raw.title = previewTitle
        } else if raw.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            raw.title = String(localized: "Encrypted group")
        }
        raw.titleKey = pkg?.title_key
        raw.previewEpoch = pkg?.epoch ?? 1
        return raw
    }

    func joinGroupInviteLinkOutcome(
        linkToken: String, preview: GroupInviteLinkPreview?
    ) async throws -> GroupInviteLinkJoinResult {
        guard !closed else { throw CancellationError() }
        let claim = GroupInviteLinkCrypto.claimToken(for: linkToken)
        let claimHash = GroupInviteLinkCrypto.claimTokenHashHex(for: claim)
        let scope = "join-link/" + claimHash
        let requestID = try operation(scope, body: ["claim_hash": claimHash])
        let outcome = try await api.joinInviteLinkOutcome(claimToken: claim, request: requestID)
        guard !closed else { throw CancellationError() }
        switch outcome {
        case .joined(var value):
            let wasAlreadyActive = isActive(value.id)
            var didResetForRejoin = false
            try store.vault.transaction {
                if let existing = try membership.currentInTransaction(value.id) {
                    let selfJoinedEpoch = value.members.first(where: { $0.user_id == account })?.joined_epoch ?? 0
                    let rejoined =
                        !wasAlreadyActive || !existing.contains(account)
                        || selfJoinedEpoch > existing.effectiveEpoch
                    if rejoined {
                        try GroupsMembership.resetAuthorizationForRejoinInTransaction(
                            vault: store.vault, core: crypto.messagingCore, groupID: value.id)
                        didResetForRejoin = true
                    }
                }
            }
            if didResetForRejoin {
                v2.clearBootstrapState(groupID: value.id)
                unbootstrappedCache[value.id] = true
            }
            if let key = preview?.titleKey {
                try GroupTitleCrypto.saveKey(
                    key, epoch: max(preview?.previewEpoch ?? 1, value.epoch), for: value.id, in: store.vault)
            } else if value.title.isEmpty, let previewTitle = preview?.title, !previewTitle.isEmpty {
                value.title = previewTitle
            }
            try put(value)
            try completed(scope)
            return .joined(snapshot(value.id) ?? value)
        case .pendingApproval(let pending):
            if let key = preview?.titleKey {
                try? GroupTitleCrypto.saveKey(
                    key, epoch: preview?.previewEpoch ?? 1, for: pending.group_id, in: store.vault)
            }
            try completed(scope)
            return .pendingApproval(pending)
        }
    }

    func joinGroupInviteLink(linkToken: String, preview: GroupInviteLinkPreview?) async throws -> GroupSnapshot {
        switch try await joinGroupInviteLinkOutcome(linkToken: linkToken, preview: preview) {
        case .joined(let value):
            return value
        case .pendingApproval:
            throw GroupsFailure.unapprovedMembership
        }
    }
}
