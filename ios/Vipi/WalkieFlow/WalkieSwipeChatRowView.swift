import SwiftUI
import UIKit
import VipiCore

/// UIKit-backed horizontal pan recognizer preserving `NavigationStack` interactive pop-back (`< 20pt`)
/// and vertical `ScrollView` scrolling while capturing leading Walkie->Video Circle & trailing Triage.
struct WalkieRowSwipePanGesture: UIGestureRecognizerRepresentable {
    let enabled: Bool
    let rtl: Bool
    let allowSystemEdgeGuard: Bool
    let settledLogicalOffsetDp: Int
    let onBegan: (Int, Int) -> Void
    let onChanged: (Int, Int) -> Void
    let onEnded: () -> Void
    let onCancelled: () -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Delegate {
        Delegate(
            rtl: rtl,
            allowSystemEdgeGuard: allowSystemEdgeGuard,
            settledLogicalOffsetDp: settledLogicalOffsetDp
        )
    }

    final class Pan: UIPanGestureRecognizer {
        var startRowX: CGFloat = 100
        var rowWidth: CGFloat = 375
        var startWindowX: CGFloat = 100
        var windowWidth: CGFloat = 375
        var startedInExcludedRegion = false

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            if let touch = touches.first, let hostView = view {
                let rowPt = touch.location(in: hostView)
                startRowX = rowPt.x
                rowWidth = max(1, hostView.bounds.width)
                if let window = hostView.window {
                    let winPt = touch.location(in: window)
                    startWindowX = winPt.x
                    windowWidth = max(1, window.bounds.width)
                    startedInExcludedRegion = SwipeExclusionRegistry.shared.contains(winPt)
                } else {
                    startWindowX = startRowX
                    windowWidth = rowWidth
                    startedInExcludedRegion = false
                }
            }
            super.touchesBegan(touches, with: event)
        }

        func isInSystemBackEdge(rtl: Bool, allowGuard: Bool, settledOffset: Int) -> Bool {
            guard allowGuard && settledOffset == 0 else { return false }
            let edgePt = CGFloat(WalkieFlowPolicy.leadingEdgePopDp)
            return rtl ? (windowWidth - startWindowX) < edgePt : startWindowX < edgePt
        }
    }

    final class Delegate: NSObject, UIGestureRecognizerDelegate {
        var rtl: Bool
        var allowSystemEdgeGuard: Bool
        var settledLogicalOffsetDp: Int

        init(rtl: Bool, allowSystemEdgeGuard: Bool, settledLogicalOffsetDp: Int) {
            self.rtl = rtl
            self.allowSystemEdgeGuard = allowSystemEdgeGuard
            self.settledLogicalOffsetDp = settledLogicalOffsetDp
        }

        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? Pan, let hostView = pan.view, !pan.startedInExcludedRegion
            else {
                return false
            }
            if pan.isInSystemBackEdge(
                rtl: rtl,
                allowGuard: allowSystemEdgeGuard,
                settledOffset: settledLogicalOffsetDp
            ) {
                return false
            }
            let vel = pan.velocity(in: hostView)
            let ratio = CGFloat(WalkieFlowPolicy.horizontalDominanceRatioBp) / 10_000.0
            return abs(vel.x) >= abs(vel.y) * ratio
        }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool { false }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldBeRequiredToFailBy otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            guard let pan = gestureRecognizer as? Pan,
                !pan.isInSystemBackEdge(
                    rtl: rtl,
                    allowGuard: allowSystemEdgeGuard,
                    settledOffset: settledLogicalOffsetDp
                )
            else {
                return false
            }
            if otherGestureRecognizer is UIScreenEdgePanGestureRecognizer { return true }
            let cls = NSStringFromClass(type(of: otherGestureRecognizer))
            if cls.contains("ScreenEdge") || cls.contains("Navigation") || cls.contains("ContentPop") {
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

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = Pan()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        pan.cancelsTouchesInView = true
        pan.isEnabled = enabled
        return pan
    }

    func updateUIGestureRecognizer(_ recognizer: UIPanGestureRecognizer, context: Context) {
        recognizer.isEnabled = enabled
        context.coordinator.rtl = rtl
        context.coordinator.allowSystemEdgeGuard = allowSystemEdgeGuard
        context.coordinator.settledLogicalOffsetDp = settledLogicalOffsetDp
    }

    func handleUIGestureRecognizerAction(_ recognizer: UIPanGestureRecognizer, context: Context) {
        guard let pan = recognizer as? Pan, let hostView = pan.view else { return }
        let tr = pan.translation(in: hostView)
        switch pan.state {
        case .began:
            onBegan(Int(pan.startRowX.rounded()), Int(pan.rowWidth.rounded()))
            onChanged(Int(tr.x.rounded()), Int(tr.y.rounded()))
        case .changed:
            onChanged(Int(tr.x.rounded()), Int(tr.y.rounded()))
        case .ended:
            onEnded()
        case .cancelled, .failed:
            onCancelled()
        default:
            break
        }
    }
}

/// Floor `0` SwiftUI Chat List Row with leading-swipe Walkie PTT -> `<= 15s` Circular Video Circle
/// and trailing-swipe Triage (`Pin`, `Unread`, `Mute`, `Archive`).
public struct WalkieSwipeChatRowView<RowContent: View>: View {
    public let state: WalkieSwipeRowUiState
    public let actions: WalkieSwipeRowActions
    public var controller: WalkieSwipeRowController
    @Binding public var openRowId: String?
    public var reduceMotionOverride: Bool?
    private let rowContent: () -> RowContent

    @Environment(\.layoutDirection) private var layoutDirection
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @State private var lastPanEndUptime: TimeInterval = 0

    public init(
        state: WalkieSwipeRowUiState,
        actions: WalkieSwipeRowActions,
        controller: WalkieSwipeRowController,
        openRowId: Binding<String?> = .constant(nil),
        reduceMotionOverride: Bool? = nil,
        @ViewBuilder rowContent: @escaping () -> RowContent
    ) {
        self.state = state
        self.actions = actions
        self.controller = controller
        self._openRowId = openRowId
        self.reduceMotionOverride = reduceMotionOverride
        self.rowContent = rowContent
    }

    private var isRtl: Bool { layoutDirection == .rightToLeft }
    private var reduceMotion: Bool { reduceMotionOverride ?? systemReduceMotion }
    private var swipeConfig: ChatRowSwipeConfig {
        state.toSwipeConfig(isRtl: isRtl, reduceMotion: reduceMotion)
    }

    private static func currentWallMs() -> Int64 {
        Int64((Date().timeIntervalSince1970 * 1_000.0).rounded())
    }

    public var body: some View {
        let logicalDp = state.selectionMode ? 0 : controller.currentLogicalOffsetDp()
        let visualX = CGFloat(state.selectionMode ? 0 : controller.currentVisualTranslationDp(isRtl: isRtl))
        let countdown = controller.activeCountdownFor(state.threadId)
        let activeCapture = controller.activeCaptureFor(state.threadId)

        VStack(spacing: 0) {
            if controller.gestureState.phase == .expressVideoCircle, let countdown {
                WalkieVideoCircleViewfinderCard(
                    displayName: state.displayName,
                    countdown: countdown,
                    captionsEnabled: state.captionsEnabled,
                    transcriptPreview: activeCapture?.liveTranscriptPreview ?? ""
                )
                Divider()
            }

            ZStack {
                if logicalDp > 0 {
                    WalkieExpressLeadingBackdropView(
                        phase: controller.gestureState.phase,
                        countdown: countdown,
                        audioLevel: state.liveAudioLevel,
                        captionsEnabled: state.captionsEnabled,
                        transcriptPreview: activeCapture?.liveTranscriptPreview ?? "",
                        reduceMotion: reduceMotion
                    )
                } else if logicalDp < 0 {
                    WalkieTriageTrailingTrayView(
                        config: swipeConfig,
                        onSelect: { kind in
                            withVipiAnimation(
                                VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                            ) {
                                controller.closeSettledTray()
                            }
                            openRowId = nil
                            actions.onTriageAction(kind)
                        }
                    )
                }

                foregroundRowButton(logicalDp: logicalDp)
                    .background(VipiDesign.surface.opacity(logicalDp != 0 ? 0.98 : 0.001))
                    .offset(x: visualX)
                    .animation(
                        controller.isDragging
                            ? nil
                            : (reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy),
                        value: visualX
                    )
            }
            .clipped()
            .gesture(
                WalkieRowSwipePanGesture(
                    enabled: !state.selectionMode,
                    rtl: isRtl,
                    allowSystemEdgeGuard: state.allowSystemEdgeGuard,
                    settledLogicalOffsetDp: controller.settledLogicalOffsetDp,
                    onBegan: handlePanBegan,
                    onChanged: handlePanChanged,
                    onEnded: handlePanEnded,
                    onCancelled: handlePanCancelled
                )
            )
        }
        .accessibilityIdentifier("walkie-swipe-row-\(state.threadId)")
        .modifier(
            WalkieRowAccessibilityModifier(
                enabled: !state.selectionMode,
                config: swipeConfig,
                actions: actions
            )
        )
        .onChange(of: openRowId) { _, nextOpen in
            if nextOpen != state.threadId && !controller.isDragging && controller.settledLogicalOffsetDp != 0 {
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    controller.closeSettledTray()
                }
            }
        }
        .task(id: activeCapture?.captureId) {
            guard activeCapture != nil else { return }
            while !Task.isCancelled && controller.activeCaptureFor(state.threadId) != nil {
                try? await Task.sleep(for: .milliseconds(50))
                guard !Task.isCancelled else { break }
                if let autoOutcome = controller.onTimerTick(
                    config: swipeConfig,
                    nowMs: Self.currentWallMs()
                ), let payload = autoOutcome.committedCapture {
                    if !reduceMotion { VipiHaptics.selectionChanged() }
                    actions.onExpressCommitted(payload)
                    break
                }
            }
        }
    }

    private func foregroundRowButton(logicalDp: Int) -> some View {
        Button {
            let sinceEnd = ProcessInfo.processInfo.systemUptime - lastPanEndUptime
            guard !controller.isDragging && sinceEnd >= 0.14 else { return }
            if controller.settledLogicalOffsetDp != 0 || abs(logicalDp) > 2 {
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    controller.closeSettledTray()
                }
                openRowId = nil
            } else {
                openRowId = nil
                actions.onOpenThread()
            }
        } label: {
            rowContent()
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func handlePanBegan(startXDp: Int, widthDp: Int) {
        _ = controller.onDragBegan(
            config: swipeConfig,
            startXInRowDp: startXDp,
            rowWidthDp: widthDp,
            nowMs: Self.currentWallMs(),
            selectionMode: state.selectionMode
        )
    }

    private func handlePanChanged(dxDp: Int, dyDp: Int) {
        let cue = controller.onDragDelta(
            config: swipeConfig,
            rawDxDp: dxDp,
            rawDyDp: dyDp,
            nowMs: Self.currentWallMs()
        )
        emitHaptic(cue)
        let lock = controller.gestureState.directionLock
        if lock == .express || lock == .triage {
            openRowId = state.threadId
        }
    }

    private func handlePanEnded() {
        lastPanEndUptime = ProcessInfo.processInfo.systemUptime
        let outcome = controller.onDragEnded(config: swipeConfig, nowMs: Self.currentWallMs())
        switch outcome.kind {
        case .committedWalkiePtt, .committedVideoCircle:
            if !reduceMotion { VipiHaptics.selectionChanged() }
            openRowId = nil
            if let payload = outcome.committedCapture {
                actions.onExpressCommitted(payload)
            }
        case .cancelledInCancelZone:
            openRowId = nil
            actions.onExpressCancelled()
        case .settledTriageOpen:
            openRowId = state.threadId
        case .discardedTooShort, .dismissedNoop:
            openRowId = nil
        }
    }

    private func handlePanCancelled() {
        lastPanEndUptime = ProcessInfo.processInfo.systemUptime
        controller.onDragCancelled(threadId: state.threadId)
    }

    private func emitHaptic(_ cue: WalkieRowHapticCue?) {
        guard !reduceMotion, let cue else { return }
        switch cue {
        case .walkieStart: VipiHaptics.voiceRecordStart()
        case .videoCircleLock: VipiHaptics.voiceLockSnap()
        case .cancelZoneWarn: VipiHaptics.voiceDiscard()
        case .triageArm: VipiHaptics.swipeThresholdArm()
        case .captureCommit: VipiHaptics.selectionChanged()
        }
    }
}

private struct WalkieExpressLeadingBackdropView: View {
    let phase: ChatRowSwipePhase
    let countdown: ExpressCaptureCountdown?
    let audioLevel: CGFloat
    let captionsEnabled: Bool
    let transcriptPreview: String
    let reduceMotion: Bool

    private var isCancel: Bool { phase == .expressCancelZone }
    private var isVideo: Bool { phase == .expressVideoCircle }

    private var containerColor: Color {
        if isCancel { return VipiDesign.destructive.opacity(0.16) }
        if isVideo { return VipiDesign.spokenFill }
        if phase == .expressWalkiePtt { return VipiDesign.outgoingBubble }
        return VipiDesign.subdued
    }

    private var contentColor: Color {
        if isCancel { return VipiDesign.destructiveText }
        if isVideo { return VipiDesign.spokenInk }
        if phase == .expressWalkiePtt { return VipiDesign.messageInk(true) }
        return VipiDesign.ink
    }

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: isCancel ? "xmark" : (isVideo ? "video" : "mic"))
                .font(.body.weight(.semibold))
                .foregroundStyle(contentColor)

            if isCancel {
                Text("Release to cancel")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(contentColor)
                    .lineLimit(1)
            } else if phase == .expressWalkiePtt, let countdown {
                WalkieInlineWaveformCanvas(
                    elapsedMs: countdown.elapsedMs,
                    audioLevel: audioLevel,
                    reduceMotion: reduceMotion
                )
                .frame(width: 56, height: 22)

                if captionsEnabled && !transcriptPreview.isEmpty {
                    Text(verbatim: transcriptPreview)
                        .font(.footnote)
                        .foregroundStyle(contentColor.opacity(0.85))
                        .lineLimit(1)
                }
            }

            if let countdown, !isCancel {
                Text(verbatim: countdown.formattedElapsed)
                    .font(.footnote.monospacedDigit().weight(.semibold))
                    .foregroundStyle(contentColor)
                    .lineLimit(1)
            }

            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .background(containerColor)
    }
}

private struct WalkieInlineWaveformCanvas: View {
    let elapsedMs: Int64
    let audioLevel: CGFloat
    let reduceMotion: Bool

    var body: some View {
        let bars = WalkieSwipeRowMath.computeWaveformBars(
            elapsedMs: elapsedMs,
            audioLevel: audioLevel,
            reduceMotion: reduceMotion
        )
        Canvas { context, size in
            let step = size.width / CGFloat(max(1, bars.count))
            let barW = max(2, step * 0.54)
            for (idx, amp) in bars.enumerated() {
                let h = max(3, size.height * amp)
                let rect = CGRect(
                    x: CGFloat(idx) * step + (step - barW) * 0.5,
                    y: (size.height - h) * 0.5,
                    width: barW,
                    height: h
                )
                context.fill(
                    Path(roundedRect: rect, cornerRadius: barW * 0.5),
                    with: .color(VipiDesign.highlight)
                )
            }
        }
        .accessibilityHidden(true)
    }
}

/// Crisp `1:1` Circular Video Circle (`<= 15s`) viewfinder card with concentric progress ring.
public struct WalkieVideoCircleViewfinderCard: View {
    public let displayName: String
    public let countdown: ExpressCaptureCountdown
    public let captionsEnabled: Bool
    public let transcriptPreview: String
    public var cropSpec: VideoCircleCropSpec = VideoCircleCropSpec()

    public init(
        displayName: String,
        countdown: ExpressCaptureCountdown,
        captionsEnabled: Bool,
        transcriptPreview: String,
        cropSpec: VideoCircleCropSpec = VideoCircleCropSpec()
    ) {
        self.displayName = displayName
        self.countdown = countdown
        self.captionsEnabled = captionsEnabled
        self.transcriptPreview = transcriptPreview
        self.cropSpec = cropSpec
    }

    public var body: some View {
        HStack(spacing: 16) {
            ZStack {
                Circle()
                    .fill(
                        RadialGradient(
                            colors: [VipiDesign.outgoingBubble.opacity(0.78), VipiDesign.spokenFill],
                            center: .center,
                            startRadius: 6,
                            endRadius: 60
                        )
                    )
                    .frame(width: 118, height: 118)
                    .overlay {
                        Image(systemName: "video")
                            .font(.system(size: 28, weight: .medium))
                            .foregroundStyle(VipiDesign.spokenInk)
                    }

                Circle()
                    .stroke(VipiDesign.separator, lineWidth: 3)
                    .frame(width: 128, height: 128)

                Circle()
                    .trim(from: 0, to: countdown.progressFraction)
                    .stroke(
                        VipiDesign.highlight,
                        style: StrokeStyle(lineWidth: 3, lineCap: .round)
                    )
                    .rotationEffect(.degrees(-90))
                    .frame(width: 128, height: 128)
            }

            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: displayName)
                    .font(.headline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(1)

                Text(verbatim: countdown.formattedElapsed)
                    .font(.subheadline.monospacedDigit().weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .lineLimit(1)

                if captionsEnabled && !transcriptPreview.isEmpty {
                    Text(verbatim: transcriptPreview)
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(2)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(
            Text("Instant Video Circle viewfinder, \(Int64(countdown.remainingSecondsCeil)) seconds remaining")
        )
        .accessibilityIdentifier("video-circle-viewfinder")
    }
}

private struct WalkieTriageTrailingTrayView: View {
    let config: ChatRowSwipeConfig
    let onSelect: (TriageActionKind) -> Void

    var body: some View {
        let items = ChatRowSwipeEngine.triageActionsForRow(isGuest: config.isGuest)
        let totalWidth = CGFloat(
            config.isGuest
                ? WalkieFlowPolicy.triageGuestTrayWidthDp
                : WalkieFlowPolicy.triageTrayWidthDp
        )
        let tileWidth = totalWidth / CGFloat(max(1, items.count))

        HStack(spacing: 0) {
            Spacer(minLength: 0)
            ForEach(items, id: \.rawValue) { kind in
                triageButton(kind: kind, width: tileWidth)
            }
        }
    }

    private func triageButton(kind: TriageActionKind, width: CGFloat) -> some View {
        let spec = visuals(for: kind)
        return Button {
            onSelect(kind)
        } label: {
            VStack(spacing: 4) {
                Image(systemName: spec.icon)
                    .font(.subheadline.weight(.semibold))
                Text(spec.title)
                    .font(.caption2.weight(.semibold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }
            .foregroundStyle(spec.fg)
            .frame(width: width)
            .frame(maxHeight: .infinity)
            .background(spec.bg)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func visuals(
        for kind: TriageActionKind
    ) -> (title: LocalizedStringKey, icon: String, bg: Color, fg: Color) {
        switch kind {
        case .pin:
            return (
                config.isPinned ? "Unpin" : "Pin",
                config.isPinned ? "pin.slash.fill" : "pin.fill",
                VipiDesign.highlight,
                VipiDesign.onHighlight
            )
        case .unread:
            return (
                config.isUnread ? "Read" : "Unread",
                config.isUnread ? "envelope.open.fill" : "envelope.badge.fill",
                VipiDesign.practiceFill,
                VipiDesign.practiceInk
            )
        case .mute:
            return (
                config.isMuted ? "Unmute" : "Mute",
                config.isMuted ? "bell.fill" : "bell.slash.fill",
                VipiDesign.subdued,
                VipiDesign.ink
            )
        case .archive:
            return (
                config.isArchived ? "Unarchive" : "Archive",
                config.isArchived ? "tray.and.arrow.up.fill" : "archivebox.fill",
                VipiDesign.focus,
                VipiDesign.onHighlight
            )
        }
    }
}

private struct WalkieRowAccessibilityModifier: ViewModifier {
    let enabled: Bool
    let config: ChatRowSwipeConfig
    let actions: WalkieSwipeRowActions

    func body(content: Content) -> some View {
        if !enabled {
            content
        } else if config.isTrusted && !config.isGuest {
            triageModified(content)
                .accessibilityAction(named: Text("Walkie-talkie")) {
                    actions.onQuickWalkieAction()
                }
                .accessibilityAction(named: Text("Video circle")) {
                    actions.onQuickVideoCircleAction()
                }
        } else {
            triageModified(content)
        }
    }

    @ViewBuilder
    private func triageModified(_ content: Content) -> some View {
        let unreadKey: LocalizedStringKey = config.isUnread ? "Mark read" : "Mark unread"
        let muteKey: LocalizedStringKey = config.isMuted ? "Unmute" : "Mute"
        if config.isGuest {
            content
                .accessibilityAction(named: Text(unreadKey)) { actions.onTriageAction(.unread) }
                .accessibilityAction(named: Text(muteKey)) { actions.onTriageAction(.mute) }
        } else {
            let pinKey: LocalizedStringKey = config.isPinned ? "Unpin" : "Pin"
            let archiveKey: LocalizedStringKey = config.isArchived ? "Unarchive" : "Archive"
            content
                .accessibilityAction(named: Text(pinKey)) { actions.onTriageAction(.pin) }
                .accessibilityAction(named: Text(unreadKey)) { actions.onTriageAction(.unread) }
                .accessibilityAction(named: Text(muteKey)) { actions.onTriageAction(.mute) }
                .accessibilityAction(named: Text(archiveKey)) { actions.onTriageAction(.archive) }
        }
    }
}
