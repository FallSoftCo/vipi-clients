import Foundation
import VipiCore

enum HomeDestination: Hashable { case friend(UUID), group(UUID) }

enum InboxConversation: Identifiable {
    case friend(ChatThread)
    case group(GroupSnapshot, GroupInboxSummary?)

    var id: HomeDestination {
        switch self {
        case .friend(let thread): .friend(thread.id)
        case .group(let group, _): .group(group.id)
        }
    }

    var entityID: UUID {
        switch self {
        case .friend(let thread): thread.peer
        case .group(let group, _): group.id
        }
    }

    var accessibilityID: String {
        switch self {
        case .friend(let thread): "chat-thread-" + thread.id.uuidString.lowercased()
        case .group(let group, _): "group-thread-" + group.id.uuidString.lowercased()
        }
    }

    var timestamp: Int64? {
        switch self {
        case .friend(let thread): thread.latest?.createdAt
        case .group(_, let summary): summary?.latest?.timestamp
        }
    }

    static func order(_ lhs: Self, _ rhs: Self) -> Bool {
        if lhs.timestamp != rhs.timestamp { return (lhs.timestamp ?? .min) > (rhs.timestamp ?? .min) }
        switch (lhs, rhs) {
        case (.group(let a, _), .group(let b, _)):
            if a.title != b.title { return a.title.localizedStandardCompare(b.title) == .orderedAscending }
            return a.id.uuidString < b.id.uuidString
        case (.friend(let a), .friend(let b)): return a.peer.uuidString < b.peer.uuidString
        case (.friend, .group): return true
        case (.group, .friend): return false
        }
    }
}

/// Bilingual local encrypted inbox search matching across contact/group metadata,
/// original message bodies, and local cached immersion/link-title translations in `MessageVault`.
enum HomeInboxSearch {
    @MainActor
    static func quickMatchingDestinations(
        query: String,
        conversations: [InboxConversation],
        chat: ChatSession,
        groups: GroupsSession?
    ) -> Set<HomeDestination> {
        let tokens = BilingualSearchMatcher.tokens(in: query)
        guard !tokens.isEmpty else { return Set(conversations.map(\.id)) }
        var matched = Set<HomeDestination>()
        for conversation in conversations {
            switch conversation {
            case .friend(let thread):
                let ref = ConversationRef.direct(thread.peer)
                let owner = chat.translationFor(ref)
                var fields: [String?] = [
                    chat.name(thread.peer),
                    chat.contacts[thread.peer]?.username,
                    thread.latest?.text,
                    thread.latest?.features?.link_preview?.title
                ]
                if let latest = thread.latest, let owner {
                    let key = owner.identity(messageID: latest.id.uuidString, text: latest.text)
                    if let value = owner.translation(for: key) {
                        fields += [value.practiceText, value.meaningText, value.practiceReading]
                    }
                    if let link = latest.features?.link_preview,
                        let linkValue = owner.cachedLinkTitle(messageID: latest.id.uuidString, title: link.title)
                    {
                        fields += [linkValue.practiceText, linkValue.meaningText, linkValue.practiceReading]
                    }
                }
                if BilingualSearchMatcher.matchesAcrossFields(query: query, fields: fields) {
                    matched.insert(conversation.id)
                }
            case .group(let group, let summary):
                var fields: [String?] = [group.title, summary?.latest?.line]
                fields += group.members.map(\.display_name)
                if let owner = chat.translationFor(.group(group.id)), let groups {
                    for message in groups.messages(group.id).suffix(25) {
                        fields.append(message.text)
                        fields.append(message.features?.link_preview?.title)
                        let key = owner.identity(messageID: message.renderID, text: message.text)
                        if let value = owner.translation(for: key) {
                            fields += [value.practiceText, value.meaningText, value.practiceReading]
                        }
                    }
                }
                if BilingualSearchMatcher.matchesAcrossFields(query: query, fields: fields) {
                    matched.insert(conversation.id)
                }
            }
        }
        return matched
    }

    @MainActor
    static func matchingDestinations(
        query: String,
        conversations: [InboxConversation],
        chat: ChatSession,
        groups: GroupsSession?
    ) -> Set<HomeDestination> {
        let tokens = BilingualSearchMatcher.tokens(in: query)
        guard !tokens.isEmpty else { return Set(conversations.map(\.id)) }
        var matched = quickMatchingDestinations(
            query: query,
            conversations: conversations,
            chat: chat,
            groups: groups
        )
        guard let vault = chat.vault else { return matched }

        // Gather memory-cached translations across all resident owners so recently viewed
        // messages match without extra decoding when available.
        var residentByMessage: [String: [String]] = [:]
        for owner in chat.translationOwners.values {
            for (identity, value) in owner.translations {
                residentByMessage[identity.messageID.lowercased(), default: []] += [
                    value.original, value.practiceText, value.meaningText, value.practiceReading ?? ""
                ]
            }
            for (identity, value) in owner.linkTitles {
                residentByMessage[identity.messageID.lowercased(), default: []] += [
                    value.original, value.practiceText, value.meaningText, value.practiceReading ?? ""
                ]
            }
        }

        let history = chat.history
        let groupStore = groups?.store
        let unmatchedFriends = conversations.compactMap { conversation -> (HomeDestination, UUID)? in
            guard case .friend(let thread) = conversation, !matched.contains(conversation.id) else { return nil }
            return (conversation.id, thread.peer)
        }
        let unmatchedGroups = conversations.compactMap { conversation -> (HomeDestination, UUID)? in
            guard case .group(let group, _) = conversation, !matched.contains(conversation.id) else { return nil }
            return (conversation.id, group.id)
        }

        if let history {
            for (destination, peer) in unmatchedFriends {
                if matchesDirectHistory(
                    query: query, peer: peer, history: history, vault: vault,
                    residentByMessage: residentByMessage)
                {
                    matched.insert(destination)
                }
            }
        }

        if let groupStore {
            for (destination, groupID) in unmatchedGroups {
                if matchesGroupHistory(
                    query: query, groupID: groupID, store: groupStore, vault: vault,
                    residentByMessage: residentByMessage)
                {
                    matched.insert(destination)
                }
            }
        }

        return matched
    }

    private static func matchesDirectHistory(
        query: String,
        peer: UUID,
        history: ConversationHistory,
        vault: MessageVault,
        residentByMessage: [String: [String]]
    ) -> Bool {
        var before: String? = nil
        for _ in 0..<4 {
            guard let page = try? history.messages(peer: peer, before: before, limit: 50), !page.isEmpty else {
                break
            }
            let hit: Bool =
                (try? vault.transaction {
                    for item in page {
                        let idKey = item.id.uuidString
                        var candidates = [item.text]
                        if let title = item.features?.link_preview?.title, !title.isEmpty {
                            candidates.append(title)
                        }
                        if let resident = residentByMessage[idKey.lowercased()] {
                            candidates += resident
                        }
                        candidates += ConversationImmersion.cachedTranslationTextsInTransaction(vault, messageID: idKey)
                        if candidates.contains(where: {
                            BilingualSearchMatcher.matches(query: query, original: $0, translated: nil)
                        }) {
                            return true
                        }
                    }
                    return false
                }) ?? false
            if hit { return true }
            guard page.count == 50 else { break }
            before = page.map(\.cursor).min()
        }
        return false
    }

    private static func matchesGroupHistory(
        query: String,
        groupID: UUID,
        store: GroupsStore,
        vault: MessageVault,
        residentByMessage: [String: [String]]
    ) -> Bool {
        guard let messages = try? store.messages(groupID), !messages.isEmpty else { return false }
        let recent = Array(messages.suffix(200))
        return
            (try? vault.transaction {
                for message in recent where message.features?.reaction == nil && message.delivery != .withheld {
                    let renderID = message.renderID
                    var candidates = [message.text]
                    if let title = message.features?.link_preview?.title, !title.isEmpty {
                        candidates.append(title)
                    }
                    if let resident = residentByMessage[renderID.lowercased()] {
                        candidates += resident
                    }
                    candidates += ConversationImmersion.cachedTranslationTextsInTransaction(vault, messageID: renderID)
                    if candidates.contains(where: {
                        BilingualSearchMatcher.matches(query: query, original: $0, translated: nil)
                    }) {
                        return true
                    }
                }
                return false
            }) ?? false
    }
}
