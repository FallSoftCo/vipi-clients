import SwiftUI
import UIKit
import VipiCore

enum MirrorWardrobeTab: String, CaseIterable, Identifiable {
    case headwear
    case tops
    case accessories
    case expression

    var id: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .headwear: return String(localized: "Headwear")
        case .tops: return String(localized: "Tops")
        case .accessories: return String(localized: "Accessories")
        case .expression: return String(localized: "Expression")
        }
    }
}

enum MirrorTintChannel: String, CaseIterable, Identifiable {
    case furPrimary = "fur_primary"
    case furSecondary = "fur_secondary"
    case accentPrimary = "accent_primary"
    case accentSecondary = "accent_secondary"
    case bg

    var id: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .furPrimary: return String(localized: "Primary Fur")
        case .furSecondary: return String(localized: "Secondary Fur")
        case .accentPrimary: return String(localized: "Outfit")
        case .accentSecondary: return String(localized: "Trim")
        case .bg: return String(localized: "Backdrop")
        }
    }

    var swatches: [String] {
        switch self {
        case .furPrimary:
            return ["#D96B43", "#4A3A47", "#C69C72", "#EAD7C7", "#DF9A57", "#FFF5EA", "#8D5B4C"]
        case .furSecondary:
            return ["#FFF3E4", "#FFFDF8", "#F6DB8D", "#D97E54", "#E8D5C4", "#F4BAAA"]
        case .accentPrimary:
            return ["#873852", "#D95B5B", "#64334E", "#41523B", "#3B5B6D", "#A14A3F"]
        case .accentSecondary:
            return ["#F6DB8D", "#FFF4E9", "#F4BAAA", "#E4D4E6", "#D8DCB4"]
        case .bg:
            return ["slot:0", "slot:1", "slot:2", "slot:3"]
        }
    }
}

private struct MirrorGiftSheetItem: Identifiable {
    let id = UUID()
    let rawPackJson: String
}

/// Floor `-1` Guava & Ink `Mirror` Studio SwiftUI editor matching Android feature-for-feature:
/// 6 humanoid animals, layered wardrobe tabs, Guava & Ink multi-channel tint swatches, live
/// animation clip preview pills, 3-way `Avatar | Photo | Hybrid` mode switch, `.vipiavatarpack`
/// SHA-256 gift export & `Try On Gift` preview sheet, VoiceOver labels, Dynamic Type AX3 wrapping,
/// and RTL mirroring.
struct MirrorStudioSheet: View {
    private static let speciesOrder: [String] = [
        "red_fox", "moon_bear", "calico_cat", "barn_owl", "lop_rabbit", "shiba_inu"
    ]
    private static let poseClips: [String] = [
        "idle_alive",
        "wave_hello",
        "morning_coffee",
        "listening_vinyl",
        "alone_time_sleepy",
        "walkie_talk"
    ]

    var vault: MirrorLocalVault = .shared
    var profilePhoto: UIImage?
    var incomingGiftPackJson: String?
    var onClose: () -> Void
    var onExportGiftPack: ((ExportedMirrorGiftPack) -> Void)?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var draft = MirrorLocalVault.defaultStarterIdentity()
    @State private var didSeedInitialState = false
    @State private var previewClipId = "idle_alive"
    @State private var bounceNonce = 0
    @State private var selectedTab: MirrorWardrobeTab = .headwear
    @State private var selectedTintChannel: MirrorTintChannel = .accentPrimary
    @State private var bannerNotice: String?
    @State private var giftSheetItem: MirrorGiftSheetItem?

    private var catalog: MirrorCatalog {
        vault.currentCatalog()
    }

    private var activeClips: [MirrorActiveClipInstance] {
        var clips: [MirrorActiveClipInstance] = []
        if previewClipId == "walkie_talk" {
            clips.append(MirrorActiveClipInstance(clipId: "idle_alive", weight: 1.0))
            clips.append(MirrorActiveClipInstance(clipId: "walkie_talk", weight: 1.0))
        } else {
            clips.append(MirrorActiveClipInstance(clipId: previewClipId, weight: 1.0))
        }
        if bounceNonce > 0 && !reduceMotion {
            clips.append(MirrorActiveClipInstance(clipId: "tickle_bounce", startTimeMs: 0))
        }
        return clips
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                topBar
                if let notice = bannerNotice {
                    noticeBanner(notice)
                }
                heroStageCard
                identityModeSection
                speciesPickerSection
                wardrobeSection
                tintPaletteSection
                giftActionsSection
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
        }
        .background(VipiDesign.canvas.ignoresSafeArea())
        .onAppear {
            guard !didSeedInitialState else { return }
            didSeedInitialState = true
            draft = vault.loadOrDefaultIdentity()
            if let incoming = incomingGiftPackJson {
                giftSheetItem = MirrorGiftSheetItem(rawPackJson: incoming)
            }
        }
        .sheet(item: $giftSheetItem) { item in
            MirrorGiftTryOnSheetView(
                rawPackJson: item.rawPackJson,
                baseCatalog: catalog,
                onDismiss: { giftSheetItem = nil },
                onPreviewOnStage: { giftedIdentity in
                    draft = giftedIdentity
                    giftSheetItem = nil
                },
                onWearNow: {
                    applyWearGift(rawPackJson: item.rawPackJson)
                    giftSheetItem = nil
                }
            )
        }
    }

    private var topBar: some View {
        HStack(spacing: 12) {
            Button(action: onClose) {
                Image(systemName: "arrow.left")
                    .flipsForRightToLeftLayoutDirection(true)
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 44, height: 44)
                    .background(VipiDesign.surface, in: Circle())
                    .overlay(Circle().stroke(VipiDesign.separator, lineWidth: 1))
            }
            .accessibilityLabel(Text("Back to Me"))

            VStack(alignment: .leading, spacing: 2) {
                Text("Mirror")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(VipiDesign.ink)
                Text("Craft your character or wrap a gift for a friend")
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            Button(action: saveCharacter) {
                Text("Save character")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.onHighlight)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 14))
            }
            .buttonStyle(VipiPressStyle())
        }
    }

    private func noticeBanner(_ text: String) -> some View {
        Text(verbatim: text)
            .font(.subheadline)
            .foregroundStyle(VipiDesign.practiceInk)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(VipiDesign.practiceFill, in: RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(VipiDesign.separator, lineWidth: 1))
    }

    private var heroStageCard: some View {
        let speciesName = Self.localizedSpeciesName(draft.speciesId)
        let poseName = Self.localizedClipName(previewClipId)
        let stageA11y = String(
            format: String(localized: "%1$@ avatar on stage, %2$@ pose. Tap to bounce."),
            speciesName,
            poseName
        )
        return VStack(spacing: 12) {
            Button {
                if !reduceMotion {
                    bounceNonce += 1
                    VipiHaptics.selectionChanged()
                }
            } label: {
                MirrorAvatarCanvas(
                    identity: draft,
                    catalog: catalog,
                    surface: .mirrorStudio,
                    activeClips: activeClips,
                    explicitReduceMotion: reduceMotion,
                    profilePhoto: profilePhoto,
                    accessibilityLabelText: stageA11y
                )
                .frame(width: 228, height: 228)
            }
            .buttonStyle(.plain)

            if reduceMotion {
                Text("Calm pose (Reduce Motion)")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Self.poseClips, id: \.self) { clipId in
                        MirrorSelectablePillView(
                            title: Self.localizedClipName(clipId),
                            isSelected: previewClipId == clipId
                        ) {
                            previewClipId = clipId
                            VipiHaptics.selectionChanged()
                        }
                    }
                }
            }
        }
        .padding(.vertical, 18)
        .padding(.horizontal, 14)
        .frame(maxWidth: .infinity)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 24))
        .overlay(RoundedRectangle(cornerRadius: 24).stroke(VipiDesign.separator, lineWidth: 1))
        // Protect horizontal stage drags from triggering parent horizontal floor navigation.
        .highPriorityGesture(DragGesture(minimumDistance: 12).onChanged { _ in })
    }

    private var identityModeSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("How friends see you")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)

            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) { modeButtons }
                VStack(spacing: 8) { modeButtons }
            }

            Text(verbatim: Self.localizedModeHint(draft.mode))
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    @ViewBuilder
    private var modeButtons: some View {
        ForEach(MirrorIdentityMode.allCases, id: \.rawValue) { mode in
            let isSelected = draft.mode == mode
            Button {
                draft = MirrorIdentityDescriptor(
                    version: draft.version,
                    revision: draft.revision,
                    mode: mode,
                    speciesId: draft.speciesId,
                    parts: draft.parts,
                    tints: draft.tints,
                    fallbacks: draft.fallbacks,
                    phaseSeed: draft.phaseSeed
                )
                VipiHaptics.selectionChanged()
            } label: {
                Text(verbatim: Self.localizedModeTitle(mode))
                    .font(.subheadline.weight(isSelected ? .semibold : .regular))
                    .foregroundStyle(isSelected ? VipiDesign.onHighlight : VipiDesign.ink)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 11)
                    .padding(.horizontal, 10)
                    .background(
                        isSelected ? VipiDesign.highlight : VipiDesign.surface,
                        in: RoundedRectangle(cornerRadius: 14)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 14).stroke(
                            isSelected ? VipiDesign.highlight : VipiDesign.separator,
                            lineWidth: 1
                        )
                    )
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(isSelected ? .isSelected : [])
        }
    }

    private var speciesPickerSection: some View {
        let extraIds = catalog.species.keys.sorted().filter { !Self.speciesOrder.contains($0) }
        let orderedIds = Self.speciesOrder.filter { catalog.species[$0] != nil } + extraIds
        return VStack(alignment: .leading, spacing: 8) {
            Text("Species")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(orderedIds, id: \.self) { speciesId in
                        speciesCard(for: speciesId)
                    }
                }
            }
        }
    }

    private func speciesCard(for speciesId: String) -> some View {
        let isSelected = draft.speciesId == speciesId
        let previewIdentity = MirrorIdentityDescriptor(
            revision: 1,
            mode: .avatar,
            speciesId: speciesId
        )
        return Button {
            draft = Self.switchSpecies(draft, to: speciesId)
            VipiHaptics.selectionChanged()
        } label: {
            VStack(spacing: 6) {
                MirrorAvatarCanvas(
                    identity: previewIdentity,
                    catalog: catalog,
                    surface: .mirrorStudio,
                    activeClips: [],
                    explicitReduceMotion: true,
                    showHybridCornerBadge: false
                )
                .frame(width: 52, height: 52)

                Text(verbatim: Self.localizedSpeciesName(speciesId))
                    .font(.caption.weight(isSelected ? .semibold : .regular))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(2)
                    .multilineTextAlignment(.center)
            }
            .frame(minWidth: 94)
            .padding(.vertical, 10)
            .padding(.horizontal, 8)
            .background(
                isSelected ? VipiDesign.outgoingBubble : VipiDesign.surface,
                in: RoundedRectangle(cornerRadius: 18)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 18).stroke(
                    isSelected ? VipiDesign.highlight : VipiDesign.separator,
                    lineWidth: isSelected ? 2 : 1
                )
            )
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    private var wardrobeSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MirrorWardrobeTab.allCases) { tab in
                        MirrorSelectablePillView(
                            title: tab.localizedTitle,
                            isSelected: selectedTab == tab
                        ) {
                            selectedTab = tab
                        }
                    }
                }
            }
            ForEach(slotGroupsForSelectedTab(), id: \.slot) { group in
                wardrobeSlotRow(group: group)
            }
        }
        .padding(14)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 20))
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(VipiDesign.separator, lineWidth: 1))
    }

    private struct WardrobeSlotGroup {
        let slot: String
        let heading: String?
        let allowNone: Bool
    }

    private func slotGroupsForSelectedTab() -> [WardrobeSlotGroup] {
        switch selectedTab {
        case .headwear:
            return [WardrobeSlotGroup(slot: "headwear", heading: nil, allowNone: true)]
        case .tops:
            return [WardrobeSlotGroup(slot: "outfit_base", heading: nil, allowNone: false)]
        case .accessories:
            return [
                WardrobeSlotGroup(slot: "glasses", heading: String(localized: "Eyewear"), allowNone: true),
                WardrobeSlotGroup(slot: "prop_hand", heading: String(localized: "Props"), allowNone: true),
                WardrobeSlotGroup(slot: "aura_back", heading: String(localized: "Halo"), allowNone: true)
            ]
        case .expression:
            return [
                WardrobeSlotGroup(slot: "eyes", heading: String(localized: "Eyes"), allowNone: false),
                WardrobeSlotGroup(slot: "eyebrows", heading: String(localized: "Brows"), allowNone: false),
                WardrobeSlotGroup(slot: "mouth", heading: String(localized: "Mouth"), allowNone: false)
            ]
        }
    }

    private func wardrobeSlotRow(group: WardrobeSlotGroup) -> some View {
        let defaults = catalog.species[draft.speciesId]?.defaultParts ?? [:]
        let explicit = draft.parts[group.slot]
        let currentPartId: String? =
            explicit == MirrorPolicy.removedPartSentinel ? nil : (explicit ?? defaults[group.slot])
        let partsForSlot = catalog.parts.values
            .filter { part in
                part.slot == group.slot
                    && part.partId != "eyes_blink_line"
                    && !part.partId.hasPrefix("mouth_talk_")
                    && (part.speciesCompatibility.isEmpty
                        || part.speciesCompatibility.contains(draft.speciesId))
            }
            .sorted { $0.partId < $1.partId }

        return VStack(alignment: .leading, spacing: 8) {
            if let heading = group.heading {
                Text(verbatim: heading)
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
            }
            MirrorFlowLayout(spacing: 8) {
                if group.allowNone {
                    MirrorSelectablePillView(
                        title: String(localized: "None"),
                        isSelected: currentPartId == nil
                    ) {
                        draft = Self.updateSlot(draft, slot: group.slot, partId: nil)
                        VipiHaptics.selectionChanged()
                    }
                }
                ForEach(partsForSlot, id: \.partId) { part in
                    MirrorSelectablePillView(
                        title: Self.localizedPartName(part),
                        isSelected: currentPartId == part.partId
                    ) {
                        draft = Self.updateSlot(draft, slot: group.slot, partId: part.partId)
                        VipiHaptics.selectionChanged()
                    }
                }
            }
        }
    }

    private var tintPaletteSection: some View {
        let activeToken = draft.tints[selectedTintChannel.rawValue]
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Guava & Ink palette")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Spacer()
                if !draft.tints.isEmpty {
                    Button {
                        draft = MirrorIdentityDescriptor(
                            version: draft.version,
                            revision: draft.revision,
                            mode: draft.mode,
                            speciesId: draft.speciesId,
                            parts: draft.parts,
                            tints: [:],
                            fallbacks: draft.fallbacks,
                            phaseSeed: draft.phaseSeed
                        )
                        VipiHaptics.selectionChanged()
                    } label: {
                        Text("Reset colors")
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(VipiDesign.highlight)
                    }
                }
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MirrorTintChannel.allCases) { channel in
                        MirrorSelectablePillView(
                            title: channel.localizedTitle,
                            isSelected: selectedTintChannel == channel
                        ) {
                            selectedTintChannel = channel
                        }
                    }
                }
            }

            MirrorFlowLayout(spacing: 12) {
                ForEach(selectedTintChannel.swatches, id: \.self) { token in
                    swatchButton(token: token, activeToken: activeToken)
                }
            }
        }
        .padding(14)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 20))
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(VipiDesign.separator, lineWidth: 1))
    }

    private func swatchButton(token: String, activeToken: String?) -> some View {
        let resolvedHex: String = {
            if token.hasPrefix("slot:"), let idx = Int(token.dropFirst(5)) {
                return MirrorGuavaPalette.resolveBackgroundSlotHex(slotIndex: idx, appearance: .light)
            }
            return token
        }()
        let color = MirrorVectorGraphics.parseColor(hex: resolvedHex) ?? VipiDesign.subdued
        let isSelected = activeToken?.caseInsensitiveCompare(token) == .orderedSame
        let a11y = String(
            format: String(localized: "%1$@ color %2$@"),
            selectedTintChannel.localizedTitle,
            token
        )
        return Button {
            var nextTints = draft.tints
            nextTints[selectedTintChannel.rawValue] = token
            draft = MirrorIdentityDescriptor(
                version: draft.version,
                revision: draft.revision,
                mode: draft.mode,
                speciesId: draft.speciesId,
                parts: draft.parts,
                tints: nextTints,
                fallbacks: draft.fallbacks,
                phaseSeed: draft.phaseSeed
            )
            VipiHaptics.selectionChanged()
        } label: {
            ZStack {
                Circle().fill(color)
                Circle().stroke(
                    isSelected ? VipiDesign.highlight : VipiDesign.outline,
                    lineWidth: isSelected ? 3 : 1
                )
                if isSelected {
                    Image(systemName: "checkmark")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(VipiDesign.ink)
                }
            }
            .frame(width: 44, height: 44)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(verbatim: a11y))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    private var giftActionsSection: some View {
        VStack(spacing: 10) {
            Button(action: exportGift) {
                HStack(spacing: 8) {
                    Image(systemName: "gift")
                    Text("Export Gift (.vipiavatarpack)")
                        .font(.subheadline.weight(.semibold))
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
                .foregroundStyle(VipiDesign.onHighlight)
                .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 16))
            }
            .buttonStyle(VipiPressStyle())

            Button(action: openTryOnPreview) {
                HStack(spacing: 8) {
                    Image(systemName: "sparkles")
                    Text("Try On Gift")
                        .font(.subheadline.weight(.semibold))
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 13)
                .foregroundStyle(VipiDesign.highlight)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(VipiDesign.highlight, lineWidth: 1))
            }
            .buttonStyle(VipiPressStyle())
        }
    }

    private func saveCharacter() {
        if let saved = try? vault.saveActiveIdentity(draft) {
            draft = saved
            bannerNotice = String(localized: "Character saved to your private device vault.")
            VipiHaptics.swipeThresholdArm()
        }
    }

    private func exportGift() {
        guard
            let exported = try? vault.exportFullAvatarGiftPack(
                identity: draft,
                title: Self.localizedSpeciesName(draft.speciesId),
                previewClipId: previewClipId
            )
        else { return }
        giftSheetItem = MirrorGiftSheetItem(rawPackJson: exported.canonicalJson)
        onExportGiftPack?(exported)
        bannerNotice = String(
            format: String(localized: "Gift pack ready (%1$@)."),
            exported.packFileURL.lastPathComponent
        )
        VipiHaptics.swipeThresholdArm()
    }

    private func openTryOnPreview() {
        if let exported = try? vault.exportFullAvatarGiftPack(
            identity: draft,
            title: Self.localizedSpeciesName(draft.speciesId),
            previewClipId: previewClipId
        ) {
            giftSheetItem = MirrorGiftSheetItem(rawPackJson: exported.canonicalJson)
        }
    }

    private func applyWearGift(rawPackJson: String) {
        if let res = try? vault.wearAvatarGiftPack(rawPackJson),
            res.valid,
            let env = res.envelope
        {
            draft = vault.loadOrDefaultIdentity()
            bannerNotice = String(format: String(localized: "Now wearing %1$@."), env.title)
            VipiHaptics.swipeThresholdArm()
        } else {
            bannerNotice = String(localized: "This avatar gift pack couldn’t be verified.")
        }
    }

    static func switchSpecies(
        _ current: MirrorIdentityDescriptor,
        to nextSpeciesId: String
    ) -> MirrorIdentityDescriptor {
        guard current.speciesId != nextSpeciesId else { return current }
        let preserved: Set<String> = ["headwear", "outfit_base", "glasses", "prop_hand", "aura_back"]
        let keptParts = current.parts.filter { preserved.contains($0.key) }
        return MirrorIdentityDescriptor(
            version: current.version,
            revision: current.revision,
            mode: current.mode,
            speciesId: nextSpeciesId,
            parts: keptParts,
            tints: current.tints,
            fallbacks: current.fallbacks,
            phaseSeed: current.phaseSeed
        )
    }

    static func updateSlot(
        _ current: MirrorIdentityDescriptor,
        slot: String,
        partId: String?
    ) -> MirrorIdentityDescriptor {
        var nextParts = current.parts
        nextParts[slot] = partId ?? MirrorPolicy.removedPartSentinel
        return MirrorIdentityDescriptor(
            version: current.version,
            revision: current.revision,
            mode: current.mode,
            speciesId: current.speciesId,
            parts: nextParts,
            tints: current.tints,
            fallbacks: current.fallbacks,
            phaseSeed: current.phaseSeed
        )
    }

    private static func localizedModeTitle(_ mode: MirrorIdentityMode) -> String {
        switch mode {
        case .avatar: return String(localized: "Avatar")
        case .photo: return String(localized: "Photo")
        case .hybrid: return String(localized: "Hybrid")
        }
    }

    private static func localizedModeHint(_ mode: MirrorIdentityMode) -> String {
        switch mode {
        case .avatar:
            return String(localized: "Your animated character represents you everywhere in Vipi.")
        case .photo:
            return String(localized: "Your profile photo appears in chats, calls, and shared spaces.")
        case .hybrid:
            return String(
                localized: "Photo in chats and calls · Animated avatar in Horizon and VipiTown."
            )
        }
    }

    private static func localizedSpeciesName(_ speciesId: String) -> String {
        switch speciesId {
        case "red_fox": return String(localized: "Red Fox")
        case "moon_bear": return String(localized: "Moon Bear")
        case "calico_cat": return String(localized: "Calico Cat")
        case "barn_owl": return String(localized: "Barn Owl")
        case "lop_rabbit": return String(localized: "Lop Rabbit")
        case "shiba_inu": return String(localized: "Shiba Inu")
        default: return speciesId
        }
    }

    private static func localizedClipName(_ clipId: String) -> String {
        switch clipId {
        case "idle_alive": return String(localized: "Idle")
        case "wave_hello": return String(localized: "Wave")
        case "morning_coffee": return String(localized: "Matcha")
        case "listening_vinyl": return String(localized: "Vinyl")
        case "alone_time_sleepy": return String(localized: "Sleepy")
        case "walkie_talk": return String(localized: "Walkie")
        case "tickle_bounce": return String(localized: "Bounce")
        default: return clipId
        }
    }

    private static func localizedPartName(_ part: MirrorPartDefinition) -> String {
        if let wardrobe = localizedWardrobePartName(part.partId) {
            return wardrobe
        }
        if let expression = localizedExpressionPartName(part.partId) {
            return expression
        }
        return part.name
    }

    private static func localizedWardrobePartName(_ partId: String) -> String? {
        switch partId {
        case "beret": return String(localized: "Beret")
        case "beanie": return String(localized: "Beanie")
        case "hijab": return String(localized: "Hijab")
        case "sunhat": return String(localized: "Sunhat")
        case "turban": return String(localized: "Turban")
        case "sweater": return String(localized: "Sweater")
        case "hoodie": return String(localized: "Hoodie")
        case "kimono_collar": return String(localized: "Kimono Collar")
        case "glasses_round_wire": return String(localized: "Round Wire")
        case "glasses_sun_shades": return String(localized: "Sun Shades")
        case "matcha_cup": return String(localized: "Matcha Cup")
        case "headphones": return String(localized: "Headphones")
        case "lantern": return String(localized: "Paper Lantern")
        case "crescent_moon": return String(localized: "Crescent Moon")
        case "aura_morning_halo": return String(localized: "Morning Halo")
        default: return nil
        }
    }

    private static func localizedExpressionPartName(_ partId: String) -> String? {
        switch partId {
        case "eyes_warm_almond": return String(localized: "Warm Almond")
        case "eyes_happy_arc": return String(localized: "Happy Arc")
        case "eyes_chill_round": return String(localized: "Round Gaze")
        case "eyes_sleepy_closed": return String(localized: "Sleepy Eyes")
        case "brows_soft_arc": return String(localized: "Soft Arc")
        case "brows_curious_tilt": return String(localized: "Curious Tilt")
        case "brows_shiba_dots": return String(localized: "Brow Pips")
        case "mouth_warm_smile": return String(localized: "Warm Smile")
        case "mouth_sip_smile": return String(localized: "Matcha Sip")
        case "mouth_calm_rest": return String(localized: "Calm Rest")
        default: return nil
        }
    }
}

private struct MirrorSelectablePillView: View {
    let title: String
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(verbatim: title)
                .font(.footnote.weight(isSelected ? .semibold : .regular))
                .foregroundStyle(isSelected ? VipiDesign.onHighlight : VipiDesign.ink)
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .background(
                    isSelected ? VipiDesign.highlight : VipiDesign.canvas,
                    in: Capsule()
                )
                .overlay(
                    Capsule().stroke(
                        isSelected ? VipiDesign.highlight : VipiDesign.separator,
                        lineWidth: 1
                    )
                )
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

private struct MirrorGiftTryOnSheetView: View {
    let rawPackJson: String
    let baseCatalog: MirrorCatalog
    let onDismiss: () -> Void
    let onPreviewOnStage: (MirrorIdentityDescriptor) -> Void
    let onWearNow: () -> Void

    var body: some View {
        let validation = MirrorPackCodec.validateAndDecodePackJson(rawPackJson)
        let envelope = validation.envelope
        let previewCatalog = envelope.map { baseCatalog.mergingPack($0) } ?? baseCatalog
        let previewIdentity =
            envelope?.giftedIdentity ?? MirrorIdentityDescriptor(revision: 1, speciesId: "red_fox")

        ScrollView {
            VStack(spacing: 16) {
                Text("Avatar Gift Preview")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(VipiDesign.ink)
                Text("Verified with SHA-256 before entering your private vault.")
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .multilineTextAlignment(.center)

                if validation.valid, let envelope {
                    MirrorAvatarCanvas(
                        identity: previewIdentity,
                        catalog: previewCatalog,
                        surface: .mirrorStudio,
                        activeClips: [
                            MirrorActiveClipInstance(
                                clipId: envelope.previewClipId ?? "wave_hello"
                            )
                        ]
                    )
                    .frame(width: 176, height: 176)

                    Text(verbatim: envelope.title)
                        .font(.headline)
                        .foregroundStyle(VipiDesign.ink)

                    Button(action: onWearNow) {
                        Text("Wear Gift")
                            .font(.body.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                            .foregroundStyle(VipiDesign.onHighlight)
                            .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 14))
                    }
                    .buttonStyle(VipiPressStyle())

                    Button {
                        onPreviewOnStage(previewIdentity)
                    } label: {
                        Text("Preview on Stage")
                            .font(.body.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 13)
                            .foregroundStyle(VipiDesign.highlight)
                            .overlay(
                                RoundedRectangle(cornerRadius: 14).stroke(
                                    VipiDesign.highlight,
                                    lineWidth: 1
                                )
                            )
                    }
                    .buttonStyle(.plain)
                } else {
                    Text("This avatar gift pack couldn’t be verified.")
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.destructiveText)
                        .multilineTextAlignment(.center)
                }

                Button(action: onDismiss) {
                    Text("Close")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(VipiDesign.ink)
                        .padding(.vertical, 8)
                }
            }
            .padding(24)
        }
        .background(VipiDesign.surface.ignoresSafeArea())
        .presentationDetents([.medium, .large])
    }
}

/// Dynamic Type AX3-safe wrapping layout for wardrobe pills and tint swatches.
private struct MirrorFlowLayout: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(
        proposal: ProposedViewSize,
        subviews: Subviews,
        cache: inout ()
    ) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var usedWidth: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            usedWidth = max(usedWidth, x + size.width)
            rowHeight = max(rowHeight, size.height)
            x += size.width + spacing
        }
        return CGSize(width: usedWidth, height: y + rowHeight)
    }

    func placeSubviews(
        in bounds: CGRect,
        proposal: ProposedViewSize,
        subviews: Subviews,
        cache: inout ()
    ) {
        var x = bounds.minX
        var y = bounds.minY
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.maxX {
                x = bounds.minX
                y += rowHeight + spacing
                rowHeight = 0
            }
            subview.place(
                at: CGPoint(x: x, y: y),
                proposal: ProposedViewSize(width: size.width, height: size.height)
            )
            rowHeight = max(rowHeight, size.height)
            x += size.width + spacing
        }
    }
}
