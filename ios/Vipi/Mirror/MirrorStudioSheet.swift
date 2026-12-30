import SwiftUI
import UIKit
import VipiCore

private struct MirrorGiftSheetItem: Identifiable {
    let id = UUID()
    let rawPackJson: String
}

/// Floor `-1` leading room `Your Look` character editor (modeled on Snapchat Bitmoji, Reddit Avatar,
/// and Duolingo):
/// - Top ~47% full-bleed Horizon street vignette stage (zero boxed card) with floating circular edge
///   tools (Close, Save, Randomize, Undo, Gift, toggleable vertical Color Rail, and 360° turnaround
///   drag/button).
/// - Bottom ~53% rounded drawer with single icon category bar and 3-column visual preview grid.
struct MirrorStudioSheet: View {
    var vault: MirrorLocalVault = .shared
    var profilePhoto: UIImage?
    var incomingGiftPackJson: String?
    var onClose: () -> Void
    var onExportGiftPack: ((ExportedMirrorGiftPack) -> Void)?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var draft: MirrorIdentityDescriptor
    @State private var undoStack: [MirrorIdentityDescriptor] = []

    init(
        vault: MirrorLocalVault = .shared,
        profilePhoto: UIImage? = nil,
        incomingGiftPackJson: String? = nil,
        onClose: @escaping () -> Void,
        onExportGiftPack: ((ExportedMirrorGiftPack) -> Void)? = nil
    ) {
        self.vault = vault
        self.profilePhoto = profilePhoto
        self.incomingGiftPackJson = incomingGiftPackJson
        self.onClose = onClose
        self.onExportGiftPack = onExportGiftPack
        _draft = State(initialValue: vault.currentOrRandomIdentity())
    }
    @State private var randomSeed = 1
    @State private var didSeedInitialState = false
    @State private var viewAngle: MirrorViewAngle = .front
    @State private var previewClipId = "idle_alive"
    @State private var bounceNonce = 0
    @State private var selectedCategory: MirrorLookCategory = .you
    @State private var selectedTintChannel: MirrorTintChannel = .accentPrimary
    @State private var isColorRailOpen = false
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
        GeometryReader { proxy in
            let stageHeight = max(250, proxy.size.height * 0.47)
            VStack(spacing: 0) {
                fullBleedHorizonStage
                    .frame(width: proxy.size.width, height: stageHeight)

                MirrorLookDrawerView(
                    draft: draft,
                    catalog: catalog,
                    selectedCategory: selectedCategory,
                    previewClipId: previewClipId,
                    onSelectCategory: { category in
                        selectedCategory = category
                        VipiHaptics.selectionChanged()
                    },
                    onRemoveCategorySelection: {
                        pushDraftChange(
                            MirrorStudioCatalog.clearCategorySelection(selectedCategory, from: draft)
                        )
                        VipiHaptics.selectionChanged()
                    },
                    onSelectSpecies: { speciesId in
                        pushDraftChange(Self.switchSpecies(draft, to: speciesId))
                        VipiHaptics.selectionChanged()
                    },
                    onTogglePart: { slot, partId in
                        let equipped = MirrorStudioCatalog.equippedPart(
                            for: slot,
                            identity: draft,
                            catalog: catalog
                        )
                        let target: String? = (equipped == partId) ? nil : partId
                        pushDraftChange(Self.updateSlot(draft, slot: slot, partId: target))
                        VipiHaptics.selectionChanged()
                    },
                    onSelectExpression: { expr in
                        pushDraftChange(MirrorStudioCatalog.applyExpression(expr, to: draft))
                        VipiHaptics.selectionChanged()
                    },
                    onSelectClip: { clipId in
                        previewClipId = clipId
                        VipiHaptics.selectionChanged()
                    },
                    onSelectMode: { mode in
                        pushDraftChange(
                            MirrorIdentityDescriptor(
                                version: draft.version,
                                revision: draft.revision,
                                mode: mode,
                                speciesId: draft.speciesId,
                                parts: draft.parts,
                                tints: draft.tints,
                                fallbacks: draft.fallbacks,
                                phaseSeed: draft.phaseSeed
                            )
                        )
                        VipiHaptics.selectionChanged()
                    }
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(VipiDesign.canvas.ignoresSafeArea())
        .onAppear {
            guard !didSeedInitialState else { return }
            didSeedInitialState = true
            draft = MirrorV3CatalogCodec.upgradeLegacyIdentity(
                vault.ensureActiveIdentity(),
                catalog: catalog
            )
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
                    pushDraftChange(
                        MirrorV3CatalogCodec.upgradeLegacyIdentity(giftedIdentity, catalog: catalog)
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

    private var fullBleedHorizonStage: some View {
        let speciesName = MirrorStudioCatalog.localizedSpeciesName(draft.speciesId, catalog: catalog)
        let poseName = MirrorStudioCatalog.localizedClipName(previewClipId)
        let stageA11y = String(
            format: String(localized: "%1$@ avatar on stage, %2$@ pose. Tap to bounce."),
            speciesName,
            poseName
        )
        let isFullBody = catalog.species[draft.speciesId]?.fullBody == true

        return ZStack {
            horizonStreetStageBackdrop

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
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.top, 34)
                .padding(.bottom, 26)
            }
            .buttonStyle(.plain)

            // Top floating close + gift + save controls
            VStack {
                HStack(spacing: 8) {
                    stageCircleButton(
                        systemName: "xmark",
                        label: String(localized: "Back"),
                        action: onClose
                    )
                    Spacer()
                    stageCircleButton(
                        systemName: "gift",
                        label: String(localized: "Gift or try on look"),
                        action: exportGift
                    )
                    Button(action: saveCharacter) {
                        Text("Save")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.onHighlight)
                            .padding(.horizontal, 18)
                            .frame(minHeight: 44)
                            .background(VipiDesign.highlight, in: Capsule())
                    }
                    .buttonStyle(VipiPressStyle())
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                Spacer()
            }

            // Left floating edge tools: Randomize (dice) + Undo
            HStack {
                VStack(spacing: 10) {
                    stageCircleButton(
                        systemName: "dice",
                        label: String(localized: "Randomize look")
                    ) {
                        randomSeed += 1
                        pushDraftChange(
                            MirrorStudioCatalog.randomizeLook(
                                from: draft,
                                catalog: catalog,
                                seed: randomSeed
                            )
                        )
                        VipiHaptics.selectionChanged()
                    }
                    stageCircleButton(
                        systemName: "arrow.uturn.backward",
                        label: String(localized: "Undo look change"),
                        enabled: !undoStack.isEmpty
                    ) {
                        if let prev = undoStack.popLast() {
                            draft = prev
                            VipiHaptics.selectionChanged()
                        }
                    }
                }
                .padding(.leading, 16)
                Spacer()
            }

            // Right floating edge tool: Color Palette toggle + vertical swatch rail
            HStack {
                Spacer()
                VStack(alignment: .trailing, spacing: 8) {
                    stageCircleButton(
                        systemName: "paintpalette",
                        label: String(localized: "Colors"),
                        highlighted: isColorRailOpen
                    ) {
                        isColorRailOpen.toggle()
                        VipiHaptics.selectionChanged()
                    }
                    if isColorRailOpen {
                        MirrorFloatingColorRailView(
                            draft: draft,
                            selectedChannel: selectedTintChannel,
                            onCycleChannel: {
                                let all = MirrorTintChannel.allCases
                                let idx = all.firstIndex(of: selectedTintChannel) ?? 0
                                selectedTintChannel = all[(idx + 1) % all.count]
                                VipiHaptics.selectionChanged()
                            },
                            onSelectSwatch: { role, token in
                                var nextTints = draft.tints
                                nextTints[role] = token
                                pushDraftChange(
                                    MirrorIdentityDescriptor(
                                        version: draft.version,
                                        revision: draft.revision,
                                        mode: draft.mode,
                                        speciesId: draft.speciesId,
                                        parts: draft.parts,
                                        tints: nextTints,
                                        fallbacks: draft.fallbacks,
                                        phaseSeed: draft.phaseSeed
                                    )
                                )
                                VipiHaptics.selectionChanged()
                            },
                            onResetTints: {
                                pushDraftChange(
                                    MirrorIdentityDescriptor(
                                        version: draft.version,
                                        revision: draft.revision,
                                        mode: draft.mode,
                                        speciesId: draft.speciesId,
                                        parts: draft.parts,
                                        tints: [:],
                                        fallbacks: draft.fallbacks,
                                        phaseSeed: draft.phaseSeed
                                    )
                                )
                                VipiHaptics.selectionChanged()
                            }
                        )
                    }
                }
                .padding(.trailing, 16)
                .padding(.vertical, 44)
            }

            // Bottom Horizon identity caption + single turnaround rotate icon
            VStack {
                Spacer()
                ZStack {
                    Text(
                        verbatim: bannerNotice
                            ?? String(localized: "How you appear on friends’ Horizons")
                    )
                    .font(.caption.weight(bannerNotice != nil ? .semibold : .medium))
                    .foregroundStyle(
                        bannerNotice != nil ? VipiDesign.highlight : VipiDesign.secondary.opacity(0.88)
                    )

                    HStack {
                        Spacer()
                        stageCircleButton(
                            systemName: "arrow.triangle.2.circlepath",
                            label: String(localized: "Turn around")
                        ) {
                            viewAngle = MirrorStudioCatalog.stepTurnaroundAngle(viewAngle, delta: 1)
                            VipiHaptics.selectionChanged()
                        }
                    }
                    .padding(.horizontal, 16)
                }
                .padding(.bottom, 10)
            }
        }
        .contentShape(Rectangle())
        .highPriorityGesture(
            DragGesture(minimumDistance: 12)
                .onChanged { value in
                    let step = Int(value.translation.width / 38.0)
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

    private var horizonStreetStageBackdrop: some View {
        Canvas { ctx, size in
            let skyRect = CGRect(origin: .zero, size: size)
            ctx.fill(
                Path(skyRect),
                with: .linearGradient(
                    Gradient(stops: [
                        .init(color: VipiDesign.outgoingBubble.opacity(0.42), location: 0.0),
                        .init(color: VipiDesign.surface.opacity(0.85), location: 0.68),
                        .init(color: VipiDesign.canvas, location: 1.0)
                    ]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: 0, y: size.height)
                )
            )

            let orbCenter = CGPoint(x: size.width * 0.74, y: size.height * 0.28)
            let orbRadius = min(size.width, size.height) * 0.44
            ctx.fill(
                Path(
                    ellipseIn: CGRect(
                        x: orbCenter.x - orbRadius,
                        y: orbCenter.y - orbRadius,
                        width: orbRadius * 2,
                        height: orbRadius * 2
                    )
                ),
                with: .radialGradient(
                    Gradient(colors: [Color(red: 1.0, green: 0.90, blue: 0.72).opacity(0.42), .clear]),
                    center: orbCenter,
                    startRadius: 0,
                    endRadius: orbRadius
                )
            )

            let hy = size.height * 0.73
            var skyline = Path()
            skyline.move(to: CGPoint(x: 0, y: hy))
            skyline.addLine(to: CGPoint(x: 0, y: hy - size.height * 0.10))
            skyline.addLine(to: CGPoint(x: size.width * 0.14, y: hy - size.height * 0.10))
            skyline.addLine(to: CGPoint(x: size.width * 0.18, y: hy - size.height * 0.17))
            skyline.addLine(to: CGPoint(x: size.width * 0.28, y: hy - size.height * 0.17))
            skyline.addLine(to: CGPoint(x: size.width * 0.28, y: hy - size.height * 0.08))
            skyline.addLine(to: CGPoint(x: size.width * 0.72, y: hy - size.height * 0.08))
            skyline.addLine(to: CGPoint(x: size.width * 0.75, y: hy - size.height * 0.15))
            skyline.addLine(to: CGPoint(x: size.width * 0.88, y: hy - size.height * 0.15))
            skyline.addLine(to: CGPoint(x: size.width, y: hy - size.height * 0.09))
            skyline.addLine(to: CGPoint(x: size.width, y: hy))
            skyline.closeSubpath()
            ctx.fill(skyline, with: .color(VipiDesign.ink.opacity(0.075)))

            let pedW = size.width * 0.36
            let pedH = size.height * 0.065
            ctx.fill(
                Path(
                    ellipseIn: CGRect(
                        x: (size.width - pedW) * 0.5,
                        y: size.height * 0.825,
                        width: pedW,
                        height: pedH
                    )
                ),
                with: .color(VipiDesign.ink.opacity(0.14))
            )
        }
        .ignoresSafeArea(edges: .top)
    }

    private func stageCircleButton(
        systemName: String,
        label: String,
        enabled: Bool = true,
        highlighted: Bool = false,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(
                    highlighted
                        ? VipiDesign.onHighlight
                        : VipiDesign.ink.opacity(enabled ? 1.0 : 0.36)
                )
                .frame(width: 44, height: 44)
                .background(
                    highlighted ? VipiDesign.highlight : VipiDesign.surface.opacity(0.84),
                    in: Circle()
                )
                .shadow(color: VipiDesign.ink.opacity(0.10), radius: 5, y: 2)
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .accessibilityLabel(Text(verbatim: label))
    }

    private func pushDraftChange(_ next: MirrorIdentityDescriptor) {
        guard next != draft else { return }
        if undoStack.count >= 20 { undoStack.removeFirst() }
        undoStack.append(draft)
        draft = next
        bannerNotice = nil
    }

    private func saveCharacter() {
        if let saved = try? vault.saveActiveIdentity(draft) {
            draft = saved
            bannerNotice = String(localized: "Look saved.")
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
        VipiHaptics.selectionChanged()
    }

    private func applyWearGift(rawPackJson: String) {
        if let res = try? vault.wearAvatarGiftPack(rawPackJson),
            res.valid,
            let env = res.envelope
        {
            draft = MirrorV3CatalogCodec.upgradeLegacyIdentity(
                vault.ensureActiveIdentity(),
                catalog: catalog
            )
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
