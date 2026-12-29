import SwiftUI
import VipiCore

/// Subtle, 100% thumb-reachable pull-up radio handle pill docked at the bottom edge of Group Chat.
/// Tapping or dragging upward opens the warm Live Group Walkie Stage without interfering with the
/// message composer or timeline scrolling.
struct GroupWalkiePullUpHandleBar: View {
    let onOpen: () -> Void

    @State private var dragOffset: CGFloat = 0

    var body: some View {
        Button {
            VipiHaptics.selectionChanged()
            onOpen()
        } label: {
            VStack(spacing: 4) {
                Capsule()
                    .fill(VipiDesign.highlight.opacity(0.45))
                    .frame(width: 38, height: 4)
                HStack(spacing: 5) {
                    Image(systemName: "waveform")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(VipiDesign.highlight)
                    Text(String(localized: "Walkie"))
                        .font(.system(size: 11, weight: .semibold, design: .rounded))
                        .foregroundStyle(VipiDesign.secondary)
                }
            }
            .frame(maxWidth: .infinity, minHeight: 44)
            .padding(.top, 4)
            .padding(.bottom, 6)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .simultaneousGesture(
            DragGesture(minimumDistance: 12)
                .onChanged { value in
                    if value.translation.height < 0 {
                        dragOffset = value.translation.height
                    }
                }
                .onEnded { value in
                    if value.translation.height < -24 || value.predictedEndTranslation.height < -60 {
                        VipiHaptics.swipeThresholdArm()
                        onOpen()
                    }
                    dragOffset = 0
                }
        )
        .offset(y: max(-8, dragOffset * 0.15))
        .accessibilityLabel(String(localized: "Open Group Walkie-Talkie"))
        .accessibilityIdentifier("group-walkie-pullup-handle")
    }
}

/// Warm Live Group Walkie Stage sheet rising from the bottom of Group Chat:
/// - **Big Hold-to-Talk Whole-Group Walkie Orb** with real golden radio wave rings pulsing outward
///   driven by live mic amplitude via `WalkieAudioPipeline`.
/// - **Quick Participant Whisper Chips** right above your thumb: hold any group member chip to send
///   a direct 1:1 E2EE voice walkie straight to them!
struct GroupWalkieStageSheet: View {
    let group: GroupSnapshot
    let groups: GroupsSession
    let chat: ChatSession
    let onDismiss: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var pipeline = WalkieAudioPipeline()
    @State private var activeHoldLabel: String?
    @State private var isHoldingWholeGroup = false
    @State private var holdingMemberID: UUID?
    @GestureState private var orbPressed = false
    @GestureState private var pressedWhisperMemberID: UUID? = nil

    private let warmGold = Color(red: 0.945, green: 0.722, blue: 0.412)
    private let terracotta = Color(red: 0.769, green: 0.333, blue: 0.247)

    private var otherMembers: [GroupMember] {
        group.members.filter { member in
            member.id != groups.account && !chat.blockedPeers.contains(member.id)
        }
    }

    var body: some View {
        GeometryReader { proxy in
            let isCompactHeight = proxy.size.height < 540
            let orbDiameter: CGFloat = isCompactHeight ? 136 : 152
            let orbFrameHeight: CGFloat = isCompactHeight ? 176 : 220
            let stackSpacing: CGFloat = isCompactHeight ? 10 : 18
            ScrollView(showsIndicators: false) {
                VStack(spacing: stackSpacing) {
                    Capsule()
                        .fill(VipiDesign.outline.opacity(0.6))
                        .frame(width: 40, height: 4)
                        .padding(.top, isCompactHeight ? 8 : 10)

                    headerRow

                    Spacer(minLength: isCompactHeight ? 0 : 4)

                    wholeGroupWalkieOrb(ringBase: orbDiameter, frameHeight: orbFrameHeight)

                    statusLine

                    Spacer(minLength: isCompactHeight ? 0 : 4)

                    if !otherMembers.isEmpty {
                        whisperMemberStrip
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, isCompactHeight ? 16 : 24)
                .frame(maxWidth: .infinity, minHeight: proxy.size.height)
            }
            .scrollBounceBehavior(.basedOnSize)
            .scrollDisabled(isHoldingWholeGroup || holdingMemberID != nil)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(
            LinearGradient(
                colors: [VipiDesign.canvas, VipiDesign.surface],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()
        )
        .onDisappear {
            pipeline.cancel()
        }
    }

    private var headerRow: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(String(localized: "Group Walkie"))
                    .font(.headline.weight(.bold))
                    .foregroundStyle(VipiDesign.ink)
                Text(verbatim: group.title)
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
            }
            Spacer()
            Button {
                pipeline.cancel()
                onDismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(width: 44, height: 44)
                    .background(VipiDesign.surface, in: Circle())
                    .overlay(Circle().strokeBorder(VipiDesign.outline, lineWidth: 0.8))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(String(localized: "Close"))
        }
    }

    private func wholeGroupWalkieOrb(ringBase: CGFloat, frameHeight: CGFloat) -> some View {
        let level = CGFloat(pipeline.isRecording ? max(0.08, pipeline.liveLevel) : 0)
        let active = pipeline.isRecording && isHoldingWholeGroup
        let iconSize: CGFloat = ringBase < 145 ? 34 : 38

        return ZStack {
            if active && !reduceMotion {
                ForEach(0..<3, id: \.self) { idx in
                    let expand = 1.0 + CGFloat(idx + 1) * (0.14 + level * 0.24)
                    Circle()
                        .stroke(warmGold.opacity(Double(0.45 - Double(idx) * 0.12)), lineWidth: 2.5)
                        .frame(width: ringBase, height: ringBase)
                        .scaleEffect(expand)
                        .animation(.easeOut(duration: 0.14), value: level)
                }
            }

            Circle()
                .fill(
                    RadialGradient(
                        colors: active
                            ? [warmGold, terracotta]
                            : [VipiDesign.highlight.opacity(0.92), terracotta],
                        center: .topLeading,
                        startRadius: 12,
                        endRadius: 96
                    )
                )
                .frame(width: ringBase, height: ringBase)
                .scaleEffect(active ? (1.05 + level * 0.06) : 1.0)
                .shadow(color: terracotta.opacity(active ? 0.42 : 0.24), radius: active ? 22 : 12, y: 6)

            VStack(spacing: 8) {
                Image(systemName: active ? "waveform" : "mic.fill")
                    .font(.system(size: iconSize, weight: .semibold))
                    .foregroundStyle(.white)
                Text(
                    active
                        ? String(format: "%.1fs", pipeline.elapsedSeconds)
                        : String(localized: "Hold to Talk")
                )
                .font(.subheadline.weight(.bold).monospacedDigit())
                .foregroundStyle(.white.opacity(0.96))
            }
        }
        .frame(width: 240, height: frameHeight)
        .contentShape(Circle())
        .highPriorityGesture(
            DragGesture(minimumDistance: 0)
                .updating($orbPressed) { _, state, _ in
                    state = true
                }
                .onChanged { value in
                    guard !isHoldingWholeGroup, holdingMemberID == nil else { return }
                    if value.translation.height < -80 { return }
                    isHoldingWholeGroup = true
                    activeHoldLabel = group.title
                    VipiHaptics.voiceRecordStart()
                    pipeline.begin(target: .group(group.id), threadKey: group.id.uuidString.lowercased())
                }
                .onEnded { value in
                    guard isHoldingWholeGroup else { return }
                    isHoldingWholeGroup = false
                    if value.translation.height < -70 {
                        VipiHaptics.voiceDiscard()
                        pipeline.cancel()
                        activeHoldLabel = nil
                    } else {
                        pipeline.commitAndSend(chat: chat, groups: groups, fallbackTarget: .group(group.id)) { _ in
                            if !pipeline.isRecording { activeHoldLabel = nil }
                        }
                    }
                }
        )
        .onChange(of: orbPressed) { wasPressed, isPressed in
            if wasPressed && !isPressed && isHoldingWholeGroup {
                isHoldingWholeGroup = false
                pipeline.cancel()
                if !pipeline.isRecording { activeHoldLabel = nil }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isButton)
        .accessibilityLabel(String(localized: "Hold to send voice walkie to group"))
        .accessibilityAction {
            if isHoldingWholeGroup || pipeline.isRecording {
                isHoldingWholeGroup = false
                pipeline.commitAndSend(chat: chat, groups: groups, fallbackTarget: .group(group.id)) { _ in
                    if !pipeline.isRecording { activeHoldLabel = nil }
                }
            } else if holdingMemberID == nil {
                isHoldingWholeGroup = true
                activeHoldLabel = group.title
                VipiHaptics.voiceRecordStart()
                pipeline.begin(target: .group(group.id), threadKey: group.id.uuidString.lowercased())
            }
        }
        .accessibilityIdentifier("group-walkie-main-orb")
    }

    @ViewBuilder
    private var statusLine: some View {
        switch pipeline.phase {
        case .recording:
            Text(
                String(
                    format: String(localized: "Talking to %1$@ · release to send"),
                    activeHoldLabel ?? group.title
                )
            )
            .font(.footnote.weight(.medium))
            .foregroundStyle(VipiDesign.highlight)
        case .encrypting:
            HStack(spacing: 6) {
                ProgressView().controlSize(.small)
                Text(String(localized: "Encrypting & transmitting…"))
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
            }
        case .sent:
            Text(String(localized: "Walkie sent"))
                .font(.footnote.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
        case .failed:
            Text(pipeline.lastError ?? String(localized: "Couldn’t send walkie."))
                .font(.footnote.weight(.medium))
                .foregroundStyle(VipiDesign.destructiveText)
                .multilineTextAlignment(.center)
        case .idle:
            Text(
                group.isV2
                    ? String(localized: "Release to transmit live · or hold a chip to whisper 1:1")
                    : String(localized: "Hold a friend chip below to whisper a direct walkie")
            )
            .font(.caption)
            .foregroundStyle(VipiDesign.secondary)
            .multilineTextAlignment(.center)
        }
    }

    private var whisperMemberStrip: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(String(localized: "Whisper 1:1"))
                .font(.caption2.weight(.bold))
                .foregroundStyle(VipiDesign.secondary)
                .textCase(.uppercase)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(otherMembers.prefix(16), id: \.id) { member in
                        let isWhispering = holdingMemberID == member.id && pipeline.isRecording
                        let rawName = member.display_name.trimmingCharacters(in: .whitespacesAndNewlines)
                        let label = rawName.isEmpty ? String(localized: "Member") : rawName
                        let shortName = String(label.split(separator: " ").first ?? Substring(label))

                        HStack(spacing: 8) {
                            ContactAvatar(peer: member.id, name: label, size: 30)
                            Text(verbatim: isWhispering ? String(format: "%.1fs", pipeline.elapsedSeconds) : shortName)
                                .font(.caption.weight(.semibold).monospacedDigit())
                                .foregroundStyle(isWhispering ? .white : VipiDesign.ink)
                                .lineLimit(1)
                        }
                        .padding(.leading, 5)
                        .padding(.trailing, 12)
                        .frame(minHeight: 44)
                        .background(
                            isWhispering ? terracotta : VipiDesign.surface,
                            in: Capsule()
                        )
                        .overlay(
                            Capsule().strokeBorder(
                                isWhispering ? warmGold : VipiDesign.outline,
                                lineWidth: isWhispering ? 1.5 : 0.8
                            )
                        )
                        .contentShape(Capsule())
                        .gesture(
                            LongPressGesture(minimumDuration: 0.15)
                                .sequenced(before: DragGesture(minimumDistance: 0))
                                .updating($pressedWhisperMemberID) { value, state, _ in
                                    if case .second(true, _) = value {
                                        state = member.id
                                    }
                                }
                                .onChanged { value in
                                    guard case .second(true, _) = value,
                                        holdingMemberID == nil, !isHoldingWholeGroup
                                    else { return }
                                    holdingMemberID = member.id
                                    activeHoldLabel = shortName
                                    VipiHaptics.voiceRecordStart()
                                    pipeline.begin(
                                        target: .direct(member.id),
                                        threadKey: member.id.uuidString.lowercased()
                                    )
                                }
                                .onEnded { value in
                                    guard holdingMemberID == member.id else { return }
                                    holdingMemberID = nil
                                    if case .second(true, _) = value {
                                        pipeline.commitAndSend(
                                            chat: chat, groups: groups, fallbackTarget: .direct(member.id)
                                        ) { _ in
                                            if !pipeline.isRecording { activeHoldLabel = nil }
                                        }
                                    } else {
                                        pipeline.cancel()
                                        if !pipeline.isRecording { activeHoldLabel = nil }
                                    }
                                }
                        )
                        .accessibilityAddTraits(.isButton)
                        .accessibilityLabel(String(format: String(localized: "Hold to whisper to %1$@"), label))
                        .accessibilityAction {
                            if holdingMemberID == member.id {
                                holdingMemberID = nil
                                pipeline.commitAndSend(
                                    chat: chat, groups: groups, fallbackTarget: .direct(member.id)
                                ) { _ in
                                    if !pipeline.isRecording { activeHoldLabel = nil }
                                }
                            } else if !isHoldingWholeGroup && holdingMemberID == nil {
                                holdingMemberID = member.id
                                activeHoldLabel = shortName
                                VipiHaptics.voiceRecordStart()
                                pipeline.begin(
                                    target: .direct(member.id),
                                    threadKey: member.id.uuidString.lowercased()
                                )
                            }
                        }
                        .accessibilityIdentifier("group-walkie-whisper-\(member.id.uuidString.lowercased())")
                    }
                }
                .padding(.vertical, 2)
            }
            .onChange(of: pressedWhisperMemberID) { oldId, newId in
                if let oldId, newId == nil, holdingMemberID == oldId {
                    holdingMemberID = nil
                    pipeline.cancel()
                    if !pipeline.isRecording { activeHoldLabel = nil }
                }
            }
        }
    }
}
