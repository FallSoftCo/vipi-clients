import SwiftUI
import VipiCore

/// Pure geometry, gesture thresholds, studio waveform math, and copy policy for the edge-to-edge
/// recessed under-chat whole-group Walkie layer anchored flush between `conversationScroll` and
/// `conversationFooter`. ZERO rounded corners, ZERO side margins, ZERO floating pill/capsule,
/// ZERO circular orb, ZERO modal `.sheet`, ZERO drag bar or chevron, and ZERO member chips.
enum GroupWalkieInlinePolicy: Sendable {
    static let collapsedHeightPt: CGFloat = 24
    static let expandedHeightPt: CGFloat = 96
    static let cornerRadiusPt: CGFloat = 0
    static let waveformBarCount: Int = 96
    static let waveformHairlineWidthPt: CGFloat = 1.5
    static let playheadPositionFraction: CGFloat = 0.72
    static let topInnerShadowHeightPt: CGFloat = 12
    static let pullUpHoldThresholdPt: CGFloat = 44
    static let pullUpHoldDwellSeconds: TimeInterval = 0.20
    static let tapVsHoldThresholdSeconds: TimeInterval = 0.24
    static let maxInteractiveLiftPt: CGFloat = 72
    static let quietBaselineFloor: CGFloat = 0.045

    static func resolvedPeekLiftPt(
        overscrollPastBottomPt: CGFloat,
        isPullUpRecording: Bool,
        isExpandedOrActive: Bool
    ) -> CGFloat {
        if isPullUpRecording {
            return maxInteractiveLiftPt
        }
        if isExpandedOrActive {
            return 0
        }
        guard overscrollPastBottomPt.isFinite, overscrollPastBottomPt > 0 else { return 0 }
        return min(maxInteractiveLiftPt, overscrollPastBottomPt * 0.92)
    }

    static func resolvedReservedBottomPt(
        isVisible: Bool,
        isExpandedOrActive: Bool,
        isPullUpRecording: Bool
    ) -> CGFloat {
        guard isVisible else { return 0 }
        if isPullUpRecording {
            return collapsedHeightPt
        }
        return isExpandedOrActive ? expandedHeightPt : collapsedHeightPt
    }

    static func resolvedLayerHeightPt(
        isExpandedOrActive: Bool,
        isPullUpRecording: Bool,
        overscrollPastBottomPt: CGFloat
    ) -> CGFloat {
        if isExpandedOrActive || isPullUpRecording {
            return expandedHeightPt
        }
        let lift = resolvedPeekLiftPt(
            overscrollPastBottomPt: overscrollPastBottomPt,
            isPullUpRecording: false,
            isExpandedOrActive: false
        )
        return min(expandedHeightPt, collapsedHeightPt + lift)
    }

    static func playheadBarIndex(barCount: Int = waveformBarCount) -> Int {
        guard barCount > 1 else { return 0 }
        let raw = (CGFloat(barCount - 1) * playheadPositionFraction).rounded()
        return min(barCount - 1, max(0, Int(raw)))
    }

    /// Low-friction pull-up-and-hold trigger while the user holds past the bottom overscroll
    /// threshold inside the group message stream.
    static func shouldActivateFromPullUpHold(
        pullPastBottomPt: CGFloat,
        holdDurationSeconds: TimeInterval,
        isFingerHeld: Bool,
        isAlreadyRecording: Bool
    ) -> Bool {
        guard isFingerHeld, !isAlreadyRecording,
            pullPastBottomPt.isFinite, holdDurationSeconds.isFinite
        else { return false }
        return pullPastBottomPt >= pullUpHoldThresholdPt
            && holdDurationSeconds >= pullUpHoldDwellSeconds
    }

    /// Quick taps (`< 0.24s`) anywhere across the recessed layer latch hands-free recording;
    /// longer press-and-hold (`>= 0.24s`) sends immediately on release; tapping while hands-free
    /// stops and sends.
    static func shouldToggleHandsFreeOnRelease(
        heldSeconds: TimeInterval,
        startedRecordingOnThisPress: Bool,
        wasHandsFreeBeforePress: Bool
    ) -> Bool {
        guard startedRecordingOnThisPress, !wasHandsFreeBeforePress, heldSeconds.isFinite else {
            return false
        }
        return heldSeconds < tapVsHoldThresholdSeconds
    }

    /// Produces `barCount` studio hairline amplitudes in `0.03...1.0` spanning edge-to-edge.
    /// During `.recording`, history scrolls right-to-left out of `playheadBarIndex`, while slots
    /// ahead of the playhead stay delicate dotted baseline ticks (`0.035...0.055`).
    static func resolveBannerWaveformBars(
        barCount: Int = waveformBarCount,
        phase: WalkiePipelinePhase,
        liveHistory: [Double],
        liveLevel: Double,
        incomingActive: Bool,
        animationPhase: Double
    ) -> [CGFloat] {
        guard barCount > 0 else { return [] }
        let safePhase = animationPhase.isFinite ? animationPhase : 0
        let safeLevel = WalkieAudioRules.clampMeterLevel(liveLevel)
        let playheadIdx = playheadBarIndex(barCount: barCount)

        switch phase {
        case .recording:
            let recordedCapacity = playheadIdx + 1
            let tail = Array(liveHistory.suffix(recordedCapacity))
            let padCount = max(0, recordedCapacity - tail.count)
            return (0..<barCount).map { idx in
                if idx > playheadIdx {
                    // Dotted baseline ahead of the live studio playhead (Apple Notes / Journal).
                    return 0.04
                }
                let rawSample: Double
                if idx < padCount {
                    rawSample = idx == playheadIdx ? safeLevel : 0
                } else {
                    let historySample = WalkieAudioRules.clampMeterLevel(tail[idx - padCount])
                    rawSample = idx == playheadIdx ? max(historySample, safeLevel) : historySample
                }
                guard rawSample > 0.015 else {
                    let micro = 0.04 + 0.015 * abs(sin(Double(idx) * 0.72 + safePhase * 2.2))
                    return CGFloat(micro)
                }
                // High-dynamic-range perceptual curve for razor-fine spoken peaks (2pt -> 44pt).
                let shaped = pow(rawSample, 0.76)
                let harmonic = 0.88 + 0.12 * abs(sin(Double(idx) * 1.15 + safePhase * 3.1))
                return CGFloat(min(1.0, max(0.08, 0.06 + shaped * 0.94 * harmonic)))
            }
        case .encrypting:
            return (0..<barCount).map { idx in
                let u = barCount > 1 ? Double(idx) / Double(barCount - 1) : 0.5
                let sweep = 0.5 + 0.5 * sin(u * .pi * 5.0 - safePhase * 4.4)
                return CGFloat(min(0.42, max(0.04, 0.05 + sweep * 0.28)))
            }
        case .idle, .sent, .failed:
            if incomingActive && phase == .idle {
                return (0..<barCount).map { idx in
                    let u = barCount > 1 ? Double(idx) / Double(barCount - 1) : 0.5
                    let syllabic = 0.30 + 0.70 * abs(sin(u * .pi * 6.5 - safePhase * 2.1))
                    let carrier = 0.40 + 0.60 * abs(sin(u * .pi * 17.0 + safePhase * 4.8))
                    let window = 0.28 + 0.72 * sin(u * .pi)
                    return CGFloat(min(0.92, max(0.05, 0.05 + syllabic * carrier * window * 0.78)))
                }
            }
            return (0..<barCount).map { idx in
                let u = barCount > 1 ? Double(idx) / Double(barCount - 1) : 0.5
                let envelope = 0.18 + 0.82 * sin(u * .pi)
                let breathe = 0.55 + 0.45 * sin(safePhase * 1.35 + u * .pi * 2.0)
                let texture = abs(sin(u * .pi * 11.5 + 0.35))
                return CGFloat(min(0.20, max(0.035, 0.04 + envelope * texture * breathe * 0.11)))
            }
        }
    }

    static func formattedElapsed(seconds: Double) -> String {
        let clamped = seconds.isFinite ? max(0, Int(seconds.rounded(.down))) : 0
        return String(format: "%d:%02d", clamped / 60, clamped % 60)
    }

    static func liveSpeakerBadge(
        isRecording: Bool,
        incomingSpeakerName: String?
    ) -> (text: String, isLive: Bool)? {
        if isRecording {
            return (String(localized: "Live · talking to group"), true)
        }
        let incoming = (incomingSpeakerName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if !incoming.isEmpty {
            return (String(format: String(localized: "%1$@ is talking"), incoming), true)
        }
        return nil
    }

    static func bannerStatusLine(
        phase: WalkiePipelinePhase,
        elapsedSeconds: Double,
        incomingSpeakerName: String?,
        isHandsFree: Bool,
        lastError: String?
    ) -> String {
        switch phase {
        case .recording:
            let elapsed = formattedElapsed(seconds: elapsedSeconds)
            if isHandsFree {
                return String(format: String(localized: "Live · %1$@ · Tap to send"), elapsed)
            }
            return String(format: String(localized: "Live · %1$@"), elapsed)
        case .encrypting:
            return String(localized: "Sending…")
        case .sent:
            return String(localized: "Sent to group")
        case .failed:
            let err = (lastError ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return err.isEmpty ? String(localized: "Couldn’t send walkie.") : err
        case .idle:
            let incoming = (incomingSpeakerName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            if !incoming.isEmpty {
                return String(format: String(localized: "%1$@ is talking"), incoming)
            }
            return String(localized: "Tap or hold anywhere")
        }
    }

    static func studioHintLabel(
        phase: WalkiePipelinePhase,
        incomingSpeakerName: String?,
        isHandsFree: Bool,
        lastError: String?
    ) -> String {
        switch phase {
        case .recording:
            return isHandsFree
                ? String(localized: "Tap to send")
                : String(localized: "Release to send")
        case .encrypting:
            return String(localized: "Sending…")
        case .sent:
            return String(localized: "Sent to group")
        case .failed:
            let err = (lastError ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return err.isEmpty ? String(localized: "Couldn’t send walkie.") : err
        case .idle:
            let incoming = (incomingSpeakerName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            if !incoming.isEmpty {
                return String(format: String(localized: "%1$@ is talking"), incoming)
            }
            return String(localized: "Tap or hold anywhere")
        }
    }
}

/// Edge-to-edge recessed under-chat whole-group Walkie studio bay anchored flush between
/// `conversationScroll` and `conversationFooter`. Sharp `0pt` corners, `0pt` side margins,
/// downward inner overhang shadow from the bottom edge of the chat, and a high-density `96`-line
/// studio waveform with a live playhead needle (inspired by `[untitled]`, Apple Notes, Journal,
/// `stoic.`, and ChatGPT Voice).
struct GroupWalkieUnderLayerView: View {
    let group: GroupSnapshot
    let groups: GroupsSession
    let chat: ChatSession
    @Binding var isExpanded: Bool
    var pullUpRecording: Bool = false
    var overscrollPastBottomPt: CGFloat = 0
    var cancelSignal: Int = 0
    var incomingSpeakerName: String? = nil
    var onBeforeExpand: (() -> Void)? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.colorScheme) private var colorScheme
    @State private var pipeline = WalkieAudioPipeline()
    @State private var isPressActive = false
    @State private var touchDownAt: Date?
    @State private var startedRecordingOnThisPress = false
    @State private var isHandsFreeRecording = false
    @State private var pullUpHoldActive = false
    @State private var isCommitting = false
    @State private var collapseAfterSendTask: Task<Void, Never>?
    @GestureState private var layerPressed = false

    private var isDark: Bool { colorScheme == .dark }

    private var baseSurfaceColor: Color {
        isDark
            ? Color(red: 24 / 255.0, green: 19 / 255.0, blue: 23 / 255.0)
            : Color(red: 234 / 255.0, green: 224 / 255.0, blue: 212 / 255.0)
    }

    private var terracottaCrimson: Color {
        isDark
            ? Color(red: 0.90, green: 0.37, blue: 0.29)
            : Color(red: 0.64, green: 0.19, blue: 0.15)
    }

    private var studioJade: Color {
        isDark
            ? Color(red: 0.34, green: 0.78, blue: 0.69)
            : Color(red: 0.10, green: 0.39, blue: 0.34)
    }

    private var inkPrimary: Color {
        isDark
            ? Color(red: 0.95, green: 0.91, blue: 0.87)
            : Color(red: 0.19, green: 0.14, blue: 0.12)
    }

    private var inkMuted: Color {
        isDark
            ? Color(red: 0.72, green: 0.66, blue: 0.63)
            : Color(red: 0.43, green: 0.36, blue: 0.32)
    }

    private var incomingActive: Bool {
        !(incomingSpeakerName ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var isActivePhase: Bool {
        pipeline.phase == .recording
            || pipeline.phase == .encrypting
            || pipeline.phase == .sent
            || pipeline.phase == .failed
    }

    private var isExpandedOrActive: Bool {
        isExpanded || isActivePhase || incomingActive
    }

    private var shouldAnimateWave: Bool {
        scenePhase == .active
            && !reduceMotion
            && (pipeline.isRecording || pipeline.phase == .encrypting || incomingActive)
    }

    private var currentStatusLine: String {
        GroupWalkieInlinePolicy.bannerStatusLine(
            phase: pipeline.phase,
            elapsedSeconds: pipeline.elapsedSeconds,
            incomingSpeakerName: incomingSpeakerName,
            isHandsFree: isHandsFreeRecording,
            lastError: pipeline.lastError
        )
    }

    private var currentHintLabel: String {
        GroupWalkieInlinePolicy.studioHintLabel(
            phase: pipeline.phase,
            incomingSpeakerName: incomingSpeakerName,
            isHandsFree: isHandsFreeRecording,
            lastError: pipeline.lastError
        )
    }

    private var accessibilityTitle: String {
        if pipeline.isRecording {
            return String(localized: "Stop and send Walkie")
        }
        if incomingActive {
            return currentStatusLine
        }
        return String(localized: "Tap or hold to talk to group")
    }

    var body: some View {
        let isRecording = pipeline.isRecording
        let isSending = pipeline.phase == .encrypting
        let layerHeight = GroupWalkieInlinePolicy.resolvedLayerHeightPt(
            isExpandedOrActive: isExpandedOrActive,
            isPullUpRecording: pullUpRecording,
            overscrollPastBottomPt: overscrollPastBottomPt
        )
        let isShowingStudioDeck =
            isExpandedOrActive
            || pullUpRecording
            || layerHeight > GroupWalkieInlinePolicy.collapsedHeightPt + 14

        TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !shouldAnimateWave)) { context in
            let animPhase = shouldAnimateWave ? context.date.timeIntervalSinceReferenceDate : 0
            let bars = GroupWalkieInlinePolicy.resolveBannerWaveformBars(
                barCount: GroupWalkieInlinePolicy.waveformBarCount,
                phase: pipeline.phase,
                liveHistory: pipeline.levelHistory,
                liveLevel: pipeline.liveLevel,
                incomingActive: incomingActive,
                animationPhase: animPhase
            )
            underLayerSurface(
                bars: bars,
                isRecording: isRecording,
                isSending: isSending,
                isShowingStudioDeck: isShowingStudioDeck,
                layerHeight: layerHeight,
                animPhase: animPhase
            )
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isExpandedOrActive)
        .animation(reduceMotion ? nil : .easeOut(duration: 0.12), value: isPressActive)
        .highPriorityGesture(underLayerGesture)
        .onChange(of: layerPressed) { wasPressed, isPressed in
            guard wasPressed && !isPressed else { return }
            let savedDown = touchDownAt
            Task { @MainActor in
                await Task.yield()
                guard isPressActive, touchDownAt == savedDown, !layerPressed else { return }
                isPressActive = false
                touchDownAt = nil
                if startedRecordingOnThisPress && !isHandsFreeRecording && !pullUpHoldActive {
                    startedRecordingOnThisPress = false
                    resetCaptureState()
                }
            }
        }
        .onChange(of: pullUpRecording) { _, active in
            if active {
                guard !pipeline.isRecording && !isCommitting else { return }
                pullUpHoldActive = true
                isHandsFreeRecording = false
                startRecording()
            } else if pullUpHoldActive {
                pullUpHoldActive = false
                commitCurrentRecording()
            }
        }
        .onChange(of: cancelSignal) { _, _ in
            resetCaptureState()
        }
        .onChange(of: pipeline.phase) { _, nextPhase in
            handlePhaseChanged(nextPhase)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active {
                resetCaptureState()
            }
        }
        .onDisappear {
            collapseAfterSendTask?.cancel()
            collapseAfterSendTask = nil
            resetCaptureState()
        }
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isButton)
        .accessibilityLabel(accessibilityTitle)
        .accessibilityValue(currentStatusLine)
        .accessibilityAction {
            if pipeline.isRecording {
                commitCurrentRecording()
            } else {
                isHandsFreeRecording = true
                startRecording()
            }
        }
        .accessibilityIdentifier("group-walkie-banner")
    }

    private func handlePhaseChanged(_ nextPhase: WalkiePipelinePhase) {
        switch nextPhase {
        case .sent:
            collapseAfterSendTask?.cancel()
            collapseAfterSendTask = Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(750))
                guard !Task.isCancelled, !isPressActive, !pipeline.isRecording else { return }
                isExpanded = false
            }
        case .failed:
            isHandsFreeRecording = false
            pullUpHoldActive = false
            isCommitting = false
            collapseAfterSendTask?.cancel()
            collapseAfterSendTask = Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(1_400))
                guard !Task.isCancelled, !isPressActive, !pipeline.isRecording else { return }
                isExpanded = false
            }
        case .idle:
            if !isPressActive && !isCommitting && !pullUpHoldActive {
                isHandsFreeRecording = false
                collapseAfterSendTask?.cancel()
                collapseAfterSendTask = nil
                isExpanded = false
            }
        default:
            collapseAfterSendTask?.cancel()
            collapseAfterSendTask = nil
        }
    }

    private var underLayerGesture: some Gesture {
        DragGesture(minimumDistance: 0)
            .updating($layerPressed) { _, state, _ in
                state = true
            }
            .onChanged { _ in
                guard !isPressActive else { return }
                isPressActive = true
                touchDownAt = Date()
                if !pipeline.isRecording && !isHandsFreeRecording && !isCommitting {
                    startedRecordingOnThisPress = true
                    startRecording()
                } else {
                    startedRecordingOnThisPress = false
                }
            }
            .onEnded { _ in
                let heldSeconds = touchDownAt.map { Date().timeIntervalSince($0) } ?? 0
                let didStart = startedRecordingOnThisPress
                let wasHandsFree = isHandsFreeRecording
                isPressActive = false
                touchDownAt = nil
                startedRecordingOnThisPress = false

                if GroupWalkieInlinePolicy.shouldToggleHandsFreeOnRelease(
                    heldSeconds: heldSeconds,
                    startedRecordingOnThisPress: didStart,
                    wasHandsFreeBeforePress: wasHandsFree
                ) {
                    isHandsFreeRecording = true
                    return
                }
                if pipeline.isRecording || wasHandsFree || pullUpHoldActive {
                    pullUpHoldActive = false
                    commitCurrentRecording()
                }
            }
    }

    private func underLayerSurface(
        bars: [CGFloat],
        isRecording: Bool,
        isSending: Bool,
        isShowingStudioDeck: Bool,
        layerHeight: CGFloat,
        animPhase: Double
    ) -> some View {
        let warmWash: Color =
            isRecording
            ? terracottaCrimson.opacity(isDark ? 0.14 : 0.085)
            : (incomingActive
                ? studioJade.opacity(isDark ? 0.13 : 0.075)
                : (isPressActive ? inkPrimary.opacity(isDark ? 0.05 : 0.04) : Color.clear))
        let topCreaseColor = Color.black.opacity(isDark ? 0.58 : 0.16)
        let bottomCreaseColor =
            isDark ? Color.white.opacity(0.06) : Color.black.opacity(0.08)

        return ZStack {
            Rectangle()
                .fill(baseSurfaceColor)
            Rectangle()
                .fill(warmWash)

            if isShowingStudioDeck {
                expandedDeckContent(
                    bars: bars,
                    isRecording: isRecording,
                    isSending: isSending,
                    animPhase: animPhase
                )
            } else {
                collapsedRevealLip(bars: bars)
            }
        }
        .frame(maxWidth: .infinity)
        .frame(height: layerHeight)
        .clipped()
        // Crisp downward overhang shadow cast by the bottom edge of the chat onto the bay below.
        .overlay(alignment: .top) {
            LinearGradient(
                colors: [
                    Color.black.opacity(isDark ? 0.44 : 0.14),
                    Color.black.opacity(isDark ? 0.14 : 0.04),
                    Color.clear
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .frame(height: GroupWalkieInlinePolicy.topInnerShadowHeightPt)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
        .overlay(alignment: .top) {
            Rectangle()
                .fill(topCreaseColor)
                .frame(height: 0.5)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
        }
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(bottomCreaseColor)
                .frame(height: 0.5)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
        }
        .contentShape(Rectangle())
    }

    private func collapsedRevealLip(bars: [CGFloat]) -> some View {
        HStack(spacing: 10) {
            HStack(spacing: 5) {
                Image(systemName: "mic.fill")
                    .font(.system(size: 9.5, weight: .semibold))
                    .foregroundStyle(inkMuted.opacity(0.9))
                    .accessibilityHidden(true)
                Text(verbatim: currentHintLabel)
                    .font(.system(size: 10.5, weight: .medium))
                    .tracking(0.1)
                    .foregroundStyle(inkMuted)
                    .lineLimit(1)
                    .accessibilityIdentifier("group-walkie-status-line")
            }
            .padding(.leading, 14)
            .fixedSize(horizontal: true, vertical: false)

            studioWaveformCanvas(
                bars: bars,
                isRecording: false,
                isSending: false,
                showsPlayhead: false,
                showsRulerTicks: false,
                maxHairlineHeightPt: 10
            )
            .frame(maxWidth: .infinity)
            .frame(height: 14)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
    }

    private func expandedDeckContent(
        bars: [CGFloat],
        isRecording: Bool,
        isSending: Bool,
        animPhase: Double
    ) -> some View {
        let dotPulse = shouldAnimateWave ? (0.45 + 0.55 * abs(sin(animPhase * 4.4))) : 1.0
        let statusColor: Color =
            switch pipeline.phase {
            case .recording: terracottaCrimson
            case .sent: studioJade
            case .failed: VipiDesign.destructiveText
            case .encrypting: inkMuted
            case .idle: incomingActive ? studioJade : inkMuted
            }

        return VStack(spacing: 0) {
            HStack(spacing: 8) {
                HStack(spacing: 6) {
                    if isSending {
                        ProgressView()
                            .controlSize(.mini)
                            .tint(terracottaCrimson)
                    } else if isRecording || incomingActive {
                        Circle()
                            .fill(isRecording ? terracottaCrimson : studioJade)
                            .frame(width: 6, height: 6)
                            .opacity(dotPulse)
                            .accessibilityHidden(true)
                    } else if pipeline.phase == .sent {
                        Image(systemName: "checkmark")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(studioJade)
                            .accessibilityHidden(true)
                    } else if pipeline.phase == .failed {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(VipiDesign.destructiveText)
                            .accessibilityHidden(true)
                    } else {
                        Image(systemName: "mic.fill")
                            .font(.system(size: 10.5, weight: .semibold))
                            .foregroundStyle(inkMuted)
                            .accessibilityHidden(true)
                    }
                    Text(verbatim: currentHintLabel)
                        .font(.system(size: 11.5, weight: isRecording || incomingActive ? .semibold : .medium))
                        .foregroundStyle(statusColor)
                        .lineLimit(1)
                        .accessibilityIdentifier(
                            (isRecording || incomingActive)
                                ? "group-walkie-live-speaker"
                                : "group-walkie-status-line"
                        )
                }

                Spacer(minLength: 8)

                if isRecording {
                    Text(verbatim: GroupWalkieInlinePolicy.formattedElapsed(seconds: pipeline.elapsedSeconds))
                        .font(.system(size: 12.5, weight: .semibold, design: .monospaced).monospacedDigit())
                        .foregroundStyle(inkPrimary)
                        .accessibilityHidden(true)
                } else {
                    Text(String(localized: "Group"))
                        .font(.system(size: 10, weight: .medium))
                        .tracking(0.6)
                        .textCase(.uppercase)
                        .foregroundStyle(inkMuted.opacity(0.62))
                        .accessibilityHidden(true)
                }
            }
            .padding(.horizontal, 14)
            .padding(.top, 11)
            .padding(.bottom, 4)

            studioWaveformCanvas(
                bars: bars,
                isRecording: isRecording,
                isSending: isSending,
                showsPlayhead: isRecording || isSending,
                showsRulerTicks: true,
                maxHairlineHeightPt: nil
            )
            .frame(maxWidth: .infinity)
            .frame(maxHeight: .infinity)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func studioWaveformCanvas(
        bars: [CGFloat],
        isRecording: Bool,
        isSending: Bool,
        showsPlayhead: Bool,
        showsRulerTicks: Bool,
        maxHairlineHeightPt: CGFloat?
    ) -> some View {
        let recordedColor = isRecording ? terracottaCrimson : (incomingActive ? studioJade : inkMuted)
        let aheadTickColor = inkMuted.opacity(isDark ? 0.34 : 0.36)
        let idleTickColor = inkMuted.opacity(isDark ? 0.42 : 0.44)
        let sendingColor = terracottaCrimson.opacity(isDark ? 0.62 : 0.56)
        let futureRegionWash = Color.black.opacity(isDark ? 0.16 : 0.035)
        let rulerTickColor = inkMuted.opacity(isDark ? 0.22 : 0.24)
        let playheadIdx = GroupWalkieInlinePolicy.playheadBarIndex(barCount: bars.count)

        return Canvas { context, size in
            guard !bars.isEmpty, size.width > 0, size.height > 0 else { return }
            let count = bars.count
            let slotWidth = size.width / CGFloat(count)
            let midY = showsRulerTicks ? (size.height - 6) * 0.5 + 1 : size.height * 0.5
            let usableHeight = max(4, (maxHairlineHeightPt ?? (size.height - (showsRulerTicks ? 12 : 2))))
            let playheadX = CGFloat(playheadIdx) * slotWidth + slotWidth * 0.5

            // Apple Journal subtle tonal region ahead of live playhead.
            if showsPlayhead && playheadX < size.width {
                let aheadRect = CGRect(x: playheadX, y: 0, width: size.width - playheadX, height: size.height)
                context.fill(Path(aheadRect), with: .color(futureRegionWash))
            }

            // Razor-fine 1.5pt edge-to-edge studio hairlines (96 bars, zero chunky sausages).
            let lineWidth = GroupWalkieInlinePolicy.waveformHairlineWidthPt
            let strokeStyle = StrokeStyle(lineWidth: lineWidth, lineCap: .round)

            for (index, rawAmp) in bars.enumerated() {
                let amp = min(1.0, max(0.035, rawAmp))
                let x = CGFloat(index) * slotWidth + slotWidth * 0.5
                let barHeight = max(1.6, usableHeight * amp)
                var line = Path()
                line.move(to: CGPoint(x: x, y: midY - barHeight * 0.5))
                line.addLine(to: CGPoint(x: x, y: midY + barHeight * 0.5))

                let color: Color
                if isRecording {
                    color = index <= playheadIdx ? recordedColor : aheadTickColor
                } else if incomingActive {
                    color = studioJade
                } else if isSending {
                    color = sendingColor
                } else {
                    color = idleTickColor
                }
                context.stroke(line, with: .color(color), style: strokeStyle)
            }

            // Subtle precision studio ruler scale along the bottom seam of the expanded bay.
            if showsRulerTicks {
                let tickSpacing: CGFloat = 24
                let tickCount = Int(size.width / tickSpacing)
                for step in 0...tickCount {
                    let tx = CGFloat(step) * tickSpacing + 12
                    guard tx < size.width else { break }
                    let isMajor = step % 4 == 0
                    let th: CGFloat = isMajor ? 5 : 2.5
                    var tick = Path()
                    tick.move(to: CGPoint(x: tx, y: size.height - th))
                    tick.addLine(to: CGPoint(x: tx, y: size.height))
                    context.stroke(tick, with: .color(rulerTickColor), lineWidth: 0.6)
                }
            }

            // Crisp 1pt vertical playhead needle with subtle circular dot terminals (~72% width).
            if showsPlayhead {
                var needle = Path()
                needle.move(to: CGPoint(x: playheadX, y: 2))
                needle.addLine(to: CGPoint(x: playheadX, y: size.height - 2))
                context.stroke(needle, with: .color(terracottaCrimson), lineWidth: 1.0)

                let dotSize: CGFloat = 4.5
                let topDot = CGRect(
                    x: playheadX - dotSize * 0.5, y: 0, width: dotSize, height: dotSize
                )
                let bottomDot = CGRect(
                    x: playheadX - dotSize * 0.5, y: size.height - dotSize, width: dotSize, height: dotSize
                )
                context.fill(Path(ellipseIn: topDot), with: .color(terracottaCrimson))
                context.fill(Path(ellipseIn: bottomDot), with: .color(terracottaCrimson))
            }
        }
        .accessibilityHidden(true)
    }

    private func startRecording() {
        collapseAfterSendTask?.cancel()
        collapseAfterSendTask = nil
        onBeforeExpand?()
        isCommitting = false
        isExpanded = true
        VipiHaptics.voiceRecordStart()
        pipeline.begin(target: .group(group.id), threadKey: group.id.uuidString.lowercased())
    }

    private func commitCurrentRecording() {
        guard !isCommitting else { return }
        isCommitting = true
        isHandsFreeRecording = false
        pullUpHoldActive = false
        pipeline.commitAndSend(
            chat: chat,
            groups: groups,
            fallbackTarget: .group(group.id)
        ) { ok in
            isCommitting = false
            if !ok && pipeline.phase != .failed {
                isExpanded = false
            }
        }
    }

    private func resetCaptureState() {
        collapseAfterSendTask?.cancel()
        collapseAfterSendTask = nil
        isPressActive = false
        touchDownAt = nil
        startedRecordingOnThisPress = false
        isHandsFreeRecording = false
        pullUpHoldActive = false
        isCommitting = false
        isExpanded = false
        pipeline.cancel()
    }
}
