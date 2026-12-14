import Foundation

/// Origin of an in-conversation jump so the floating breadcrumb can track return semantics.
public enum JumpBackSource: String, Codable, Equatable, Hashable, Sendable {
    case quotedReply
    case mediaDrawer
    case search
    case digest
    case reminder
}

/// Ephemeral return anchor recorded when a reader jumps away from their current reading spot
/// via a quoted reply, Smart Media Drawer, Search, or Unread Digest.
public struct JumpBackAnchor: Equatable, Hashable, Sendable {
    public let returnMessageID: UUID
    public let label: String
    public let wasFollowingLatest: Bool
    public let source: JumpBackSource

    public init(
        returnMessageID: UUID,
        label: String = "Back to reading",
        wasFollowingLatest: Bool = false,
        source: JumpBackSource = .quotedReply
    ) {
        self.returnMessageID = returnMessageID
        self.label = label
        self.wasFollowingLatest = wasFollowingLatest
        self.source = source
    }
}

/// Pure ephemeral state machine managing the floating "Back to reading" breadcrumb.
/// Preserves the original reading anchor across chained jumps until the reader returns,
/// scrolls back to that spot, sends a message, or dismisses the pill.
public struct JumpBackStack: Equatable, Sendable {
    public private(set) var current: JumpBackAnchor?

    public init(current: JumpBackAnchor? = nil) {
        self.current = current
    }

    public var isVisible: Bool { current != nil }

    /// Records a return anchor when jumping from `returnMessageID` to `targetMessageID`.
    /// No-ops if already at the target message. When `preserveExisting` is true (default),
    /// chained jumps keep the original reading anchor so one tap returns all the way back.
    public mutating func recordJump(
        from returnMessageID: UUID?,
        to targetMessageID: UUID,
        wasFollowingLatest: Bool = false,
        label: String = "Back to reading",
        source: JumpBackSource = .quotedReply,
        preserveExisting: Bool = true
    ) {
        guard let returnMessageID, returnMessageID != targetMessageID else { return }
        if preserveExisting, current != nil { return }
        let trimmed = label.trimmingCharacters(in: .whitespacesAndNewlines)
        current = JumpBackAnchor(
            returnMessageID: returnMessageID,
            label: trimmed.isEmpty ? "Back to reading" : trimmed,
            wasFollowingLatest: wasFollowingLatest,
            source: source
        )
    }

    /// Consumes and clears the active return anchor when the user taps the breadcrumb pill.
    @discardableResult
    public mutating func consume() -> JumpBackAnchor? {
        defer { current = nil }
        return current
    }

    /// Dismisses the active breadcrumb without scrolling.
    public mutating func dismiss() {
        current = nil
    }

    /// Automatically retires the breadcrumb once the reader manually scrolls back to their
    /// original message (or back to latest if they jumped from the bottom of the chat).
    public mutating func clearIfReached(visibleMessageIDs: Set<UUID>, nearBottom: Bool) {
        guard let anchor = current else { return }
        if (anchor.wasFollowingLatest && nearBottom) || visibleMessageIDs.contains(anchor.returnMessageID) {
            current = nil
        }
    }
}
