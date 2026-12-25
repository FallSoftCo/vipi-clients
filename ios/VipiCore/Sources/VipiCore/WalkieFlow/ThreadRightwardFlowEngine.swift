import Foundation

/// Ordered horizontal panes inside any Floor `0` conversation thread (`0 -> +1 -> +2`).
public enum ThreadFlowPane: String, CaseIterable, Equatable, Hashable, Sendable {
    case chat = "chat"
    case plansAndPlay = "plans_and_play"
    case mediaRadioCapsules = "media_radio_capsules"

    public var index: Int {
        switch self {
        case .chat: return 0
        case .plansAndPlay: return 1
        case .mediaRadioCapsules: return 2
        }
    }

    public var pillTitle: String {
        switch self {
        case .chat: return "Chat"
        case .plansAndPlay: return "Plans"
        case .mediaRadioCapsules: return "Media"
        }
    }

    public func nextPaneOrNil() -> ThreadFlowPane? {
        switch self {
        case .chat: return .plansAndPlay
        case .plansAndPlay: return .mediaRadioCapsules
        case .mediaRadioCapsules: return nil
        }
    }

    public func previousPaneOrNil() -> ThreadFlowPane? {
        switch self {
        case .chat: return nil
        case .plansAndPlay: return .chat
        case .mediaRadioCapsules: return .plansAndPlay
        }
    }
}

public enum ThreadGestureOrigin: String, CaseIterable, Equatable, Hashable, Sendable {
    case paneCanvas = "pane_canvas"
    case leadingEdge = "leading_edge"
    case messageBubble = "message_bubble"
    case interactiveChild = "interactive_child"
}

public enum ThreadGestureOutcomeKind: String, CaseIterable, Equatable, Hashable, Sendable {
    case systemBackPopToChatList = "system_back_pop_to_chat_list"
    case stepPaneForward = "step_pane_forward"
    case stepPaneBackward = "step_pane_backward"
    case paneDragInsufficient = "pane_drag_insufficient"
    case atLeadingBoundary = "at_leading_boundary"
    case atTrailingBoundary = "at_trailing_boundary"
    case bubbleReplyTracking = "bubble_reply_tracking"
    case bubbleReplyArmed = "bubble_reply_armed"
    case bubbleDetentGuarded = "bubble_detent_guarded"
    case verticalScrollPassthrough = "vertical_scroll_passthrough"
    case childConsumed = "child_consumed"
}

public struct ThreadGestureInput: Equatable, Hashable, Sendable {
    public let activePane: ThreadFlowPane
    public let isRtl: Bool
    public let gestureOrigin: ThreadGestureOrigin
    public let touchStartXFraction: Double
    public let rawDxDp: Int
    public let rawDyDp: Int
    public let velocityXDpPerSec: Int
    public let currentlyReplyArmed: Bool
    public let reduceMotion: Bool

    public init(
        activePane: ThreadFlowPane,
        isRtl: Bool = false,
        gestureOrigin: ThreadGestureOrigin = .paneCanvas,
        touchStartXFraction: Double = 0.5,
        rawDxDp: Int,
        rawDyDp: Int = 0,
        velocityXDpPerSec: Int = 0,
        currentlyReplyArmed: Bool = false,
        reduceMotion: Bool = false
    ) {
        self.activePane = activePane
        self.isRtl = isRtl
        self.gestureOrigin = gestureOrigin
        self.touchStartXFraction = touchStartXFraction
        self.rawDxDp = rawDxDp
        self.rawDyDp = rawDyDp
        self.velocityXDpPerSec = velocityXDpPerSec
        self.currentlyReplyArmed = currentlyReplyArmed
        self.reduceMotion = reduceMotion
    }
}

public struct ThreadGestureResolution: Equatable, Hashable, Sendable {
    public let outcome: ThreadGestureOutcomeKind
    public let targetPane: ThreadFlowPane
    public let allowsSystemBackPop: Bool
    public let triggersBubbleReply: Bool
    public let bubbleReplyOffsetDp: Int
    public let transitionDurationMs: Int
    public let emitsHapticTick: Bool

    public init(
        outcome: ThreadGestureOutcomeKind,
        targetPane: ThreadFlowPane,
        allowsSystemBackPop: Bool,
        triggersBubbleReply: Bool = false,
        bubbleReplyOffsetDp: Int = 0,
        transitionDurationMs: Int,
        emitsHapticTick: Bool = false
    ) {
        self.outcome = outcome
        self.targetPane = targetPane
        self.allowsSystemBackPop = allowsSystemBackPop
        self.triggersBubbleReply = triggersBubbleReply
        self.bubbleReplyOffsetDp = bubbleReplyOffsetDp
        self.transitionDurationMs = transitionDurationMs
        self.emitsHapticTick = emitsHapticTick
    }
}

public struct HeaderPeekPill: Equatable, Hashable, Sendable {
    public let pane: ThreadFlowPane
    public let index: Int
    public let id: String
    public let title: String
    public let isActive: Bool

    public init(pane: ThreadFlowPane, index: Int, id: String, title: String, isActive: Bool) {
        self.pane = pane
        self.index = index
        self.id = id
        self.title = title
        self.isActive = isActive
    }
}

public struct ThreadFlowTransition: Equatable, Hashable, Sendable {
    public let fromPane: ThreadFlowPane
    public let targetPane: ThreadFlowPane
    public let transitionDurationMs: Int
    public let emitsHapticTick: Bool

    public init(
        fromPane: ThreadFlowPane,
        targetPane: ThreadFlowPane,
        transitionDurationMs: Int,
        emitsHapticTick: Bool
    ) {
        self.fromPane = fromPane
        self.targetPane = targetPane
        self.transitionDurationMs = transitionDurationMs
        self.emitsHapticTick = emitsHapticTick
    }
}

public enum PlusSheetRowKind: String, CaseIterable, Equatable, Hashable, Sendable {
    case expressive = "expressive"
    case plan = "plan"
    case surprise = "surprise"

    public var rowIndex: Int {
        switch self {
        case .expressive: return 0
        case .plan: return 1
        case .surprise: return 2
        }
    }

    public var title: String {
        switch self {
        case .expressive: return "Expressive"
        case .plan: return "Plan"
        case .surprise: return "Surprise"
        }
    }
}

public struct PlusSheetTileDescriptor: Equatable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let row: PlusSheetRowKind
    public let slotIndex: Int
    public let targetPane: ThreadFlowPane
    public let hasSparkleDot: Bool

    public init(
        id: String,
        title: String,
        row: PlusSheetRowKind,
        slotIndex: Int,
        targetPane: ThreadFlowPane,
        hasSparkleDot: Bool = false
    ) {
        self.id = id
        self.title = title
        self.row = row
        self.slotIndex = slotIndex
        self.targetPane = targetPane
        self.hasSparkleDot = hasSparkleDot
    }
}

public struct PlusSheetRowDescriptor: Equatable, Hashable, Sendable {
    public let kind: PlusSheetRowKind
    public let title: String
    public let tiles: [PlusSheetTileDescriptor]

    public init(kind: PlusSheetRowKind, title: String, tiles: [PlusSheetTileDescriptor]) {
        self.kind = kind
        self.title = title
        self.tiles = tiles
    }
}

public struct PlusSheetLayout: Equatable, Hashable, Sendable {
    public let isAllowed: Bool
    public let rows: [PlusSheetRowDescriptor]
    public let totalTileCount: Int
    public let activeSparkleCount: Int

    public init(
        isAllowed: Bool,
        rows: [PlusSheetRowDescriptor],
        totalTileCount: Int,
        activeSparkleCount: Int
    ) {
        self.isAllowed = isAllowed
        self.rows = rows
        self.totalTileCount = totalTileCount
        self.activeSparkleCount = activeSparkleCount
    }
}

/// Pure In-Thread Rightward Flow navigation engine (`Chat -> Plans & Play -> Media, Radio &
/// Capsules`), OS leading-edge pop-back guard, bubble swipe-to-reply detent isolator, header peek
/// pills (`Chat · Plans · Media`), and compact 3-row `+` sheet catalog (*Expressive · Plan ·
/// Surprise*).
public enum ThreadRightwardFlowEngine: Sendable {
    private static let canonicalPlusTiles: [PlusSheetTileDescriptor] = [
        PlusSheetTileDescriptor(
            id: "photo_video",
            title: "Photo & Video",
            row: .expressive,
            slotIndex: 0,
            targetPane: .chat
        ),
        PlusSheetTileDescriptor(
            id: "cutout_stickers",
            title: "Cutout Stickers",
            row: .expressive,
            slotIndex: 1,
            targetPane: .chat
        ),
        PlusSheetTileDescriptor(
            id: "layered_collage",
            title: "Collage",
            row: .expressive,
            slotIndex: 2,
            targetPane: .plansAndPlay
        ),
        PlusSheetTileDescriptor(
            id: "spoiler_veil",
            title: "Spoiler",
            row: .expressive,
            slotIndex: 3,
            targetPane: .chat
        ),
        PlusSheetTileDescriptor(
            id: "trip_planner",
            title: "Trip",
            row: .plan,
            slotIndex: 0,
            targetPane: .plansAndPlay
        ),
        PlusSheetTileDescriptor(
            id: "event_invite",
            title: "Event",
            row: .plan,
            slotIndex: 1,
            targetPane: .plansAndPlay
        ),
        PlusSheetTileDescriptor(
            id: "tab_split",
            title: "Tab Split",
            row: .plan,
            slotIndex: 2,
            targetPane: .plansAndPlay
        ),
        PlusSheetTileDescriptor(
            id: "checklist_availability",
            title: "Checklist & Time",
            row: .plan,
            slotIndex: 3,
            targetPane: .plansAndPlay
        ),
        PlusSheetTileDescriptor(
            id: "time_capsule",
            title: "Time Capsule",
            row: .surprise,
            slotIndex: 0,
            targetPane: .mediaRadioCapsules
        ),
        PlusSheetTileDescriptor(
            id: "field_note",
            title: "Field Note",
            row: .surprise,
            slotIndex: 1,
            targetPane: .mediaRadioCapsules
        ),
        PlusSheetTileDescriptor(
            id: "lucky_envelope",
            title: "Lucky Envelope",
            row: .surprise,
            slotIndex: 2,
            targetPane: .plansAndPlay
        ),
        PlusSheetTileDescriptor(
            id: "party_games",
            title: "Party Games",
            row: .surprise,
            slotIndex: 3,
            targetPane: .plansAndPlay
        )
    ]

    public static func isTouchInLeadingEdge(isRtl: Bool, touchStartXFraction: Double) -> Bool {
        guard touchStartXFraction.isFinite && touchStartXFraction >= 0.0 && touchStartXFraction <= 1.0
        else {
            return false
        }
        return isRtl
            ? touchStartXFraction >= WalkieFlowPolicy.systemBackEdgeRtlMinFraction
            : touchStartXFraction <= WalkieFlowPolicy.systemBackEdgeMaxFraction
    }

    /// OS Leading-Edge Pop-Back Guard: returns `true` ONLY when `activePane == .chat` and the touch
    /// starts inside the OS leading-edge band. From `.plansAndPlay` or `.mediaRadioCapsules`,
    /// returns `false` so leading-edge swipes step left one pane (`+2 -> +1`, `+1 -> 0`) instead of
    /// popping out to the Chat List.
    public static func shouldAllowSystemBackPop(
        activePane: ThreadFlowPane,
        isRtl: Bool,
        touchStartXFraction: Double
    ) -> Bool {
        activePane == .chat && isTouchInLeadingEdge(isRtl: isRtl, touchStartXFraction: touchStartXFraction)
    }

    public static func headerPeekPills(activePane: ThreadFlowPane) -> [HeaderPeekPill] {
        ThreadFlowPane.allCases.map { pane in
            HeaderPeekPill(
                pane: pane,
                index: pane.index,
                id: pane.rawValue,
                title: pane.pillTitle,
                isActive: pane == activePane
            )
        }
    }

    public static func jumpToPill(
        currentPane: ThreadFlowPane,
        targetPane: ThreadFlowPane,
        reduceMotion: Bool = false
    ) -> ThreadFlowTransition {
        let duration =
            reduceMotion
            ? WalkieFlowPolicy.motionReducedFadeMs
            : WalkieFlowPolicy.motionSpringMs
        return ThreadFlowTransition(
            fromPane: currentPane,
            targetPane: targetPane,
            transitionDurationMs: duration,
            emitsHapticTick: !reduceMotion && currentPane != targetPane
        )
    }

    public static func buildPlusSheetCatalog(
        isTrustedThread: Bool = true,
        unlockedTileIds: Set<String>? = nil,
        newlyUnlockedSparkleTileIds: Set<String> = []
    ) -> PlusSheetLayout {
        guard isTrustedThread else {
            return PlusSheetLayout(
                isAllowed: false,
                rows: [],
                totalTileCount: 0,
                activeSparkleCount: 0
            )
        }
        var sparklesAllocated = 0
        var filtered: [PlusSheetTileDescriptor] = []
        filtered.reserveCapacity(canonicalPlusTiles.count)
        for tile in canonicalPlusTiles {
            if let unlocked = unlockedTileIds, !unlocked.contains(tile.id) {
                continue
            }
            let getsSparkle =
                newlyUnlockedSparkleTileIds.contains(tile.id)
                && sparklesAllocated < WalkieFlowPolicy.plusSheetMaxSparkleDots
            if getsSparkle {
                sparklesAllocated += 1
            }
            filtered.append(
                PlusSheetTileDescriptor(
                    id: tile.id,
                    title: tile.title,
                    row: tile.row,
                    slotIndex: tile.slotIndex,
                    targetPane: tile.targetPane,
                    hasSparkleDot: getsSparkle
                )
            )
        }
        var rows: [PlusSheetRowDescriptor] = []
        for rowKind in PlusSheetRowKind.allCases {
            let rowTiles = Array(
                filtered
                    .filter { $0.row == rowKind }
                    .prefix(WalkieFlowPolicy.plusSheetMaxTilesPerRow)
            )
            if !rowTiles.isEmpty {
                rows.append(
                    PlusSheetRowDescriptor(kind: rowKind, title: rowKind.title, tiles: rowTiles)
                )
            }
        }
        let total = rows.reduce(0) { $0 + $1.tiles.count }
        return PlusSheetLayout(
            isAllowed: true,
            rows: rows,
            totalTileCount: total,
            activeSparkleCount: sparklesAllocated
        )
    }

    public static func evaluateHorizontalGesture(
        input: ThreadGestureInput
    ) -> ThreadGestureResolution {
        let duration =
            input.reduceMotion
            ? WalkieFlowPolicy.motionReducedFadeMs
            : WalkieFlowPolicy.motionSpringMs

        if input.gestureOrigin == .interactiveChild {
            return ThreadGestureResolution(
                outcome: .childConsumed,
                targetPane: input.activePane,
                allowsSystemBackPop: false,
                transitionDurationMs: duration
            )
        }

        let sign = ChatRowSwipeEngine.directionSign(isRtl: input.isRtl)
        let logicalDx = input.rawDxDp * sign
        let logicalVx = input.velocityXDpPerSec * sign
        let inLeadingEdge =
            input.gestureOrigin == .leadingEdge
            || isTouchInLeadingEdge(
                isRtl: input.isRtl,
                touchStartXFraction: input.touchStartXFraction
            )

        if input.activePane == .chat && inLeadingEdge && logicalDx >= 0 {
            return ThreadGestureResolution(
                outcome: .systemBackPopToChatList,
                targetPane: .chat,
                allowsSystemBackPop: true,
                transitionDurationMs: duration
            )
        }

        if input.activePane == .chat && input.gestureOrigin == .messageBubble {
            return evaluateBubbleGesture(input: input, logicalDx: logicalDx, duration: duration)
        }

        let absDx = abs(input.rawDxDp)
        let absDy = abs(input.rawDyDp)
        let horizontalDominates =
            absDx >= WalkieFlowPolicy.touchSlopDp
            && Int64(absDx) * 10_000 >= Int64(absDy) * Int64(WalkieFlowPolicy.horizontalDominanceRatioBp)
        if !horizontalDominates {
            return ThreadGestureResolution(
                outcome: .verticalScrollPassthrough,
                targetPane: input.activePane,
                allowsSystemBackPop: false,
                transitionDurationMs: duration
            )
        }

        if logicalDx < 0 {
            return evaluateForwardStep(
                input: input,
                forwardPullDp: -logicalDx,
                forwardVelDpPerSec: -logicalVx,
                duration: duration
            )
        }
        return evaluateBackwardStep(
            input: input,
            backwardPullDp: logicalDx,
            backwardVelDpPerSec: logicalVx,
            duration: duration
        )
    }

    private static func evaluateBubbleGesture(
        input: ThreadGestureInput,
        logicalDx: Int,
        duration: Int
    ) -> ThreadGestureResolution {
        let absDy = abs(input.rawDyDp)
        if logicalDx > 0 {
            let bubbleDominates =
                Int64(logicalDx) * 10_000
                > Int64(absDy) * Int64(WalkieFlowPolicy.bubbleHorizontalDominanceRatioBp)
            if !bubbleDominates && !input.currentlyReplyArmed {
                return ThreadGestureResolution(
                    outcome: .verticalScrollPassthrough,
                    targetPane: .chat,
                    allowsSystemBackPop: false,
                    transitionDurationMs: duration
                )
            }
            let damped = dampedBubbleOffsetDp(positiveLogicalDxDp: logicalDx)
            let armed =
                logicalDx >= WalkieFlowPolicy.bubbleReplyArmDp
                || (input.currentlyReplyArmed && logicalDx >= WalkieFlowPolicy.bubbleReplyDisarmDp)
            let didJustArm = armed && !input.currentlyReplyArmed && !input.reduceMotion
            return ThreadGestureResolution(
                outcome: armed ? .bubbleReplyArmed : .bubbleReplyTracking,
                targetPane: .chat,
                allowsSystemBackPop: false,
                triggersBubbleReply: armed,
                bubbleReplyOffsetDp: damped,
                transitionDurationMs: duration,
                emitsHapticTick: didJustArm
            )
        }

        let forwardPullDp = -logicalDx
        let horizontalDominates =
            forwardPullDp >= WalkieFlowPolicy.touchSlopDp
            && Int64(forwardPullDp) * 10_000
                >= Int64(absDy) * Int64(WalkieFlowPolicy.horizontalDominanceRatioBp)
        if !horizontalDominates && forwardPullDp < WalkieFlowPolicy.touchSlopDp {
            return ThreadGestureResolution(
                outcome: .bubbleDetentGuarded,
                targetPane: .chat,
                allowsSystemBackPop: false,
                transitionDurationMs: duration
            )
        }
        if !horizontalDominates {
            return ThreadGestureResolution(
                outcome: .verticalScrollPassthrough,
                targetPane: .chat,
                allowsSystemBackPop: false,
                transitionDurationMs: duration
            )
        }
        if forwardPullDp < WalkieFlowPolicy.bubblePaneEscapeCommitDp {
            return ThreadGestureResolution(
                outcome: .bubbleDetentGuarded,
                targetPane: .chat,
                allowsSystemBackPop: false,
                transitionDurationMs: duration
            )
        }
        return ThreadGestureResolution(
            outcome: .stepPaneForward,
            targetPane: .plansAndPlay,
            allowsSystemBackPop: false,
            transitionDurationMs: duration,
            emitsHapticTick: !input.reduceMotion
        )
    }

    public static func dampedBubbleOffsetDp(positiveLogicalDxDp: Int) -> Int {
        guard positiveLogicalDxDp > 0 else { return 0 }
        let start = WalkieFlowPolicy.bubbleReplyResistanceStartDp
        let raw: Int
        if positiveLogicalDxDp <= start {
            raw = positiveLogicalDxDp
        } else {
            raw =
                start
                + ((positiveLogicalDxDp - start) * WalkieFlowPolicy.bubbleReplyResistancePercent)
                / 100
        }
        return min(WalkieFlowPolicy.bubbleReplyMaxDp, raw)
    }

    private static func evaluateForwardStep(
        input: ThreadGestureInput,
        forwardPullDp: Int,
        forwardVelDpPerSec: Int,
        duration: Int
    ) -> ThreadGestureResolution {
        let commits =
            forwardPullDp >= WalkieFlowPolicy.paneSwipeCommitDp
            || (forwardPullDp >= WalkieFlowPolicy.paneFlingMinDragDp
                && forwardVelDpPerSec >= WalkieFlowPolicy.paneFlingVelocityDpPerSec)
        if !commits {
            return ThreadGestureResolution(
                outcome: .paneDragInsufficient,
                targetPane: input.activePane,
                allowsSystemBackPop: false,
                transitionDurationMs: duration
            )
        }
        if let next = input.activePane.nextPaneOrNil() {
            return ThreadGestureResolution(
                outcome: .stepPaneForward,
                targetPane: next,
                allowsSystemBackPop: false,
                transitionDurationMs: duration,
                emitsHapticTick: !input.reduceMotion
            )
        }
        return ThreadGestureResolution(
            outcome: .atTrailingBoundary,
            targetPane: input.activePane,
            allowsSystemBackPop: false,
            transitionDurationMs: duration
        )
    }

    private static func evaluateBackwardStep(
        input: ThreadGestureInput,
        backwardPullDp: Int,
        backwardVelDpPerSec: Int,
        duration: Int
    ) -> ThreadGestureResolution {
        let commits =
            backwardPullDp >= WalkieFlowPolicy.paneSwipeCommitDp
            || (backwardPullDp >= WalkieFlowPolicy.paneFlingMinDragDp
                && backwardVelDpPerSec >= WalkieFlowPolicy.paneFlingVelocityDpPerSec)
        if !commits {
            return ThreadGestureResolution(
                outcome: .paneDragInsufficient,
                targetPane: input.activePane,
                allowsSystemBackPop: false,
                transitionDurationMs: duration
            )
        }
        if let prev = input.activePane.previousPaneOrNil() {
            return ThreadGestureResolution(
                outcome: .stepPaneBackward,
                targetPane: prev,
                allowsSystemBackPop: false,
                transitionDurationMs: duration,
                emitsHapticTick: !input.reduceMotion
            )
        }
        return ThreadGestureResolution(
            outcome: .atLeadingBoundary,
            targetPane: .chat,
            allowsSystemBackPop: false,
            transitionDurationMs: duration
        )
    }
}
