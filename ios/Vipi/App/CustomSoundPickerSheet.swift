import SwiftUI
import UIKit
import VipiCore

/// Settings screen for Phase 3 Recordable Custom Notification Sounds:
/// global sovereignty policy (locked default `allowTrustedFriends`), outgoing 1:1 `message`
/// sound, and distinct `call_me` knock sound.
struct CustomSoundSettingsView: View {
    private struct SlotPickerItem: Identifiable {
        let slot: CustomSoundSlot
        var id: String { slot.rawValue }
    }

    let chat: ChatSession

    @State private var globalPolicy: CustomSoundGlobalPolicy = CustomSoundsPolicy.defaultGlobalPolicy
    @State private var activeSlotPicker: SlotPickerItem? = nil
    @State private var saveError = false

    var body: some View {
        Form {
            sovereigntySection
            ownSoundsSection
            if saveError {
                Section {
                    Text("Couldn’t save this change. Try again.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.destructiveText)
                }
            }
        }
        .navigationTitle("Notification sounds")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear(perform: loadPolicy)
        .sheet(item: $activeSlotPicker) { item in
            CustomSoundPickerSheet(chat: chat, mode: .ownSlot(item.slot))
        }
    }

    private var sovereigntySection: some View {
        Section {
            Picker("Friends’ notification sounds", selection: $globalPolicy) {
                Text("Allow trusted friends").tag(CustomSoundGlobalPolicy.allowTrustedFriends)
                Text("Ask per friend").tag(CustomSoundGlobalPolicy.askPerFriend)
                Text("Always use my default").tag(CustomSoundGlobalPolicy.alwaysDefault)
            }
            .onChange(of: globalPolicy) { _, next in
                do {
                    try chat.setCustomSoundGlobalPolicy(next)
                    saveError = false
                } catch {
                    saveError = true
                }
            }
            .accessibilityIdentifier("custom-sounds-global-policy")
        } footer: {
            Text(
                "Trusted friends’ chimes are softly leveled and automatically silenced during downtime, quiet hours, bursts, or message requests."
            )
        }
    }

    private var ownSoundsSection: some View {
        Section {
            slotRow(
                title: String(localized: "Message sound"),
                symbol: "waveform",
                slot: .message,
                identifier: "custom-sounds-slot-message"
            )
            slotRow(
                title: String(localized: "Call Me knock sound"),
                symbol: "phone.arrow.up.right",
                slot: .callMe,
                identifier: "custom-sounds-slot-call-me"
            )
        } header: {
            Text("My sounds")
        } footer: {
            Text("Live voice calls always keep your full ringtone.")
        }
    }

    private func slotRow(
        title: String,
        symbol: String,
        slot: CustomSoundSlot,
        identifier: String
    ) -> some View {
        let summary = CustomSoundLabels.summary(for: chat.ownCustomSound(slot: slot)?.wire)
        return Button {
            activeSlotPicker = SlotPickerItem(slot: slot)
        } label: {
            LabeledContent {
                Text(summary).foregroundStyle(VipiDesign.secondary)
            } label: {
                Label(title, systemImage: symbol).foregroundStyle(VipiDesign.ink)
            }
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(identifier)
    }

    private func loadPolicy() {
        globalPolicy = chat.customSoundGlobalPolicy()
    }
}

enum CustomSoundLabels {
    static func summary(for wire: NotificationSoundWirePayload?) -> String {
        guard let wire, !wire.removed else {
            return String(localized: "Default")
        }
        if let presetRaw = wire.preset, let preset = CustomSoundPreset(rawValue: presetRaw) {
            return preset.localizedTitle
        }
        return String(localized: "Custom recording")
    }

    static func overrideTitle(_ overrideValue: CustomSoundPeerOverride) -> String {
        switch overrideValue {
        case .inherit:
            return String(localized: "Follow my default")
        case .allow:
            return String(localized: "Allow custom sound")
        case .muteCustomUseDefault:
            return String(localized: "Use my default tone")
        case .silent:
            return String(localized: "Silent")
        }
    }
}

/// Unified picker, recorder, inline trimmer, normalized previewer, and receiver override sheet
/// supporting 1:1 own slots (`message`, `call_me`), per-peer controls, and Groups v2 shared sound.
struct CustomSoundPickerSheet: View {
    enum Mode: Equatable, Sendable {
        case ownSlot(CustomSoundSlot)
        case peerControl(peer: UUID, peerName: String)
        case groupSlot(groupID: UUID, groupTitle: String)
    }

    let chat: ChatSession
    let mode: Mode

    @Environment(\.dismiss) private var dismiss
    @State private var engine = CustomSoundAudioEngine()
    @State private var selectedPreset: CustomSoundPreset? = nil
    @State private var peerOverride: CustomSoundPeerOverride = .inherit
    @State private var saving = false
    @State private var errorMessage: String? = nil

    private var canEditSound: Bool {
        switch mode {
        case .ownSlot, .groupSlot:
            return true
        case .peerControl:
            return false
        }
    }

    private var navigationTitleText: String {
        switch mode {
        case .ownSlot(.message):
            return String(localized: "Message sound")
        case .ownSlot(.callMe):
            return String(localized: "Call Me knock sound")
        case .ownSlot(.group):
            return String(localized: "Group notification sound")
        case .peerControl:
            return String(localized: "Notification sound")
        case .groupSlot:
            return String(localized: "Group notification sound")
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                if !canEditSound {
                    peerReceiverSection
                } else {
                    if case .groupSlot = mode {
                        groupReceiverOverrideSection
                    }
                    presetsSection
                    recorderSection
                    if engine.encodedSound != nil {
                        previewAndSaveSection
                    }
                    revertSection
                }
                if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.destructiveText)
                    }
                }
            }
            .navigationTitle(navigationTitleText)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") {
                        engine.stopRecordingAndPreview()
                        dismiss()
                    }
                }
            }
            .onAppear(perform: loadInitialState)
            .onDisappear { engine.stopRecordingAndPreview() }
        }
    }

    @ViewBuilder
    private var peerReceiverSection: some View {
        if case .peerControl(let peer, _) = mode {
            Section {
                Picker("Sound for this chat", selection: $peerOverride) {
                    ForEach(CustomSoundPeerOverride.allCases, id: \.self) { option in
                        Text(CustomSoundLabels.overrideTitle(option)).tag(option)
                    }
                }
                .onChange(of: peerOverride) { _, next in
                    do {
                        try chat.setCustomSoundPeerOverride(next, direct: peer)
                        errorMessage = nil
                    } catch {
                        errorMessage = String(localized: "Couldn’t save this change. Try again.")
                    }
                }
                .accessibilityIdentifier("custom-sound-peer-override")

                if let wire = chat.receivedCustomSound(slot: .message, entityId: peer.uuidString.lowercased()),
                    !wire.removed
                {
                    Button {
                        previewPeerSound(wire: wire, entityId: peer.uuidString.lowercased())
                    } label: {
                        Label(
                            engine.isPlayingPreview
                                ? String(localized: "Stop preview")
                                : String(localized: "Preview their sound"),
                            systemImage: engine.isPlayingPreview ? "stop.fill" : "play.fill"
                        )
                    }
                    .accessibilityIdentifier("custom-sound-preview-peer")
                }
            } footer: {
                Text(
                    "Trusted friends’ chimes are softly leveled and automatically silenced during downtime, quiet hours, bursts, or message requests."
                )
            }
        }
    }

    @ViewBuilder
    private var groupReceiverOverrideSection: some View {
        if case .groupSlot(let groupID, _) = mode {
            Section {
                Picker("Sound for this chat", selection: $peerOverride) {
                    ForEach(CustomSoundPeerOverride.allCases, id: \.self) { option in
                        Text(CustomSoundLabels.overrideTitle(option)).tag(option)
                    }
                }
                .onChange(of: peerOverride) { _, next in
                    do {
                        try chat.setCustomSoundGroupOverride(next, groupID: groupID)
                        errorMessage = nil
                    } catch {
                        errorMessage = String(localized: "Couldn’t save this change. Try again.")
                    }
                }
                .accessibilityIdentifier("custom-sound-group-override")
            } footer: {
                Text("One shared sound for this group. Individual members’ personal chimes never play here.")
            }
        }
    }

    private var presetsSection: some View {
        Section {
            ForEach(CustomSoundPreset.allCases) { preset in
                Button {
                    selectedPreset = preset
                    errorMessage = nil
                    Task {
                        await engine.selectPreset(preset)
                        engine.playPreview()
                    }
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: preset.systemImage)
                            .foregroundStyle(VipiDesign.highlight)
                            .frame(width: 24)
                        Text(preset.localizedTitle)
                            .foregroundStyle(VipiDesign.ink)
                        Spacer()
                        if selectedPreset == preset {
                            Image(systemName: "checkmark")
                                .foregroundStyle(VipiDesign.highlight)
                        }
                    }
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("custom-sound-preset-\(preset.rawValue)")
            }
        } header: {
            Text("Built-in presets")
        }
    }

    private var recorderSection: some View {
        Section {
            HStack(spacing: 12) {
                Button {
                    selectedPreset = nil
                    errorMessage = nil
                    if engine.phase == .recording {
                        engine.stopRecording()
                    } else {
                        Task { await engine.startRecording() }
                    }
                } label: {
                    Label(
                        engine.phase == .recording
                            ? String(localized: "Stop recording")
                            : String(localized: "Record chime (up to 5s)"),
                        systemImage: engine.phase == .recording ? "stop.circle.fill" : "mic.circle.fill"
                    )
                    .foregroundStyle(
                        engine.phase == .recording ? VipiDesign.destructiveText : VipiDesign.highlight
                    )
                }
                .disabled(saving)
                .accessibilityIdentifier("custom-sound-record-button")
                Spacer()
                if engine.phase == .recording {
                    Text(String(format: "%.1fs", engine.elapsedSeconds))
                        .font(.footnote.monospacedDigit())
                        .foregroundStyle(VipiDesign.secondary)
                }
            }

            if !engine.meterSamples.isEmpty {
                CustomSoundWaveformStrip(samples: engine.meterSamples)
                    .frame(height: 36)
                    .padding(.vertical, 4)
            }

            if engine.phase == .denied {
                Text("Microphone access is off. Turn it on in Settings to record a custom sound.")
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
            } else if case .failed(let reason) = engine.phase {
                Text(reason)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.destructiveText)
            }

            if engine.encodedSound != nil, selectedPreset == nil, engine.rawDurationSeconds > 0.3 {
                trimControls
            }
        } header: {
            Text("Record your own")
        } footer: {
            Text("All sounds are mastered to a calm level with a gentle fade-in before encryption.")
        }
    }

    private var trimControls: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Trim")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
            HStack {
                Text("Start")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                Slider(
                    value: Binding(
                        get: { engine.trimStartSeconds },
                        set: { next in
                            engine.trimStartSeconds = min(next, max(0, engine.trimEndSeconds - 0.15))
                        }
                    ),
                    in: 0...max(0.2, engine.rawDurationSeconds),
                    onEditingChanged: { editing in
                        if !editing { Task { await engine.applyTrim() } }
                    }
                )
            }
            HStack {
                Text("End")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                Slider(
                    value: Binding(
                        get: { engine.trimEndSeconds },
                        set: { next in
                            let minEnd = min(engine.rawDurationSeconds, engine.trimStartSeconds + 0.15)
                            engine.trimEndSeconds = max(next, minEnd)
                        }
                    ),
                    in: 0...max(0.2, engine.rawDurationSeconds),
                    onEditingChanged: { editing in
                        if !editing { Task { await engine.applyTrim() } }
                    }
                )
            }
        }
    }

    private var previewAndSaveSection: some View {
        Section {
            Button {
                if engine.isPlayingPreview {
                    engine.stopPreview()
                } else {
                    engine.playPreview()
                }
            } label: {
                Label(
                    engine.isPlayingPreview
                        ? String(localized: "Stop preview")
                        : String(localized: "Preview normalized sound"),
                    systemImage: engine.isPlayingPreview ? "stop.fill" : "play.fill"
                )
            }
            .accessibilityIdentifier("custom-sound-preview-button")

            Button {
                saveActiveSound()
            } label: {
                HStack {
                    Text("Save sound")
                        .fontWeight(.semibold)
                    Spacer()
                    if saving { ProgressView() }
                }
            }
            .disabled(saving || engine.encodedSound == nil)
            .accessibilityIdentifier("custom-sound-save-button")
        }
    }

    private var revertSection: some View {
        Section {
            Button("Revert to default", role: .destructive) {
                revertToDefault()
            }
            .disabled(saving)
            .accessibilityIdentifier("custom-sound-revert-default")
        }
    }

    private func loadInitialState() {
        switch mode {
        case .ownSlot(let slot):
            if let raw = chat.ownCustomSound(slot: slot)?.wire.preset {
                selectedPreset = CustomSoundPreset(rawValue: raw)
            }
        case .peerControl(let peer, _):
            peerOverride = chat.customSoundPeerOverride(direct: peer)
        case .groupSlot(let groupID, _):
            peerOverride = chat.customSoundGroupOverride(groupID: groupID)
            if let raw = chat.ownCustomSound(slot: .group, groupID: groupID)?.wire.preset {
                selectedPreset = CustomSoundPreset(rawValue: raw)
            }
        }
    }

    private func previewPeerSound(wire: NotificationSoundWirePayload, entityId: String) {
        if engine.isPlayingPreview {
            engine.stopPreview()
            return
        }
        if let data = resolveLocalPeerCafData(wire: wire, entityId: entityId) {
            engine.playPreview(cafData: data)
            return
        }
        Task { @MainActor in
            let hydrated = await CustomSoundStore.hydrateReceivedSoundIfNeeded(
                wire: wire, entityId: entityId, chat: chat)
            guard hydrated, let data = resolveLocalPeerCafData(wire: wire, entityId: entityId) else { return }
            engine.playPreview(cafData: data)
        }
    }

    private func resolveLocalPeerCafData(wire: NotificationSoundWirePayload, entityId: String) -> Data? {
        if wire.mimeType == "audio/x-caf",
            let filename = CustomSoundsCore.localCacheFilename(
                slot: wire.slot,
                entityId: entityId,
                soundSha256: wire.sha256,
                platformExtension: "caf"
            ),
            let data = CustomSoundStore.readVerifiedCafData(
                filename: filename,
                expectedSha256: wire.sha256,
                expectedBytes: wire.byteLength
            )
        {
            return data
        }
        if let vault = chat.vault,
            let asset = try? vault.readTransaction({
                try CustomSoundStore.localVerifiedAssetInTransaction(vault, slot: wire.slot, entityId: entityId)
            }),
            asset.sourceSha256 == wire.sha256
        {
            return CustomSoundStore.readVerifiedCafData(
                filename: asset.localFilename,
                expectedSha256: asset.localSha256,
                expectedBytes: asset.localBytes
            )
        }
        return nil
    }

    private func saveActiveSound() {
        guard let encoded = engine.encodedSound else { return }
        let targetSlot: CustomSoundSlot
        let targetGroupID: UUID?
        switch mode {
        case .ownSlot(let slot):
            targetSlot = slot
            targetGroupID = nil
        case .groupSlot(let groupID, _):
            targetSlot = .group
            targetGroupID = groupID
        case .peerControl:
            return
        }
        saving = true
        errorMessage = nil
        Task { @MainActor in
            defer { saving = false }
            do {
                _ = try await CustomSoundStore.saveAndUploadOwnSound(
                    encoded: encoded,
                    slot: targetSlot,
                    groupID: targetGroupID,
                    chat: chat
                )
                engine.stopRecordingAndPreview()
                dismiss()
            } catch {
                errorMessage = String(localized: "Couldn’t save this sound. Try again.")
            }
        }
    }

    private func revertToDefault() {
        guard let vault = chat.vault else { return }
        let targetSlot: CustomSoundSlot
        let targetGroupID: UUID?
        switch mode {
        case .ownSlot(let slot):
            targetSlot = slot
            targetGroupID = nil
        case .groupSlot(let groupID, _):
            targetSlot = .group
            targetGroupID = groupID
        case .peerControl:
            return
        }
        do {
            _ = try CustomSoundStore.resetOwnSound(
                in: vault,
                slot: targetSlot,
                groupID: targetGroupID,
                nowMs: chat.now
            )
            chat.revision += 1
            selectedPreset = nil
            engine.reset()
            dismiss()
        } catch {
            errorMessage = String(localized: "Couldn’t save this change. Try again.")
        }
    }
}

private struct CustomSoundWaveformStrip: View {
    let samples: [Float]

    var body: some View {
        GeometryReader { proxy in
            let count = max(1, samples.count)
            let barSpacing: CGFloat = 2
            let totalSpacing = barSpacing * CGFloat(max(0, count - 1))
            let barWidth = max(2, (proxy.size.width - totalSpacing) / CGFloat(count))
            HStack(alignment: .center, spacing: barSpacing) {
                ForEach(Array(samples.enumerated()), id: \.offset) { _, value in
                    Capsule()
                        .fill(VipiDesign.highlight.opacity(0.85))
                        .frame(
                            width: barWidth,
                            height: max(4, proxy.size.height * CGFloat(min(1, max(0.08, value))))
                        )
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
        }
    }
}
