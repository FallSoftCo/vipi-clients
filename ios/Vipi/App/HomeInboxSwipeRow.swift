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
}

/// Custom horizontal drag-to-reveal row designed for `ScrollView` + `LazyVStack`.
/// Yields vertical drags cleanly to `ScrollView`, respects Arabic RTL mirroring, avoids
/// accidental swipe-to-delete, and exposes identical actions via `.contextMenu` and VoiceOver.
struct HomeInboxSwipeRow<Content: View>: View {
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
    @State private var dragLockedHorizontal = false
    @State private var dragRejectedForEdge = false
    @State private var rowWidth: CGFloat = 0
    @State private var crossedThreshold = false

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
                .offset(x: selectionMode ? 0 : directionalOffset * directionSign)
                .contentShape(Rectangle())
                .simultaneousGesture(swipeGesture, including: selectionMode ? .none : .all)
        }
        .clipped()
        .onGeometryChange(for: CGFloat.self) {
            $0.size.width
        } action: {
            rowWidth = $0
        }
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
            if selecting && settledOffset != 0 {
                settledOffset = 0
                activeTranslation = 0
                if openSwipeID == id { openSwipeID = nil }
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

    private var foregroundRow: some View {
        Button {
            if selectionMode {
                onToggleSelect()
            } else if isOpen || abs(directionalOffset) > 4 {
                closeRow()
            } else {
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
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(accessibilityID)
        .accessibilityAddTraits(selectionMode && isSelected ? [.isSelected] : [])
    }

    private var swipeGesture: some Gesture {
        DragGesture(minimumDistance: 14, coordinateSpace: .local)
            .onChanged { value in
                let dx = value.translation.width
                let dy = value.translation.height
                if !dragLockedHorizontal && !dragRejectedForEdge {
                    if InboxSwipeGesturePolicy.shouldIgnoreDragStart(
                        startX: value.startLocation.x,
                        rowWidth: rowWidth,
                        settledOffset: settledOffset,
                        isRightToLeft: layoutDirection == .rightToLeft
                    ) {
                        dragRejectedForEdge = true
                        return
                    }
                    guard abs(dx) > abs(dy) * 1.4 else { return }
                    dragLockedHorizontal = true
                    if openSwipeID != id {
                        openSwipeID = id
                    }
                }
                guard dragLockedHorizontal else { return }
                let shifted = dx * directionSign
                activeTranslation = shifted
                let projected = settledOffset + shifted
                let overThreshold =
                    projected >= leadingActionWidth * 0.45 || projected <= -trailingActionWidth * 0.45
                if overThreshold != crossedThreshold {
                    crossedThreshold = overThreshold
                }
            }
            .onEnded { value in
                defer {
                    dragLockedHorizontal = false
                    dragRejectedForEdge = false
                    crossedThreshold = false
                }
                guard dragLockedHorizontal else { return }
                let projected = settledOffset + value.predictedEndTranslation.width * directionSign
                if projected >= leadingActionWidth * 0.45 {
                    snapOpen(leadingActionWidth)
                } else if projected <= -trailingActionWidth * 0.45 {
                    snapOpen(-trailingActionWidth)
                } else {
                    snapOpen(0)
                }
            }
    }

    private var leadingActionsTray: some View {
        HStack(spacing: 0) {
            if !actions.isGuest {
                swipeButton(
                    title: actions.isPinned ? "Unpin" : "Pin",
                    systemImage: actions.isPinned ? "pin.slash.fill" : "pin.fill",
                    tint: VipiDesign.highlight,
                    width: 72
                ) {
                    closeRow()
                    actions.onTogglePin()
                }
            }
            swipeButton(
                title: actions.showsUnread ? "Read" : "Unread",
                systemImage: actions.showsUnread ? "envelope.open.fill" : "envelope.badge.fill",
                tint: VipiPalette.color(.practiceInk),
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
                tint: VipiDesign.secondary,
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
        width: CGFloat,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: systemImage)
                    .font(.body.weight(.semibold))
                Text(title)
                    .font(.caption2.weight(.semibold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .foregroundStyle(Color.white)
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
