import Foundation
import VipiCore

enum HomeDestination: Hashable { case friend(UUID), group(UUID), archived, myPhone }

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
        case .friend(let thread): thread.latest.map { $0.serverAcceptedAtMs ?? $0.createdAt }
        case .group(_, let summary): summary?.latest?.timestamp
        }
    }

    var sortStorageKey: String {
        switch self {
        case .friend(let thread): ConversationRef.direct(thread.peer).storageKey
        case .group(let group, _): ConversationRef.group(group.id).storageKey
        }
    }

    var isGroup: Bool {
        if case .group = self { return true }
        return false
    }

    var realUnreadCount: Int {
        switch self {
        case .friend(let thread): max(0, thread.unread)
        case .group(_, let summary): max(0, summary?.unread ?? 0)
        }
    }

    @MainActor
    func listPrefs(chat: ChatSession) -> ChatListPrefs {
        switch self {
        case .friend(let thread): chat.chatListPrefs(for: thread.peer)
        case .group(let group, _): chat.groupListPrefs(for: group.id)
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

/// Tracks the latest async inbox search generation so fast typing never displays
/// stale results from an earlier cancelled query.
@MainActor @Observable final class HomeInboxSearchState {
    private(set) var matched: Set<HomeDestination>?
    @ObservationIgnored private var generation = 0

    func nextGeneration() -> Int {
        generation &+= 1
        return generation
    }

    func isCurrent(_ candidate: Int) -> Bool {
        candidate == generation
    }

    func apply(_ matches: Set<HomeDestination>, for candidate: Int) {
        guard candidate == generation else { return }
        matched = matches
    }

    func clear(for candidate: Int) {
        guard candidate == generation else { return }
        matched = nil
    }
}

/// Bilingual local encrypted inbox search matching across contact/group metadata,
/// original message bodies, and local cached immersion/link-title translations in `MessageVault`.
enum HomeInboxSearch {
    /// Pure in-memory matcher safe for `View.body`: performs zero `MessageVault` reads or writes.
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
                let owner = chat.closed ? nil : chat.translationOwners[chat.pair(for: ref)]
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
                    if let link = latest.features?.link_preview {
                        let linkKey = owner.identity(messageID: latest.id.uuidString, text: link.title)
                        if let linkValue = owner.linkTitles[linkKey] {
                            fields += [linkValue.practiceText, linkValue.meaningText, linkValue.practiceReading]
                        }
                    }
                }
                if BilingualSearchMatcher.matchesAcrossFields(query: query, fields: fields) {
                    matched.insert(conversation.id)
                }
            case .group(let group, let summary):
                var fields: [String?] = [group.title, summary?.latest?.line]
                fields += group.members.map(\.display_name)
                if let owner = chat.closed ? nil : chat.translationOwners[chat.pair(for: .group(group.id))], let groups
                {
                    for message in groups.cachedRecentMessages(group.id, limit: 25) {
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
    static func matchingDestinationsAsync(
        query: String,
        conversations: [InboxConversation],
        chat: ChatSession,
        groups: GroupsSession?
    ) async -> Set<HomeDestination> {
        let tokens = BilingualSearchMatcher.tokens(in: query)
        guard !tokens.isEmpty else { return Set(conversations.map(\.id)) }
        let initialMatched = quickMatchingDestinations(
            query: query,
            conversations: conversations,
            chat: chat,
            groups: groups
        )
        guard !chat.closed, let vault = chat.vault else { return initialMatched }

        let residentByMessage = collectResidentTranslations(chat: chat)
        let history = chat.history
        let groupStore = groups?.store
        let groupsClosed = groups?.closedState
        let unmatchedFriends = conversations.compactMap { conversation -> (HomeDestination, UUID)? in
            guard case .friend(let thread) = conversation, !initialMatched.contains(conversation.id) else { return nil }
            return (conversation.id, thread.peer)
        }
        let unmatchedGroups = conversations.compactMap { conversation -> (HomeDestination, UUID)? in
            guard case .group(let group, _) = conversation, !initialMatched.contains(conversation.id) else {
                return nil
            }
            return (conversation.id, group.id)
        }
        if unmatchedFriends.isEmpty && unmatchedGroups.isEmpty {
            return initialMatched
        }

        let runner = chat.vaultWork
        let generation = runner.currentGeneration
        let loaded = try? await runner.run(expectedGeneration: generation) { () -> Set<HomeDestination> in
            var matched = initialMatched
            let isStillValid: @Sendable () -> Bool = {
                !Task.isCancelled && !runner.isClosed && runner.currentGeneration == generation
                    && (groupsClosed?.withLock { $0 } != true)
            }
            if let history {
                for (destination, peer) in unmatchedFriends {
                    guard isStillValid() else { return matched }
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
                    guard isStillValid() else { return matched }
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
        guard !Task.isCancelled, !chat.closed, runner.currentGeneration == generation else {
            return initialMatched
        }
        let resolved = loaded ?? initialMatched
        if groupsClosed?.withLock({ $0 }) == true {
            return resolved.filter {
                if case .group = $0 { return false }
                return true
            }
        }
        return resolved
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

        let residentByMessage = collectResidentTranslations(chat: chat)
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

    @MainActor
    private static func collectResidentTranslations(chat: ChatSession) -> [String: [String]] {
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
        return residentByMessage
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
            if Task.isCancelled { return false }
            guard let page = try? history.messages(peer: peer, before: before, limit: 50), !page.isEmpty else {
                break
            }
            let hit: Bool =
                (try? vault.readTransaction {
                    for item in page {
                        let idKey = item.id.uuidString
                        let resident = residentByMessage[idKey.lowercased()] ?? []
                        if ConversationSearch.matchMessageInTransaction(
                            vault,
                            query: query,
                            messageID: idKey,
                            text: item.text,
                            attachments: item.attachments,
                            linkPreview: item.features?.link_preview,
                            residentTranslations: resident
                        ) != nil {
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
        let backfillDone =
            (try? vault.readTransaction {
                try GroupsStore.isHistoryBackfillDoneInTransaction(vault, group: groupID)
            }) == true
        if backfillDone {
            var before: String? = nil
            var scannedPages = 0
            while scannedPages < 4 {
                if Task.isCancelled { return false }
                guard let page = try? store.historyPageWithCursor(group: groupID, before: before, limit: 50),
                    !page.messages.isEmpty
                else { break }
                let hit: Bool =
                    (try? vault.readTransaction {
                        for message in page.messages where message.delivery != .withheld {
                            let renderID = message.renderID
                            let resident = residentByMessage[renderID.lowercased()] ?? []
                            if ConversationSearch.matchMessageInTransaction(
                                vault,
                                query: query,
                                messageID: renderID,
                                text: message.text,
                                attachments: [],
                                linkPreview: message.features?.link_preview,
                                residentTranslations: resident
                            ) != nil {
                                return true
                            }
                        }
                        return false
                    }) ?? false
                if hit { return true }
                scannedPages += 1
                guard let next = page.nextCursor else { break }
                before = next
            }
            return false
        }
        guard let messages = try? store.messages(groupID), !messages.isEmpty else { return false }
        let recent = Array(messages.suffix(200))
        return
            (try? vault.readTransaction {
                for message in recent where !message.isNonTimelineEvent && message.delivery != .withheld {
                    let renderID = message.renderID
                    let resident = residentByMessage[renderID.lowercased()] ?? []
                    if ConversationSearch.matchMessageInTransaction(
                        vault,
                        query: query,
                        messageID: renderID,
                        text: message.text,
                        attachments: [],
                        linkPreview: message.features?.link_preview,
                        residentTranslations: resident
                    ) != nil {
                        return true
                    }
                }
                return false
            }) ?? false
    }
}
