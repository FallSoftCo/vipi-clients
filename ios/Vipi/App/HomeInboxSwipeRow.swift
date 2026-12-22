import SwiftUI

/// Actions supported on an inbox conversation row across swipe, context menu, and VoiceOver.
struct InboxRowActions {
    let isPinned: Bool
    let isMuted: Bool
    let isArchived: Bool
    let showsUnread: Bool
    let isGroup: Bool
    let isGuest: Bool
    let onOpen: () -> Void
    let onTogglePin: () -> Void
    let onToggleRead: () -> Void
    let onToggleMute: () -> Void
    let onToggleArchive: () -> Void
    let onRequestDestructive: () -> Void
}

/// Pure leading-edge exclusion policy preventing horizontal row swipes from stealing
/// `NavigationStack` interactive back-pop gestures (e.g. on `ArchivedChatsView`).
enum InboxSwipeGesturePolicy {
    static let leadingEdgePopExclusionWidth: CGFloat = 20
    static let horizontalVelocityRatio: CGFloat = 1.4

    static func shouldIgnoreDragStart(
        startX: CGFloat,
        rowWidth: CGFloat,
        settledOffset: CGFloat,
        isRightToLeft: Bool
    ) -> Bool {
        guard settledOffset == 0 else { return false }
        if isRightToLeft {
            return rowWidth > 0 && (rowWidth - startX) < leadingEdgePopExclusionWidth
        }
        return startX < leadingEdgePopExclusionWidth
    }

    static func shouldBeginHorizontalPan(
        velocityX: CGFloat,
        velocityY: CGFloat,
        startX: CGFloat,
        rowWidth: CGFloat,
        settledOffset: CGFloat,
        isRightToLeft: Bool
    ) -> Bool {
        if shouldIgnoreDragStart(
            startX: startX,
            rowWidth: rowWidth,
            settledOffset: settledOffset,
            isRightToLeft: isRightToLeft
        ) {
            return false
        }
        return abs(velocityX) > abs(velocityY) * horizontalVelocityRatio
    }
}

/// UIKit-backed horizontal pan matching `MessagePan` so two-way inbox swipes
/// win reliably inside `ScrollView` + `LazyVStack` + `.contextMenu` on iOS 27.
struct InboxSwipePan: UIGestureRecognizerRepresentable {
    let enabled: Bool
    let rtl: Bool
    let settledOffset: CGFloat
    let onBegan: () -> Void
    let onChanged: (CGFloat) -> Void
    let onEnded: (CGFloat) -> Void
    let onCancelled: () -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Delegate {
        Delegate(rtl: rtl, settledOffset: settledOffset)
    }

    final class Pan: UIPanGestureRecognizer {
        var startedAt: TimeInterval = 0
        var startWindowX: CGFloat = .greatestFiniteMagnitude
        var windowWidth: CGFloat = 0
        var startedInExcludedRegion = false

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            startedAt = ProcessInfo.processInfo.systemUptime
            if let touch = touches.first, let window = view?.window {
                let point = touch.location(in: window)
                startWindowX = point.x
                windowWidth = window.bounds.width
                startedInExcludedRegion = SwipeExclusionRegistry.shared.contains(point)
            } else {
                startWindowX = .greatestFiniteMagnitude
                windowWidth = 0
                startedInExcludedRegion = false
            }
            super.touchesBegan(touches, with: event)
        }

        func effectiveOrigin(in fallbackView: UIView) -> (startX: CGFloat, width: CGFloat) {
            if startWindowX.isFinite, startWindowX < .greatestFiniteMagnitude, windowWidth > 0 {
                return (startWindowX, windowWidth)
            }
            if let window = fallbackView.window {
                return (location(in: window).x, window.bounds.width)
            }
            return (location(in: fallbackView).x, fallbackView.bounds.width)
        }

        func isInBackEdge(rtl: Bool, settledOffset: CGFloat) -> Bool {
            guard let view else { return false }
            let origin = effectiveOrigin(in: view)
            return InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                startX: origin.startX,
                rowWidth: origin.width,
                settledOffset: settledOffset,
                isRightToLeft: rtl
            )
        }
    }

    final class Delegate: NSObject, UIGestureRecognizerDelegate {
        var rtl: Bool
        var settledOffset: CGFloat

        init(rtl: Bool, settledOffset: CGFloat) {
            self.rtl = rtl
            self.settledOffset = settledOffset
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            if let window = touch.window ?? gestureRecognizer.view?.window {
                let point = touch.location(in: window)
                if SwipeExclusionRegistry.shared.contains(point) { return false }
            }
            return true
        }

        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? Pan, let view = pan.view,
                !pan.startedInExcludedRegion,
                ProcessInfo.processInfo.systemUptime - pan.startedAt < 0.35
            else { return false }
            let origin = pan.effectiveOrigin(in: view)
            let velocity = pan.velocity(in: view)
            return InboxSwipeGesturePolicy.shouldBeginHorizontalPan(
                velocityX: velocity.x,
                velocityY: velocity.y,
                startX: origin.startX,
                rowWidth: origin.width,
                settledOffset: settledOffset,
                isRightToLeft: rtl
            )
        }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool { false }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRequireFailureOf otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool { false }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldBeRequiredToFailBy otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            guard let pan = gestureRecognizer as? Pan,
                !pan.isInBackEdge(rtl: rtl, settledOffset: settledOffset)
            else { return false }
            if otherGestureRecognizer is UIScreenEdgePanGestureRecognizer { return true }
            let className = NSStringFromClass(type(of: otherGestureRecognizer))
            if className.contains("ScreenEdge") || className.contains("EdgePan")
                || className.contains("Navigation") || className.contains("Parallax")
                || className.contains("ContentPop")
            {
                return true
            }
            if let scrollView = otherGestureRecognizer.view as? UIScrollView,
                otherGestureRecognizer === scrollView.panGestureRecognizer,
                scrollView.contentSize.width <= scrollView.bounds.width + 2
            {
                return true
            }
            return false
        }
    }

    static func configure(_ pan: Pan, enabled: Bool, delegate: Delegate) {
        pan.maximumNumberOfTouches = 1
        pan.delegate = delegate
        pan.cancelsTouchesInView = true
        pan.isEnabled = enabled
    }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = Pan()
        Self.configure(pan, enabled: enabled, delegate: context.coordinator)
        return pan
    }

    func updateUIGestureRecognizer(_ recognizer: UIPanGestureRecognizer, context: Context) {
        recognizer.isEnabled = enabled
        context.coordinator.rtl = rtl
        context.coordinator.settledOffset = settledOffset
    }

    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let translation = pan.translation(in: pan.view)
        switch pan.state {
        case .began:
            onBegan()
            onChanged(translation.x)
        case .changed:
            onChanged(translation.x)
        case .ended:
            let velocity = pan.velocity(in: pan.view)
            onEnded(translation.x + velocity.x * 0.15)
        case .cancelled, .failed:
            onCancelled()
        default:
            break
        }
    }
}

/// Custom horizontal drag-to-reveal row designed for `ScrollView` + `LazyVStack`.
/// Yields vertical drags cleanly to `ScrollView`, respects Arabic RTL mirroring, avoids
/// accidental swipe-to-delete, and exposes identical actions via `.contextMenu` and VoiceOver.
struct HomeInboxSwipeRow<Content: View>: View {
    static var readUnreadTileBackground: Color { VipiPalette.color(.practiceFill) }
    static var readUnreadTileForeground: Color { VipiPalette.color(.ink) }
    static var readUnreadTileBackgroundUI: UIColor { VipiPalette.uiColor(.practiceFill) }
    static var readUnreadTileForegroundUI: UIColor { VipiPalette.uiColor(.ink) }
    static var muteTileBackground: Color { VipiPalette.color(.secondary) }
    static var muteTileForeground: Color { VipiPalette.color(.onAction) }
    static var muteTileBackgroundUI: UIColor { VipiPalette.uiColor(.secondary) }
    static var muteTileForegroundUI: UIColor { VipiPalette.uiColor(.onAction) }
    let id: HomeDestination
    let accessibilityID: String
    let selectionMode: Bool
    let isSelected: Bool
    let onToggleSelect: () -> Void
    @Binding var openSwipeID: HomeDestination?
    let actions: InboxRowActions
    @ViewBuilder let content: () -> Content

    @Environment(\.layoutDirection) private var layoutDirection
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var settledOffset: CGFloat = 0
    @State private var activeTranslation: CGFloat = 0
    @State private var crossedThreshold = false
    @State private var isPanning = false
    @State private var lastPanEndedUptime: TimeInterval = 0

    private var leadingActionWidth: CGFloat {
        actions.isGuest ? 76 : 144
    }

    private var trailingActionWidth: CGFloat {
        actions.isGuest ? 76 : 148
    }

    private var directionSign: CGFloat {
        layoutDirection == .rightToLeft ? -1 : 1
    }

    /// Positive reveals leading actions (Pin, Read/Unread); negative reveals trailing actions (Mute, Archive).
    private var directionalOffset: CGFloat {
        let raw = settledOffset + activeTranslation
        return min(leadingActionWidth + 20, max(-(trailingActionWidth + 20), raw))
    }

    private var isOpen: Bool {
        openSwipeID == id && settledOffset != 0
    }

    private func closeRow() {
        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
            settledOffset = 0
            activeTranslation = 0
        }
        if openSwipeID == id {
            openSwipeID = nil
        }
    }

    private func snapOpen(_ target: CGFloat) {
        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
            settledOffset = target
            activeTranslation = 0
        }
        openSwipeID = target == 0 ? nil : id
    }

    var body: some View {
        ZStack {
            if !selectionMode && directionalOffset > 1 {
                leadingActionsTray
            } else if !selectionMode && directionalOffset < -1 {
                trailingActionsTray
            }
            foregroundRow
                .background(VipiDesign.canvas.opacity(selectionMode || directionalOffset != 0 ? 0.98 : 0.001))
                .contentShape(Rectangle())
                .offset(x: selectionMode ? 0 : directionalOffset * directionSign)
        }
        .clipped()
        .gesture(
            InboxSwipePan(
                enabled: !selectionMode,
                rtl: layoutDirection == .rightToLeft,
                settledOffset: settledOffset,
                onBegan: handlePanBegan,
                onChanged: handlePanChanged,
                onEnded: handlePanEnded,
                onCancelled: handlePanCancelled
            )
        )
        .sensoryFeedback(.impact(weight: .light), trigger: crossedThreshold)
        .onChange(of: openSwipeID) { _, current in
            if current != id && settledOffset != 0 {
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                    settledOffset = 0
                    activeTranslation = 0
                }
            }
        }
        .onChange(of: selectionMode) { _, selecting in
            if selecting {
                isPanning = false
                if settledOffset != 0 {
                    settledOffset = 0
                    activeTranslation = 0
                    if openSwipeID == id { openSwipeID = nil }
                }
            }
        }
        .contextMenu {
            if !selectionMode {
                rowContextMenu
            }
        }
        .accessibilityAction(named: Text(readActionKey)) {
            actions.onToggleRead()
        }
        .accessibilityAction(named: Text(muteActionKey)) {
            actions.onToggleMute()
        }
        .modifier(
            NonGuestRowAccessibilityActions(
                enabled: !actions.isGuest,
                isPinned: actions.isPinned,
                isArchived: actions.isArchived,
                isGroup: actions.isGroup,
                onTogglePin: actions.onTogglePin,
                onToggleArchive: actions.onToggleArchive,
                onRequestDestructive: actions.onRequestDestructive
            )
        )
    }

    private var shouldSuppressTapForPan: Bool {
        isPanning || (lastPanEndedUptime > 0 && ProcessInfo.processInfo.systemUptime - lastPanEndedUptime < 0.15)
    }

    private var foregroundRow: some View {
        Button {
            guard !shouldSuppressTapForPan else { return }
            if selectionMode {
                onToggleSelect()
            } else if isOpen || abs(directionalOffset) > 4 {
                closeRow()
            } else {
                if openSwipeID != nil { openSwipeID = nil }
                actions.onOpen()
            }
        } label: {
            HStack(spacing: 12) {
                if selectionMode {
                    Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                        .font(.title3)
                        .foregroundStyle(isSelected ? VipiDesign.highlight : VipiDesign.secondary)
                        .frame(width: 28, height: 44)
                        .accessibilityHidden(true)
                }
                content()
            }
            .padding(.horizontal, selectionMode ? 12 : 0)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(accessibilityID)
        .accessibilityAddTraits(selectionMode && isSelected ? [.isSelected] : [])
    }

    private func handlePanBegan() {
        isPanning = true
        if openSwipeID != id {
            openSwipeID = id
        }
    }

    private func handlePanChanged(_ translationX: CGFloat) {
        let shifted = translationX * directionSign
        activeTranslation = shifted
        let projected = settledOffset + shifted
        let overThreshold =
            projected >= leadingActionWidth * 0.45 || projected <= -trailingActionWidth * 0.45
        if overThreshold != crossedThreshold {
            crossedThreshold = overThreshold
        }
    }

    private func handlePanEnded(_ predictedTranslationX: CGFloat) {
        isPanning = false
        lastPanEndedUptime = ProcessInfo.processInfo.systemUptime
        crossedThreshold = false
        let projected = settledOffset + predictedTranslationX * directionSign
        if projected >= leadingActionWidth * 0.45 {
            snapOpen(leadingActionWidth)
        } else if projected <= -trailingActionWidth * 0.45 {
            snapOpen(-trailingActionWidth)
        } else {
            snapOpen(0)
        }
    }

    private func handlePanCancelled() {
        isPanning = false
        lastPanEndedUptime = ProcessInfo.processInfo.systemUptime
        crossedThreshold = false
        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
            activeTranslation = 0
        }
    }

    private var leadingActionsTray: some View {
        HStack(spacing: 0) {
            if !actions.isGuest {
                swipeButton(
                    title: actions.isPinned ? "Unpin" : "Pin",
                    systemImage: actions.isPinned ? "pin.slash.fill" : "pin.fill",
                    tint: VipiDesign.highlight,
                    foreground: VipiDesign.onHighlight,
                    width: 72
                ) {
                    closeRow()
                    actions.onTogglePin()
                }
            }
            swipeButton(
                title: actions.showsUnread ? "Read" : "Unread",
                systemImage: actions.showsUnread ? "envelope.open.fill" : "envelope.badge.fill",
                tint: Self.readUnreadTileBackground,
                foreground: Self.readUnreadTileForeground,
                width: actions.isGuest ? 76 : 72
            ) {
                closeRow()
                actions.onToggleRead()
            }
            Spacer(minLength: 0)
        }
    }

    private var trailingActionsTray: some View {
        HStack(spacing: 0) {
            Spacer(minLength: 0)
            swipeButton(
                title: actions.isMuted ? "Unmute" : "Mute",
                systemImage: actions.isMuted ? "bell.fill" : "bell.slash.fill",
                tint: Self.muteTileBackground,
                foreground: Self.muteTileForeground,
                width: actions.isGuest ? 76 : 72
            ) {
                closeRow()
                actions.onToggleMute()
            }
            if !actions.isGuest {
                swipeButton(
                    title: actions.isArchived ? "Unarchive" : "Archive",
                    systemImage: actions.isArchived ? "tray.and.arrow.up.fill" : "archivebox.fill",
                    tint: VipiPalette.color(.focus),
                    foreground: VipiDesign.onHighlight,
                    width: 76
                ) {
                    closeRow()
                    actions.onToggleArchive()
                }
            }
        }
    }

    private func swipeButton(
        title: LocalizedStringKey,
        systemImage: String,
        tint: Color,
        foreground: Color,
        width: CGFloat,
        action: @escaping () -> Void
    ) -> some View {
        Button {
            guard !shouldSuppressTapForPan else { return }
            action()
        } label: {
            VStack(spacing: 4) {
                Image(systemName: systemImage)
                    .font(.body.weight(.semibold))
                Text(title)
                    .font(.caption2.weight(.semibold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .foregroundStyle(foreground)
            .frame(width: width)
            .frame(maxHeight: .infinity)
            .background(tint)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var pinActionKey: LocalizedStringKey { actions.isPinned ? "Unpin" : "Pin" }
    private var readActionKey: LocalizedStringKey { actions.showsUnread ? "Mark read" : "Mark unread" }
    private var muteActionKey: LocalizedStringKey { actions.isMuted ? "Unmute" : "Mute" }
    private var archiveActionKey: LocalizedStringKey { actions.isArchived ? "Unarchive" : "Archive" }
    private var destructiveActionKey: LocalizedStringKey { actions.isGroup ? "Leave group" : "Delete chat" }

    @ViewBuilder private var rowContextMenu: some View {
        if !actions.isGuest {
            Button {
                actions.onTogglePin()
            } label: {
                Label(pinActionKey, systemImage: actions.isPinned ? "pin.slash" : "pin")
            }
        }
        Button {
            actions.onToggleRead()
        } label: {
            Label(readActionKey, systemImage: actions.showsUnread ? "envelope.open" : "envelope.badge")
        }
        Button {
            actions.onToggleMute()
        } label: {
            Label(muteActionKey, systemImage: actions.isMuted ? "bell" : "bell.slash")
        }
        if !actions.isGuest {
            Button {
                actions.onToggleArchive()
            } label: {
                Label(archiveActionKey, systemImage: actions.isArchived ? "tray.and.arrow.up" : "archivebox")
            }
        }
        Divider()
        Button(role: .destructive) {
            actions.onRequestDestructive()
        } label: {
            Label(destructiveActionKey, systemImage: actions.isGroup ? "rectangle.portrait.and.arrow.right" : "trash")
        }
    }
}

private struct NonGuestRowAccessibilityActions: ViewModifier {
    let enabled: Bool
    let isPinned: Bool
    let isArchived: Bool
    let isGroup: Bool
    let onTogglePin: () -> Void
    let onToggleArchive: () -> Void
    let onRequestDestructive: () -> Void

    func body(content: Content) -> some View {
        if enabled {
            let pinKey: LocalizedStringKey = isPinned ? "Unpin" : "Pin"
            let archiveKey: LocalizedStringKey = isArchived ? "Unarchive" : "Archive"
            let destructiveKey: LocalizedStringKey = isGroup ? "Leave group" : "Delete chat"
            content
                .accessibilityAction(named: Text(pinKey)) {
                    onTogglePin()
                }
                .accessibilityAction(named: Text(archiveKey)) {
                    onToggleArchive()
                }
                .accessibilityAction(named: Text(destructiveKey)) {
                    onRequestDestructive()
                }
        } else {
            content
        }
    }
}
