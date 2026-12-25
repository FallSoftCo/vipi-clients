import SwiftUI
import UIKit
import VipiCore

/// UIKit-backed horizontal pager gesture enforcing iOS `NavigationStack` interactive pop-back
/// protection on `.chat` leading `8%` while capturing leading-edge back-step on `.plansAndPlay`
/// and `.mediaRadioCapsules`.
struct ThreadRightwardFlowPanGesture: UIGestureRecognizerRepresentable {
    let activePane: ThreadFlowPane
    let rtl: Bool
    let onCommitGesture: (Double, Int, Int, Int) -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Delegate {
        Delegate(activePane: activePane, rtl: rtl)
    }

    final class Pan: UIPanGestureRecognizer {
        var startXFraction: Double = 0.5
        var startedInExcludedRegion = false

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            if let touch = touches.first, let hostView = view {
                if let window = hostView.window {
                    let winPt = touch.location(in: window)
                    let width = max(1, window.bounds.width)
                    startXFraction = min(1.0, max(0.0, Double(winPt.x / width)))
                    startedInExcludedRegion = SwipeExclusionRegistry.shared.contains(winPt)
                } else {
                    let localPt = touch.location(in: hostView)
                    let width = max(1, hostView.bounds.width)
                    startXFraction = min(1.0, max(0.0, Double(localPt.x / width)))
                    startedInExcludedRegion = false
                }
            }
            super.touchesBegan(touches, with: event)
        }
    }

    final class Delegate: NSObject, UIGestureRecognizerDelegate {
        var activePane: ThreadFlowPane
        var rtl: Bool

        init(activePane: ThreadFlowPane, rtl: Bool) {
            self.activePane = activePane
            self.rtl = rtl
        }

        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? Pan, let hostView = pan.view, !pan.startedInExcludedRegion
            else {
                return false
            }
            if ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
                activePane: activePane,
                isRtl: rtl,
                touchStartXFraction: pan.startXFraction
            ) {
                return false
            }
            let vel = pan.velocity(in: hostView)
            let ratio = CGFloat(WalkieFlowPolicy.horizontalDominanceRatioBp) / 10_000.0
            guard abs(vel.x) >= abs(vel.y) * ratio else { return false }
            let logicalVx = rtl ? -vel.x : vel.x
            if activePane == .chat && logicalVx > 0 {
                return false
            }
            return true
        }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool { false }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldBeRequiredToFailBy otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            guard let pan = gestureRecognizer as? Pan else { return false }
            if ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
                activePane: activePane,
                isRtl: rtl,
                touchStartXFraction: pan.startXFraction
            ) {
                return false
            }
            if activePane != .chat {
                if otherGestureRecognizer is UIScreenEdgePanGestureRecognizer { return true }
                let cls = NSStringFromClass(type(of: otherGestureRecognizer))
                if cls.contains("ScreenEdge") || cls.contains("Navigation")
                    || cls.contains("ContentPop")
                {
                    return true
                }
            }
            return false
        }
    }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = Pan()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        return pan
    }

    func updateUIGestureRecognizer(_ recognizer: UIPanGestureRecognizer, context: Context) {
        context.coordinator.activePane = activePane
        context.coordinator.rtl = rtl
    }

    func handleUIGestureRecognizerAction(_ recognizer: UIPanGestureRecognizer, context: Context) {
        guard let pan = recognizer as? Pan, let hostView = pan.view else { return }
        if pan.state == .ended {
            let tr = pan.translation(in: hostView)
            let vel = pan.velocity(in: hostView)
            onCommitGesture(
                pan.startXFraction,
                Int(tr.x.rounded()),
                Int(tr.y.rounded()),
                Int(vel.x.rounded())
            )
        }
    }
}

/// Floor `0` SwiftUI In-Thread Rightward Flow (`Chat -> Plans & Play -> Media, Radio & Capsules`)
/// rendered flat on the warm Guava & Ink parchment canvas without nested cards or eyebrow clutter.
public struct ThreadRightwardFlowView: View {
    public let state: ThreadRightwardFlowUiState
    public let actions: ThreadRightwardFlowActions
    public var controller: ThreadRightwardFlowController
    public var reduceMotionOverride: Bool?

    @Environment(\.layoutDirection) private var layoutDirection
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion

    public init(
        state: ThreadRightwardFlowUiState,
        actions: ThreadRightwardFlowActions,
        controller: ThreadRightwardFlowController,
        reduceMotionOverride: Bool? = nil
    ) {
        self.state = state
        self.actions = actions
        self.controller = controller
        self.reduceMotionOverride = reduceMotionOverride
    }

    private var isRtl: Bool { layoutDirection == .rightToLeft }
    private var reduceMotion: Bool { reduceMotionOverride ?? systemReduceMotion }

    public var body: some View {
        let queues = controller.deriveMediaQueues(state)
        let presence = controller.deriveLiveRadioPresence(state, queues: queues)

        VStack(spacing: 0) {
            ThreadFlowHeaderBar(
                state: state,
                pills: controller.headerPills(),
                onOpenProfile: actions.onOpenThreadProfileSheet,
                onSelectPill: { pane in
                    let tr = controller.selectHeaderPill(targetPane: pane, reduceMotion: reduceMotion)
                    if tr.emitsHapticTick { VipiHaptics.selectionChanged() }
                    actions.onPaneChanged(tr.targetPane)
                }
            )

            Group {
                switch controller.activePane {
                case .chat:
                    ThreadFlowChatOriginPane(
                        state: state,
                        controller: controller,
                        queues: queues,
                        presence: presence,
                        isRtl: isRtl,
                        reduceMotion: reduceMotion,
                        actions: actions
                    )
                case .plansAndPlay:
                    ThreadFlowPlansAndPlayPane(
                        state: state,
                        onSelectAction: actions.onPlanActionSelected
                    )
                case .mediaRadioCapsules:
                    ThreadFlowMediaRadioCapsulesPane(
                        state: state,
                        controller: controller,
                        queues: queues,
                        presence: presence,
                        actions: actions
                    )
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .animation(
                reduceMotion ? VipiMotion.reducedFade : VipiMotion.smooth,
                value: controller.activePane
            )
        }
        .background(VipiDesign.canvas)
        .gesture(
            ThreadRightwardFlowPanGesture(
                activePane: controller.activePane,
                rtl: isRtl,
                onCommitGesture: { startFraction, dx, dy, vx in
                    let res = controller.evaluateAndCommitHorizontalSwipe(
                        isRtl: isRtl,
                        touchStartXFraction: startFraction,
                        rawDxDp: dx,
                        rawDyDp: dy,
                        velocityXDpPerSec: vx,
                        reduceMotion: reduceMotion
                    )
                    if res.emitsHapticTick { VipiHaptics.selectionChanged() }
                    switch res.outcome {
                    case .systemBackPopToChatList:
                        actions.onSystemBackPopToChatList()
                    case .stepPaneForward, .stepPaneBackward:
                        actions.onPaneChanged(res.targetPane)
                    default:
                        break
                    }
                }
            )
        )
        .accessibilityIdentifier("thread-rightward-flow-\(state.threadId)")
    }
}

private struct ThreadFlowHeaderBar: View {
    let state: ThreadRightwardFlowUiState
    let pills: [HeaderPeekPill]
    let onOpenProfile: () -> Void
    let onSelectPill: (ThreadFlowPane) -> Void

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Button(action: onOpenProfile) {
                    HStack(spacing: 10) {
                        Text(verbatim: state.avatarMonogram)
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .frame(width: 36, height: 36)
                            .background(VipiPalette.avatar(abs(state.avatarSlot) % 4), in: Circle())

                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: state.threadTitle)
                                .font(.callout.weight(.semibold))
                                .foregroundStyle(VipiDesign.ink)
                                .lineLimit(1)
                            if !state.threadSubtitle.isEmpty {
                                Text(verbatim: state.threadSubtitle)
                                    .font(.caption)
                                    .foregroundStyle(VipiDesign.secondary)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Open thread profile and safety sheet"))

                Spacer(minLength: 8)

                HStack(spacing: 4) {
                    ForEach(pills, id: \.id) { pill in
                        Button {
                            onSelectPill(pill.pane)
                        } label: {
                            Text(pillLocalizedKey(pill.pane))
                                .font(.footnote.weight(pill.isActive ? .semibold : .regular))
                                .foregroundStyle(pill.isActive ? VipiDesign.ink : VipiDesign.secondary)
                                .padding(.horizontal, 11)
                                .padding(.vertical, 6)
                                .background(
                                    pill.isActive ? VipiDesign.subdued : Color.clear,
                                    in: Capsule()
                                )
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("thread-flow-pill-\(pill.id)")
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            Divider()
        }
        .background(VipiDesign.canvas)
    }

    private func pillLocalizedKey(_ pane: ThreadFlowPane) -> LocalizedStringKey {
        switch pane {
        case .chat: return "Chat"
        case .plansAndPlay: return "Plans"
        case .mediaRadioCapsules: return "Media"
        }
    }
}

private struct ThreadFlowChatOriginPane: View {
    let state: ThreadRightwardFlowUiState
    let controller: ThreadRightwardFlowController
    let queues: ThreadMediaQueues
    let presence: LiveRadioPresenceState
    let isRtl: Bool
    let reduceMotion: Bool
    let actions: ThreadRightwardFlowActions

    var body: some View {
        VStack(spacing: 0) {
            if presence.activeCount > 0 {
                ThreadAmbientLiveRadioBanner(presence: presence) {
                    if let target = controller.tuneInLiveRadio(
                        state,
                        queues: queues,
                        presence: presence
                    ) {
                        if !reduceMotion { VipiHaptics.selectionChanged() }
                        actions.onTuneInLiveRadio(target)
                    }
                }
                Divider()
            }

            ScrollView {
                LazyVStack(spacing: 8) {
                    ForEach(state.chatBubbles) { bubble in
                        ThreadBubbleRowView(
                            bubble: bubble,
                            controller: controller,
                            isRtl: isRtl,
                            reduceMotion: reduceMotion,
                            nowMs: state.nowMs,
                            onReplyArmed: actions.onReplyToMessage
                        )
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
            }

            if controller.isPlusSheetOpen && state.isTrustedThread {
                let layout = controller.plusSheetCatalog(
                    isTrustedThread: state.isTrustedThread,
                    newlyUnlockedSparkleTileIds: state.newlyUnlockedSparkleTileIds
                )
                ThreadThreeRowPlusSheetView(layout: layout) { tile in
                    controller.selectPlusTile(tile, reduceMotion: reduceMotion)
                    if !reduceMotion { VipiHaptics.selectionChanged() }
                    actions.onPlusTileSelected(tile)
                    actions.onPaneChanged(tile.targetPane)
                }
            }

            ThreadFlowComposerBarView(
                draft: controller.composerDraft,
                isTrustedThread: state.isTrustedThread,
                isPlusOpen: controller.isPlusSheetOpen,
                onTogglePlus: {
                    _ = controller.togglePlusSheet(isTrustedThread: state.isTrustedThread)
                },
                onTextChange: { next in
                    controller.updateDraft(
                        text: next,
                        replyToMessageId: controller.composerDraft.replyToMessageId,
                        nowMs: state.nowMs
                    )
                },
                onClearReply: {
                    controller.updateDraft(
                        text: controller.composerDraft.text,
                        replyToMessageId: nil,
                        nowMs: state.nowMs
                    )
                },
                onSend: {
                    if let committed = controller.consumeDraftForSend(nowMs: state.nowMs) {
                        if !reduceMotion { VipiHaptics.selectionChanged() }
                        actions.onSendDraft(committed)
                    }
                }
            )
        }
    }
}

struct ThreadAmbientLiveRadioBanner: View {
    let presence: LiveRadioPresenceState
    let onTuneIn: () -> Void

    var body: some View {
        let leadName = presence.leadListenerName ?? ""
        Button(action: onTuneIn) {
            HStack(spacing: 10) {
                Image(systemName: "dot.radiowaves.left.and.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)

                Group {
                    if let title = presence.leadTrackTitle, !title.isEmpty {
                        Text("\(Int64(presence.activeCount)) listening · \(leadName) is on \(title)")
                    } else {
                        Text("\(Int64(presence.activeCount)) listening · \(leadName)")
                    }
                }
                .font(.footnote)
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(1)

                Spacer(minLength: 4)

                Text("Tune in here")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("ambient-live-radio-pill")
    }
}

private struct ThreadBubbleRowView: View {
    let bubble: ThreadFlowChatBubbleItem
    let controller: ThreadRightwardFlowController
    let isRtl: Bool
    let reduceMotion: Bool
    let nowMs: Int64
    let onReplyArmed: (String) -> Void

    var body: some View {
        let offsetDp =
            controller.activeReplyBubbleId == bubble.messageId
            ? controller.activeBubbleReplyOffsetDp : 0
        let sign = ChatRowSwipeEngine.directionSign(isRtl: isRtl)

        HStack {
            if bubble.isOutgoing { Spacer(minLength: 40) }
            VStack(alignment: .leading, spacing: 3) {
                Text(verbatim: bubble.text)
                    .font(.callout)
                    .foregroundStyle(VipiDesign.messageInk(bubble.isOutgoing))
                Text(verbatim: bubble.timestampLabel)
                    .font(.caption2)
                    .foregroundStyle(VipiDesign.messageSecondary(bubble.isOutgoing))
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 9)
            .background(
                bubble.isOutgoing ? VipiDesign.outgoingBubble : VipiDesign.incomingBubble,
                in: RoundedRectangle(cornerRadius: 18)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 18)
                    .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 1)
            )
            .offset(x: CGFloat(offsetDp * sign))
            .gesture(
                DragGesture(minimumDistance: 10)
                    .onChanged { val in
                        let res = controller.onBubbleDragStep(
                            messageId: bubble.messageId,
                            rawDxDp: Int(val.translation.width.rounded()),
                            rawDyDp: Int(val.translation.height.rounded()),
                            isRtl: isRtl,
                            reduceMotion: reduceMotion
                        )
                        if res.emitsHapticTick { VipiHaptics.swipeThresholdArm() }
                    }
                    .onEnded { _ in
                        if let armed = controller.onBubbleDragRelease(nowMs: nowMs) {
                            onReplyArmed(armed)
                        }
                    }
            )
            if !bubble.isOutgoing { Spacer(minLength: 40) }
        }
    }
}

private struct ThreadThreeRowPlusSheetView: View {
    let layout: PlusSheetLayout
    let onSelectTile: (PlusSheetTileDescriptor) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(layout.rows, id: \.kind.rawValue) { row in
                HStack(spacing: 8) {
                    ForEach(row.tiles, id: \.id) { tile in
                        plusTileButton(tile)
                    }
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .background(VipiDesign.surface)
        .overlay(alignment: .top) { Divider() }
        .accessibilityIdentifier("thread-plus-sheet")
    }

    private func plusTileButton(_ tile: PlusSheetTileDescriptor) -> some View {
        Button {
            onSelectTile(tile)
        } label: {
            HStack(spacing: 4) {
                Text(tileKey(tile.id))
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                if tile.hasSparkleDot {
                    Circle()
                        .fill(VipiDesign.highlight)
                        .frame(width: 5, height: 5)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 6)
            .padding(.vertical, 10)
            .background(VipiDesign.subdued, in: RoundedRectangle(cornerRadius: 10))
        }
        .buttonStyle(VipiPressStyle())
    }

    private func tileKey(_ id: String) -> LocalizedStringKey {
        switch id {
        case "photo_video": return "Photo & Video"
        case "cutout_stickers": return "Cutout Stickers"
        case "layered_collage": return "Collage"
        case "spoiler_veil": return "Spoiler"
        case "trip_planner": return "Trip"
        case "event_invite": return "Event"
        case "tab_split": return "Tab Split"
        case "checklist_availability": return "Checklist & Time"
        case "time_capsule": return "Time Capsule"
        case "field_note": return "Field Note"
        case "lucky_envelope": return "Lucky Envelope"
        default: return "Party Games"
        }
    }
}

private struct ThreadFlowComposerBarView: View {
    let draft: ThreadComposerDraft
    let isTrustedThread: Bool
    let isPlusOpen: Bool
    let onTogglePlus: () -> Void
    let onTextChange: (String) -> Void
    let onClearReply: () -> Void
    let onSend: () -> Void

    @State private var localText = ""

    var body: some View {
        VStack(spacing: 0) {
            Divider()
            VStack(spacing: 6) {
                if let replyId = draft.replyToMessageId {
                    HStack(spacing: 6) {
                        Image(systemName: "arrowshape.turn.up.left.fill")
                            .font(.caption)
                            .foregroundStyle(VipiDesign.highlight)
                        Text(verbatim: replyId)
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                        Spacer()
                        Button(action: onClearReply) {
                            Image(systemName: "xmark")
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                        .buttonStyle(.plain)
                    }
                }

                HStack(spacing: 8) {
                    if isTrustedThread {
                        Button(action: onTogglePlus) {
                            Image(systemName: isPlusOpen ? "xmark" : "plus")
                                .font(.callout.weight(.semibold))
                                .foregroundStyle(isPlusOpen ? VipiDesign.onHighlight : VipiDesign.ink)
                                .frame(width: 38, height: 38)
                                .background(
                                    isPlusOpen ? VipiDesign.highlight : VipiDesign.subdued,
                                    in: Circle()
                                )
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityLabel(Text("Open thread actions"))
                        .accessibilityIdentifier("thread-plus-toggle")
                    }

                    TextField("Message…", text: $localText)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 9)
                        .background(VipiDesign.subdued, in: Capsule())
                        .onAppear {
                            if localText != draft.text { localText = draft.text }
                        }
                        .onChange(of: draft.text) { _, external in
                            if localText != external { localText = external }
                        }
                        .onChange(of: localText) { _, updated in
                            if updated != draft.text { onTextChange(updated) }
                        }

                    if draft.isNonEmpty {
                        Button(action: onSend) {
                            Image(systemName: "arrow.up")
                                .font(.callout.weight(.bold))
                                .foregroundStyle(VipiDesign.onHighlight)
                                .frame(width: 38, height: 38)
                                .background(VipiDesign.highlight, in: Circle())
                        }
                        .buttonStyle(VipiPressStyle())
                    }
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
        }
        .background(VipiDesign.canvas)
    }
}
