import Foundation
import VipiCore

/// Immutable snapshot of partitioned, sorted, and filtered Home inbox lists for one render pass.
struct HomeInboxSnapshot {
    let requests: [ChatThread]
    let allInbox: [InboxConversation]
    let baseInbox: [InboxConversation]
    let archivedCount: Int
    let searching: Bool
    let hasNoAccount: Bool
    let conversations: [InboxConversation]
    let visibleIDs: [HomeDestination]
}

/// Memoization key capturing all state inputs that affect `HomeView`'s partitioned/filtered inbox.
struct HomeInboxProjectionKey: Equatable {
    struct ThreadStamp: Equatable {
        let peer: UUID
        let latestID: UUID?
        let latestCreatedAt: Int64?
        let latestServerAcceptedAtMs: Int64?
        let latestState: String?
        let unread: Int
    }

    struct ContactStamp: Equatable {
        let displayName: String
        let isGuestPeer: Bool
    }

    struct GroupSummaryStamp: Equatable {
        let latestID: UUID?
        let latestTimestamp: Int64?
        let latestLine: String?
        let unread: Int
    }

    let chatIdentity: ObjectIdentifier?
    let chatRevision: Int
    let isGuestAccount: Bool
    let threadStamps: [ThreadStamp]
    let blockedPeers: Set<UUID>
    let acceptedPeers: Set<UUID>
    let pendingRequestPeers: Set<UUID>
    let directListPrefs: [UUID: ChatListPrefs]
    let contactStamps: [UUID: ContactStamp]
    let groupIdentity: ObjectIdentifier?
    let groupRevision: Int
    let groupCount: Int
    let groupSummaryStamps: [UUID: GroupSummaryStamp]
    let filter: HomeInboxFilter
    let searchQuery: String
    let searchMatched: Set<HomeDestination>?
}

/// Single-entry `@MainActor` memoization cache avoiding redundant `partitionedThreads()` /
/// `buildInbox()` / `splitAndSort()` / `filteredInbox()` passes when unrelated `HomeView` `@State`
/// changes trigger a SwiftUI `body` evaluation.
@MainActor final class HomeInboxProjectionCache {
    private var lastKey: HomeInboxProjectionKey?
    private var lastSnapshot: HomeInboxSnapshot?
    private(set) var buildCountForTesting = 0

    func resolve(
        key: HomeInboxProjectionKey,
        builder: () -> HomeInboxSnapshot
    ) -> HomeInboxSnapshot {
        if let lastKey, let lastSnapshot, lastKey == key {
            return lastSnapshot
        }
        let fresh = builder()
        buildCountForTesting += 1
        lastKey = key
        lastSnapshot = fresh
        return fresh
    }
}
