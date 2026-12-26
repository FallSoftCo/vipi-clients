import SwiftUI
import UIKit
import VipiCore

private struct MirrorGiftSheetItem: Identifiable {
    let id = UUID()
    let rawPackJson: String
}

/// Floor `-1` Guava & Ink `Mirror` Studio SwiftUI editor wired live to `core-pack-v3.json.gz`
/// (`36` species across `7` families × `38` zero-stroke wardrobe items + `z=104` per-angle glasses
/// + 5-perspective turnaround stage). Zero nested cards-in-cards, zero ALL-CAPS eyebrows, zero
/// sparkle icons, and `>= 44pt` touch targets throughout.
struct MirrorStudioSheet: View {
    var vault: MirrorLocalVault = .shared
    var profilePhoto: UIImage?
    var incomingGiftPackJson: String?
    var onClose: () -> Void
    var onExportGiftPack: ((ExportedMirrorGiftPack) -> Void)?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var draft = MirrorLocalVault.defaultStarterIdentity()
    @State private var didSeedInitialState = false
    @State private var viewAngle: MirrorViewAngle = .front
    @State private var selectedFamily: MirrorSpeciesFamily = .woodland
    @State private var previewClipId = "idle_alive"
    @State private var bounceNonce = 0
    @State private var selectedTab: MirrorWardrobeTab = .eyewear
    @State private var selectedTintChannel: MirrorTintChannel = .accentPrimary
    @State private var bannerNotice: String?
    @State private var giftSheetItem: MirrorGiftSheetItem?
    @State private var lastTurnStepIndex = 0

    private var catalog: MirrorCatalog {
        vault.currentCatalog()
    }

    private var activeClips: [MirrorActiveClipInstance] {
        var clips = [MirrorActiveClipInstance(clipId: previewClipId, weight: 1.0)]
        if bounceNonce > 0 && !reduceMotion {
            clips.append(MirrorActiveClipInstance(clipId: "happy_hop", startTimeMs: 0))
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
                fullBodyTurnaroundStage
                hairlineRule
                speciesFamilySection
                hairlineRule
                MirrorWardrobeSectionView(
                    draft: draft,
                    catalog: catalog,
                    selectedTab: selectedTab,
                    previewClipId: previewClipId,
                    onSelectTab: { selectedTab = $0 },
                    onEquipPart: { slot, partId in
                        draft = MirrorStudioCatalog.updateSlot(draft, slot: slot, partId: partId)
                        VipiHaptics.selectionChanged()
                    },
                    onSelectExpression: { expr in
                        draft = MirrorStudioCatalog.applyExpression(expr, to: draft)
                        VipiHaptics.selectionChanged()
                    },
                    onSelectClip: { clipId in
                        previewClipId = clipId
                        VipiHaptics.selectionChanged()
                    }
                )
                hairlineRule
                MirrorTintSectionView(
                    draft: draft,
                    selectedChannel: selectedTintChannel,
                    onSelectChannel: { selectedTintChannel = $0 },
                    onSelectSwatch: { role, token in
                        var nextTints = draft.tints
                        nextTints[role] = token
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
                    },
                    onResetTints: {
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
                    }
                )
                hairlineRule
                MirrorIdentityModeSectionView(
                    selectedMode: draft.mode,
                    onSelectMode: { mode in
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
                    }
                )
                hairlineRule
                MirrorGiftActionsSectionView(
                    onExportGift: exportGift,
                    onOpenTryOn: openTryOnPreview
                )
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
        }
        .background(VipiDesign.canvas.ignoresSafeArea())
        .onAppear {
            guard !didSeedInitialState else { return }
            didSeedInitialState = true
            let current = MirrorV3CatalogCodec.upgradeLegacyIdentity(
                vault.loadOrDefaultIdentity(),
                catalog: catalog
            )
            draft = current
            selectedFamily = catalog.species[current.speciesId]?.family ?? .woodland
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
                    draft = MirrorV3CatalogCodec.upgradeLegacyIdentity(
                        giftedIdentity,
                        catalog: catalog
                    )
                    giftSheetItem = nil
                },
                onWearNow: {
                    applyWearGift(rawPackJson: item.rawPackJson)
                    giftSheetItem = nil
                }
            )
        }
    }

    private var hairlineRule: some View {
        Divider().background(VipiDesign.separator.opacity(0.65))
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

            Text("Mirror")
                .font(.title3.weight(.bold))
                .foregroundStyle(VipiDesign.ink)
                .frame(maxWidth: .infinity, alignment: .leading)

            Button(action: saveCharacter) {
                Text("Save character")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.onHighlight)
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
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
    }

    private var fullBodyTurnaroundStage: some View {
        let speciesName = MirrorStudioCatalog.localizedSpeciesName(draft.speciesId, catalog: catalog)
        let poseName = MirrorStudioCatalog.localizedClipName(previewClipId)
        let stageA11y = String(
            format: String(localized: "%1$@ avatar on stage, %2$@ pose. Tap to bounce."),
            speciesName,
            poseName
        )
        let isFullBody = catalog.species[draft.speciesId]?.fullBody == true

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
                    borderless: isFullBody,
                    framing: isFullBody ? .fullBody : .portrait,
                    viewAngle: viewAngle,
                    accessibilityLabelText: stageA11y
                )
                .frame(width: 236, height: 286)
                .background(
                    RadialGradient(
                        colors: [
                            VipiDesign.surface.opacity(0.92),
                            VipiDesign.outgoingBubble.opacity(0.24),
                            .clear
                        ],
                        center: .center,
                        startRadius: 12,
                        endRadius: 148
                    )
                )
            }
            .buttonStyle(.plain)

            if reduceMotion {
                Text("Calm pose (Reduce Motion)")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MirrorStudioCatalog.turnaroundRing, id: \.rawValue) { angle in
                        MirrorSelectablePillView(
                            title: MirrorStudioCatalog.localizedAngleTitle(angle),
                            isSelected: viewAngle == angle
                        ) {
                            viewAngle = angle
                            VipiHaptics.selectionChanged()
                        }
                    }
                }
            }
        }
        .frame(maxWidth: .infinity)
        .highPriorityGesture(
            DragGesture(minimumDistance: 12)
                .onChanged { value in
                    let step = Int(value.translation.width / 42.0)
                    let delta = step - lastTurnStepIndex
                    if delta != 0 {
                        lastTurnStepIndex = step
                        viewAngle = MirrorStudioCatalog.stepTurnaroundAngle(viewAngle, delta: delta)
                        VipiHaptics.selectionChanged()
                    }
                }
                .onEnded { _ in
                    lastTurnStepIndex = 0
                }
        )
    }

    private var speciesFamilySection: some View {
        let familySpecies = MirrorStudioCatalog.speciesInFamily(selectedFamily, catalog: catalog)
        return VStack(alignment: .leading, spacing: 10) {
            Text("Species")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MirrorStudioCatalog.orderedFamilies, id: \.rawValue) { family in
                        MirrorSelectablePillView(
                            title: MirrorStudioCatalog.localizedFamilyTitle(family),
                            isSelected: selectedFamily == family
                        ) {
                            selectedFamily = family
                            VipiHaptics.selectionChanged()
                        }
                    }
                }
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    ForEach(familySpecies, id: \.speciesId) { species in
                        speciesCard(for: species.speciesId)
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
                .frame(width: 54, height: 54)

                Text(verbatim: MirrorStudioCatalog.localizedSpeciesName(speciesId, catalog: catalog))
                    .font(.caption.weight(isSelected ? .semibold : .regular))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(1)
            }
            .frame(minWidth: 96, minHeight: 96)
            .padding(.vertical, 8)
            .padding(.horizontal, 8)
            .background(
                isSelected ? VipiDesign.outgoingBubble : VipiDesign.surface.opacity(0.72),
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

    private func saveCharacter() {
        if let saved = try? vault.saveActiveIdentity(draft) {
            draft = saved
            bannerNotice = String(localized: "Character saved to your private device vault.")
            VipiHaptics.swipeThresholdArm()
        }
    }

    private func exportGift() {
        let speciesTitle = MirrorStudioCatalog.localizedSpeciesName(draft.speciesId, catalog: catalog)
        guard
            let exported = try? vault.exportFullAvatarGiftPack(
                identity: draft,
                title: speciesTitle,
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
        let speciesTitle = MirrorStudioCatalog.localizedSpeciesName(draft.speciesId, catalog: catalog)
        if let exported = try? vault.exportFullAvatarGiftPack(
            identity: draft,
            title: speciesTitle,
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
            draft = MirrorV3CatalogCodec.upgradeLegacyIdentity(
                vault.loadOrDefaultIdentity(),
                catalog: catalog
            )
            selectedFamily = catalog.species[draft.speciesId]?.family ?? selectedFamily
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
        MirrorStudioCatalog.switchSpecies(current, to: nextSpeciesId)
    }

    static func updateSlot(
        _ current: MirrorIdentityDescriptor,
        slot: String,
        partId: String?
    ) -> MirrorIdentityDescriptor {
        MirrorStudioCatalog.updateSlot(current, slot: slot, partId: partId)
    }
}
