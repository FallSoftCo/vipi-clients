import SwiftUI
import UIKit
import VipiCore

/// Warm editorial screen for Recordable Custom Notification Sounds (zero generic `Form`, zero `.sheet` drawer).
struct CustomSoundSettingsView: View {
    private struct SlotPickerItem: Identifiable {
        let slot: CustomSoundSlot
        var id: String { slot.rawValue }
    }

    let chat: ChatSession

    @Environment(\.colorScheme) private var colorScheme
    @State private var globalPolicy: CustomSoundGlobalPolicy = CustomSoundsPolicy.defaultGlobalPolicy
    @State private var activeSlotPicker: SlotPickerItem? = nil
    @State private var saveError = false

    private var colors: MeThemeResolvedColors {
        let theme = MeSpaceStore.activeInstanceOrNull()?.activeTheme ?? .guavaCream
        return theme.resolvedForAppearance(darkMode: colorScheme == .dark, sanctuaryDesaturated: false)
    }

    var body: some View {
        let mirrorVault = MirrorLocalVault.shared
        let identity = mirrorVault.currentOrRandomIdentity()
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                CustomSoundCharacterVignetteView(
                    identity: identity,
                    catalog: mirrorVault.currentCatalog(),
                    pulseState: CustomSoundPulseState.resolve(
                        phase: .idle,
                        isPlayingPreview: false,
                        selectedPreset: nil
                    ),
                    pulseToken: 0,
                    colors: colors
                )

                SpatialEditorialUndergroundCard(colors: colors) {
                    Text("Friends’ notification sounds")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(colors.ink)
                    Picker("Friends’ notification sounds", selection: $globalPolicy) {
                        Text("Allow trusted friends").tag(CustomSoundGlobalPolicy.allowTrustedFriends)
                        Text("Ask per friend").tag(CustomSoundGlobalPolicy.askPerFriend)
                        Text("Always use my default").tag(CustomSoundGlobalPolicy.alwaysDefault)
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: globalPolicy) { _, next in
                        do {
                            try chat.setCustomSoundGlobalPolicy(next)
                            saveError = false
                        } catch {
                            saveError = true
                        }
                    }
                    .accessibilityIdentifier("custom-sounds-global-policy")
                    Text(
                        "Trusted friends’ chimes are softly leveled and automatically silenced during downtime, quiet hours, bursts, or message requests."
                    )
                    .font(.caption)
                    .foregroundStyle(colors.secondaryInk)
                }

                SpatialEditorialUndergroundCard(colors: colors) {
                    Text("My sounds")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(colors.ink)
                    slotRow(
                        title: String(localized: "Message sound"),
                        symbol: "waveform",
                        slot: .message,
                        identifier: "custom-sounds-slot-message"
                    )
                    Divider().overlay(colors.separator)
                    slotRow(
                        title: String(localized: "Call Me knock sound"),
                        symbol: "phone.arrow.up.right",
                        slot: .callMe,
                        identifier: "custom-sounds-slot-call-me"
                    )
                    Text("Live voice calls always keep your full ringtone.")
                        .font(.caption)
                        .foregroundStyle(colors.secondaryInk)
                }

                if saveError {
                    Text("Couldn’t save this change. Try again.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.destructiveText)
                        .padding(.horizontal, 4)
                }
            }
            .padding(.horizontal, 18)
            .padding(.top, 8)
            .padding(.bottom, 32)
        }
        .background(colors.canvas.ignoresSafeArea())
        .navigationTitle("Notification sounds")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear(perform: loadPolicy)
        .fullScreenCover(item: $activeSlotPicker) { item in
            CustomSoundPickerSheet(chat: chat, mode: .ownSlot(item.slot))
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
            VipiHaptics.selectionChanged()
            activeSlotPicker = SlotPickerItem(slot: slot)
        } label: {
            HStack(spacing: 12) {
                StudioTileIconBadge(systemImage: symbol, tint: colors.accentSwatch)
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(colors.ink)
                    Text(verbatim: summary)
                        .font(.caption)
                        .foregroundStyle(colors.accentSwatch)
                }
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(colors.secondaryInk)
            }
            .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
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

/// Full-screen open-canvas Custom Sounds studio featuring the animated Mirror character vignette
/// with concentric sound-wave arcs & floating musical notes, with controls anchored in the lower thumb zone.
struct CustomSoundPickerSheet: View {
    enum Mode: Equatable, Sendable {
        case ownSlot(CustomSoundSlot)
        case peerControl(peer: UUID, peerName: String)
        case groupSlot(groupID: UUID, groupTitle: String)
    }

    let chat: ChatSession
    let mode: Mode

    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme
    @State private var engine = CustomSoundAudioEngine()
    @State private var selectedPreset: CustomSoundPreset? = nil
    @State private var peerOverride: CustomSoundPeerOverride = .inherit
    @State private var saving = false
    @State private var errorMessage: String? = nil
    @State private var pulseToken = 0
    @State private var pulseBurstActive = false
    @State private var burstTask: Task<Void, Never>?

    private var colors: MeThemeResolvedColors {
        let theme = MeSpaceStore.activeInstanceOrNull()?.activeTheme ?? .guavaCream
        return theme.resolvedForAppearance(darkMode: colorScheme == .dark, sanctuaryDesaturated: false)
    }

    private var canEditSound: Bool {
        switch mode {
        case .ownSlot, .groupSlot: true
        case .peerControl: false
        }
    }

    private var headerTitle: String {
        switch mode {
        case .ownSlot(.message): String(localized: "Message sound")
        case .ownSlot(.callMe): String(localized: "Call Me knock")
        case .ownSlot(.group): String(localized: "Group sound")
        case .peerControl(_, let peerName): peerName
        case .groupSlot(_, let groupTitle): groupTitle
        }
    }

    var body: some View {
        let mirrorVault = MirrorLocalVault.shared
        let identity = mirrorVault.currentOrRandomIdentity()
        let pulseState = CustomSoundPulseState.resolve(
            phase: engine.phase,
            isPlayingPreview: engine.isPlayingPreview,
            selectedPreset: selectedPreset,
            pulseBurstActive: pulseBurstActive
        )

        VStack(spacing: 0) {
            topBar
            GeometryReader { proxy in
                ScrollView {
                    VStack(spacing: 16) {
                        CustomSoundCharacterVignetteView(
                            identity: identity,
                            catalog: mirrorVault.currentCatalog(),
                            pulseState: pulseState,
                            pulseToken: pulseToken,
                            colors: colors,
                            meterSamples: engine.meterSamples
                        )
                        .padding(.top, 8)

                        Spacer(minLength: 0)

                        if !canEditSound {
                            peerControlsCard
                        } else {
                            if case .groupSlot = mode {
                                groupOverrideCard
                            }
                            presetsGridCard
                            recorderCard
                            if engine.encodedSound != nil {
                                previewAndSaveCard
                            }
                            revertButton
                        }

                        if let errorMessage {
                            Text(errorMessage)
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(VipiDesign.destructiveText)
                                .multilineTextAlignment(.center)
                                .padding(.horizontal, 12)
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.bottom, 28)
                    .frame(minHeight: proxy.size.height, alignment: .top)
                }
            }
        }
        .background(colors.canvas.ignoresSafeArea())
        .onAppear(perform: loadInitialState)
        .onDisappear {
            burstTask?.cancel()
            engine.stopRecordingAndPreview()
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("custom-sound-fullscreen-studio")
    }

    private var topBar: some View {
        HStack {
            Text(verbatim: headerTitle)
                .font(.system(size: 24, weight: .bold, design: .serif))
                .foregroundStyle(colors.ink)
                .lineLimit(1)
            Spacer()
            Button("Done") {
                VipiHaptics.selectionChanged()
                burstTask?.cancel()
                engine.stopRecordingAndPreview()
                dismiss()
            }
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(colors.accentSwatch)
            .padding(.horizontal, 14)
            .frame(minHeight: 40)
            .background(colors.surface, in: Capsule())
            .overlay(Capsule().strokeBorder(colors.separator, lineWidth: 1))
            .accessibilityIdentifier("custom-sound-done-button")
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 10)
    }

    @ViewBuilder
    private var peerControlsCard: some View {
        if case .peerControl(let peer, _) = mode {
            SpatialEditorialUndergroundCard(colors: colors) {
                Text("Sound for this chat")
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(colors.ink)
                overridePillGrid { next in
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
                        triggerPulseBurst()
                        previewPeerSound(wire: wire, entityId: peer.uuidString.lowercased())
                    } label: {
                        Label(
                            engine.isPlayingPreview
                                ? String(localized: "Stop preview")
                                : String(localized: "Preview their sound"),
                            systemImage: engine.isPlayingPreview ? "stop.fill" : "play.fill"
                        )
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(colors.onAction)
                        .frame(maxWidth: .infinity, minHeight: 50)
                        .background(colors.actionFill, in: Capsule())
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityIdentifier("custom-sound-preview-peer")
                }

                Text(
                    "Trusted friends’ chimes are softly leveled and silenced during downtime, quiet hours, bursts, or message requests."
                )
                .font(.caption)
                .foregroundStyle(colors.secondaryInk)
            }
        }
    }

    @ViewBuilder
    private var groupOverrideCard: some View {
        if case .groupSlot(let groupID, _) = mode {
            SpatialEditorialUndergroundCard(colors: colors) {
                Text("Sound for this group")
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(colors.ink)
                overridePillGrid { next in
                    do {
                        try chat.setCustomSoundGroupOverride(next, groupID: groupID)
                        errorMessage = nil
                    } catch {
                        errorMessage = String(localized: "Couldn’t save this change. Try again.")
                    }
                }
                .accessibilityIdentifier("custom-sound-group-override")
                Text("One shared sound for this group. Individual members’ personal chimes never play here.")
                    .font(.caption)
                    .foregroundStyle(colors.secondaryInk)
            }
        }
    }

    private func overridePillGrid(onSelect: @escaping (CustomSoundPeerOverride) -> Void) -> some View {
        LazyVGrid(
            columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)],
            spacing: 8
        ) {
            ForEach(CustomSoundPeerOverride.allCases, id: \.self) { option in
                let selected = peerOverride == option
                Button {
                    VipiHaptics.selectionChanged()
                    peerOverride = option
                    onSelect(option)
                } label: {
                    Text(CustomSoundLabels.overrideTitle(option))
                        .font(.caption.weight(selected ? .bold : .medium))
                        .foregroundStyle(selected ? colors.onAction : colors.ink)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity, minHeight: 46)
                        .padding(.horizontal, 8)
                        .background(
                            selected ? colors.actionFill : colors.canvas,
                            in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 14, style: .continuous)
                                .strokeBorder(selected ? .clear : colors.separator, lineWidth: 1)
                        )
                }
                .buttonStyle(VipiPressStyle())
            }
        }
    }

    private var presetsGridCard: some View {
        SpatialEditorialUndergroundCard(colors: colors) {
            Text("Built-in chimes")
                .font(.caption.weight(.bold))
                .foregroundStyle(colors.secondaryInk)
            LazyVGrid(
                columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)],
                spacing: 10
            ) {
                ForEach(CustomSoundPreset.allCases) { preset in
                    let selected = selectedPreset == preset
                    Button {
                        VipiHaptics.selectionChanged()
                        selectedPreset = preset
                        errorMessage = nil
                        triggerPulseBurst()
                        Task {
                            await engine.selectPreset(preset)
                            engine.playPreview()
                        }
                    } label: {
                        HStack(spacing: 10) {
                            Image(systemName: preset.systemImage)
                                .font(.body.weight(.semibold))
                                .foregroundStyle(selected ? colors.onAction : colors.accentSwatch)
                            Text(preset.localizedTitle)
                                .font(.subheadline.weight(.bold))
                                .foregroundStyle(selected ? colors.onAction : colors.ink)
                            Spacer(minLength: 0)
                            if selected {
                                Image(systemName: "checkmark.circle.fill")
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(colors.onAction)
                            }
                        }
                        .padding(.horizontal, 14)
                        .frame(maxWidth: .infinity, minHeight: 54)
                        .background(
                            selected ? colors.actionFill : colors.canvas,
                            in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .strokeBorder(
                                    selected ? colors.actionFill : colors.separator,
                                    lineWidth: 1
                                )
                        )
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityIdentifier("custom-sound-preset-\(preset.rawValue)")
                }
            }
        }
    }

    private var recorderCard: some View {
        SpatialEditorialUndergroundCard(colors: colors) {
            HStack(spacing: 12) {
                Button {
                    VipiHaptics.selectionChanged()
                    selectedPreset = nil
                    errorMessage = nil
                    if engine.phase == .recording {
                        engine.stopRecording()
                    } else {
                        triggerPulseBurst()
                        Task { await engine.startRecording() }
                    }
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: engine.phase == .recording ? "stop.circle.fill" : "mic.circle.fill")
                            .font(.title3)
                        Text(
                            engine.phase == .recording
                                ? String(localized: "Stop recording")
                                : String(localized: "Record chime (up to 5s)")
                        )
                        .font(.subheadline.weight(.bold))
                    }
                    .foregroundStyle(
                        engine.phase == .recording ? VipiDesign.destructiveText : colors.ink
                    )
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .background(colors.canvas, in: Capsule())
                    .overlay(
                        Capsule().strokeBorder(
                            engine.phase == .recording ? VipiDesign.destructiveText : colors.separator,
                            lineWidth: 1.5
                        )
                    )
                }
                .buttonStyle(VipiPressStyle())
                .disabled(saving)
                .accessibilityIdentifier("custom-sound-record-button")

                if engine.phase == .recording {
                    Text(String(format: "%.1fs", engine.elapsedSeconds))
                        .font(.footnote.monospacedDigit().weight(.bold))
                        .foregroundStyle(VipiDesign.destructiveText)
                }
            }

            if !engine.meterSamples.isEmpty && engine.phase != .recording {
                CustomSoundWaveformStrip(samples: engine.meterSamples, tint: colors.accentSwatch)
                    .frame(height: 36)
            }

            if engine.phase == .denied {
                Text("Microphone access is off. Turn it on in Settings to record a custom sound.")
                    .font(.caption)
                    .foregroundStyle(colors.secondaryInk)
            } else if case .failed(let reason) = engine.phase {
                Text(reason)
                    .font(.caption)
                    .foregroundStyle(VipiDesign.destructiveText)
            }

            if engine.encodedSound != nil, selectedPreset == nil, engine.rawDurationSeconds > 0.3 {
                trimControls
            }

            Text("All sounds are mastered to a calm level with a gentle fade-in before encryption.")
                .font(.caption2)
                .foregroundStyle(colors.secondaryInk)
        }
    }

    private var trimControls: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Trim")
                .font(.caption.weight(.bold))
                .foregroundStyle(colors.secondaryInk)
            HStack {
                Text("Start").font(.caption).foregroundStyle(colors.secondaryInk)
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
                Text("End").font(.caption).foregroundStyle(colors.secondaryInk)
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

    private var previewAndSaveCard: some View {
        HStack(spacing: 10) {
            Button {
                VipiHaptics.selectionChanged()
                if engine.isPlayingPreview {
                    engine.stopPreview()
                    pulseBurstActive = false
                } else {
                    triggerPulseBurst()
                    engine.playPreview()
                }
            } label: {
                Label(
                    engine.isPlayingPreview ? String(localized: "Stop") : String(localized: "Preview"),
                    systemImage: engine.isPlayingPreview ? "stop.fill" : "play.fill"
                )
                .font(.subheadline.weight(.bold))
                .foregroundStyle(colors.ink)
                .frame(minWidth: 112, minHeight: 52)
                .background(colors.surface, in: Capsule())
                .overlay(Capsule().strokeBorder(colors.separator, lineWidth: 1))
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("custom-sound-preview-button")

            Button(action: saveActiveSound) {
                HStack(spacing: 8) {
                    if saving { ProgressView().tint(colors.onAction) }
                    Text("Save sound").font(.subheadline.weight(.bold))
                }
                .foregroundStyle(colors.onAction)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(colors.actionFill, in: Capsule())
            }
            .buttonStyle(VipiPressStyle())
            .disabled(saving || engine.encodedSound == nil)
            .accessibilityIdentifier("custom-sound-save-button")
        }
    }

    private var revertButton: some View {
        Button("Revert to default", role: .destructive) {
            revertToDefault()
        }
        .font(.subheadline.weight(.semibold))
        .foregroundStyle(VipiDesign.destructiveText)
        .frame(maxWidth: .infinity, minHeight: 44)
        .disabled(saving)
        .accessibilityIdentifier("custom-sound-revert-default")
    }

    private func triggerPulseBurst() {
        pulseToken += 1
        pulseBurstActive = true
        burstTask?.cancel()
        burstTask = Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(950))
            if !Task.isCancelled {
                pulseBurstActive = false
            }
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
                burstTask?.cancel()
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
    var tint: Color = VipiDesign.highlight

    var body: some View {
        GeometryReader { proxy in
            let count = max(1, samples.count)
            let barSpacing: CGFloat = 2
            let totalSpacing = barSpacing * CGFloat(max(0, count - 1))
            let barWidth = max(2, (proxy.size.width - totalSpacing) / CGFloat(count))
            HStack(alignment: .center, spacing: barSpacing) {
                ForEach(Array(samples.enumerated()), id: \.offset) { _, value in
                    Capsule()
                        .fill(tint.opacity(0.85))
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
