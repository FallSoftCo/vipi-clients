import Foundation

/// Horizontal step transition direction for multi-page onboarding and auth sheets.
public enum StepSlideDirection: Equatable, Sendable {
    case forward
    case backward
}

/// Logical horizontal edge used for directional slide transitions (RTL-aware in SwiftUI).
public enum StepHorizontalEdge: Equatable, Sendable {
    case leading
    case trailing
}

/// Pure specification of insertion/removal edges and opacity behavior for step slides.
public struct StepTransitionSpec: Equatable, Sendable {
    public let insertionEdge: StepHorizontalEdge?
    public let removalEdge: StepHorizontalEdge?
    public let usesOpacity: Bool

    public init(
        insertionEdge: StepHorizontalEdge?,
        removalEdge: StepHorizontalEdge?,
        usesOpacity: Bool
    ) {
        self.insertionEdge = insertionEdge
        self.removalEdge = removalEdge
        self.usesOpacity = usesOpacity
    }
}

/// Top-level application screen state used to drive root crossfades.
public enum RootScreenKind: Equatable, Sendable {
    case deletion
    case authenticated
    case guest
    case onboarding
}

/// Banner animation mode selected from visibility and Reduce Motion state.
public enum BannerTransitionKind: Equatable, Sendable {
    case enter
    case exit
    case reduced
}

/// Arms inbox row-reordering animations strictly after initial mount/population so
/// the first inbox render never jumps.
public struct InboxReorderGate: Equatable, Sendable {
    public private(set) var hasLoadedOnce: Bool = false
    public private(set) var canAnimateReorder: Bool = false

    public init() {}

    public mutating func markInitialMountSettled(hasItems: Bool) {
        guard hasItems else { return }
        hasLoadedOnce = true
        canAnimateReorder = true
    }

    /// Returns `true` only when subsequent reordering should animate.
    @discardableResult
    public mutating func handleItemsChanged(isEmpty: Bool) -> Bool {
        if !hasLoadedOnce {
            if !isEmpty {
                hasLoadedOnce = true
            }
            return false
        }
        guard canAnimateReorder else {
            canAnimateReorder = true
            return false
        }
        return true
    }

    public mutating func armAfterInitialPopulate() {
        if hasLoadedOnce {
            canAnimateReorder = true
        }
    }

    public mutating func reset() {
        hasLoadedOnce = false
        canAnimateReorder = false
    }
}

/// Pure navigation, step-slide, banner, and root-crossfade motion policy for Phase 3.
public enum NavigationMotionMath: Sendable {
    public static let primaryPressScale: Double = 0.97
    public static let badgePopScale: Double = 0.72

    public static func stepDirection(from previousIndex: Int, to nextIndex: Int) -> StepSlideDirection {
        nextIndex < previousIndex ? .backward : .forward
    }

    public static func stepTransitionSpec(
        direction: StepSlideDirection,
        reduceMotion: Bool
    ) -> StepTransitionSpec {
        if reduceMotion {
            return StepTransitionSpec(insertionEdge: nil, removalEdge: nil, usesOpacity: true)
        }
        switch direction {
        case .forward:
            return StepTransitionSpec(insertionEdge: .trailing, removalEdge: .leading, usesOpacity: true)
        case .backward:
            return StepTransitionSpec(insertionEdge: .leading, removalEdge: .trailing, usesOpacity: true)
        }
    }

    public static func rootScreen(
        deletionActive: Bool,
        isAuthenticated: Bool,
        guestMode: Bool
    ) -> RootScreenKind {
        if deletionActive { return .deletion }
        if isAuthenticated { return .authenticated }
        if guestMode { return .guest }
        return .onboarding
    }

    public static func bannerTransition(
        isPresented: Bool,
        reduceMotion: Bool
    ) -> BannerTransitionKind {
        if reduceMotion { return .reduced }
        return isPresented ? .enter : .exit
    }
}
