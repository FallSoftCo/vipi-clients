import SwiftUI
import VipiCore

/// Bottom ~53% rounded customization drawer for Floor `-1` `Your Look`: grabber handle, single
/// horizontal icon category tab bar with active bottom underline, single `<Category>` / `Remove`
/// header row, and 3-column visual preview grid.
struct MirrorLookDrawerView: View {
    let draft: MirrorIdentityDescriptor
    let catalog: MirrorCatalog
    let selectedCategory: MirrorLookCategory
    let previewClipId: String
    let onSelectCategory: (MirrorLookCategory) -> Void
    let onRemoveCategorySelection: () -> Void
    let onSelectSpecies: (String) -> Void
    let onTogglePart: (String, String) -> Void
    let onSelectExpression: (MirrorExpression?) -> Void
    let onSelectClip: (String) -> Void
    let onSelectMode: (MirrorIdentityMode) -> Void

    private let threeColumns = [
        GridItem(.flexible(), spacing: 10),
        GridItem(.flexible(), spacing: 10),
        GridItem(.flexible(), spacing: 10)
    ]

    private var hasRemovable: Bool {
        MirrorStudioCatalog.hasRemovableSelection(
            in: selectedCategory,
            identity: draft,
            catalog: catalog
        )
    }

    var body: some View {
        VStack(spacing: 0) {
            Capsule()
                .fill(VipiDesign.separator)
                .frame(width: 36, height: 4)
                .padding(.top, 10)
                .padding(.bottom, 6)

            categoryIconTabBar

            Divider().background(VipiDesign.separator.opacity(0.65))

            HStack {
                Text(verbatim: selectedCategory.localizedTitle)
                    .font(.headline.weight(.bold))
                    .foregroundStyle(VipiDesign.ink)
                Spacer()
                if hasRemovable {
                    Button(action: onRemoveCategorySelection) {
                        Text("Remove")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.highlight)
                            .padding(.horizontal, 10)
                            .frame(minWidth: 48, minHeight: 44)
                    }
                    .buttonStyle(.plain)
                }
            }
            .frame(minHeight: 46)
            .padding(.horizontal, 18)

            ScrollView {
                switch selectedCategory {
                case .you:
                    characterGridContent
                case .mood:
                    moodGridContent
                default:
                    wardrobeGridContent
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(
            VipiDesign.surface,
            in: UnevenRoundedRectangle(
                topLeadingRadius: 28,
                bottomLeadingRadius: 0,
                bottomTrailingRadius: 0,
                topTrailingRadius: 28
            )
        )
        .shadow(color: VipiDesign.ink.opacity(0.08), radius: 12, y: -3)
    }

    private var categoryIconTabBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 2) {
                ForEach(MirrorLookCategory.allCases) { category in
                    let isSelected = category == selectedCategory
                    Button {
                        onSelectCategory(category)
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: category.systemIconName)
                                .font(.system(size: 18, weight: isSelected ? .semibold : .regular))
                                .foregroundStyle(
                                    isSelected ? VipiDesign.highlight : VipiDesign.secondary
                                )
                                .frame(width: 34, height: 34)
                            Capsule()
                                .fill(isSelected ? VipiDesign.highlight : .clear)
                                .frame(width: 24, height: 2.5)
                        }
                        .padding(.horizontal, 6)
                        .frame(minWidth: 48, minHeight: 46)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text(verbatim: category.localizedTitle))
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                }
            }
            .padding(.horizontal, 10)
        }
    }

    private var characterGridContent: some View {
        VStack(alignment: .leading, spacing: 14) {
            ForEach(MirrorStudioCatalog.orderedFamilies, id: \.rawValue) { family in
                let members = MirrorStudioCatalog.speciesInFamily(family, catalog: catalog)
                if !members.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(verbatim: MirrorStudioCatalog.localizedFamilyTitle(family))
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(VipiDesign.secondary)
                            .padding(.leading, 2)

                        LazyVGrid(columns: threeColumns, spacing: 10) {
                            ForEach(members, id: \.speciesId) { species in
                                let isSelected = species.speciesId == draft.speciesId
                                let previewIdentity = MirrorStudioCatalog.switchSpecies(
                                    MirrorIdentityDescriptor(
                                        version: draft.version,
                                        revision: draft.revision,
                                        mode: .avatar,
                                        speciesId: draft.speciesId,
                                        parts: draft.parts,
                                        tints: draft.tints,
                                        fallbacks: draft.fallbacks,
                                        phaseSeed: draft.phaseSeed
                                    ),
                                    to: species.speciesId
                                )
                                MirrorVisualPreviewTileView(
                                    label: MirrorStudioCatalog.localizedSpeciesName(
                                        species.speciesId,
                                        catalog: catalog
                                    ),
                                    isSelected: isSelected,
                                    identity: previewIdentity,
                                    catalog: catalog,
                                    cropZone: .fullBody,
                                    showGroundCrescent: true,
                                    tileHeight: 128
                                ) {
                                    onSelectSpecies(species.speciesId)
                                }
                            }
                        }
                    }
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 4)
        .padding(.bottom, 22)
    }

    private var wardrobeGridContent: some View {
        let tiles = MirrorStudioCatalog.wardrobeTiles(
            for: selectedCategory,
            speciesId: draft.speciesId,
            catalog: catalog
        )
        return LazyVGrid(columns: threeColumns, spacing: 10) {
            ForEach(tiles) { tile in
                let equipped = MirrorStudioCatalog.equippedPart(
                    for: tile.slot,
                    identity: draft,
                    catalog: catalog
                )
                let isSelected = equipped == tile.part.partId
                let candidate = MirrorStudioCatalog.updateSlot(
                    MirrorIdentityDescriptor(
                        version: draft.version,
                        revision: draft.revision,
                        mode: .avatar,
                        speciesId: draft.speciesId,
                        parts: draft.parts,
                        tints: draft.tints,
                        fallbacks: draft.fallbacks,
                        phaseSeed: draft.phaseSeed
                    ),
                    slot: tile.slot,
                    partId: tile.part.partId
                )
                MirrorVisualPreviewTileView(
                    label: tile.part.name,
                    isSelected: isSelected,
                    identity: candidate,
                    catalog: catalog,
                    cropZone: tile.cropZone,
                    showGroundCrescent: false,
                    tileHeight: 118
                ) {
                    onTogglePart(tile.slot, tile.part.partId)
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 4)
        .padding(.bottom, 22)
    }

    private var moodGridContent: some View {
        let activeExpr = MirrorStudioCatalog.activeExpression(for: draft)
        let availableClips = MirrorStudioCatalog.poseClips.filter { catalog.clips[$0] != nil }
        let avatarBase = MirrorIdentityDescriptor(
            version: draft.version,
            revision: draft.revision,
            mode: .avatar,
            speciesId: draft.speciesId,
            parts: draft.parts,
            tints: draft.tints,
            fallbacks: draft.fallbacks,
            phaseSeed: draft.phaseSeed
        )

        return VStack(alignment: .leading, spacing: 14) {
            LazyVGrid(columns: threeColumns, spacing: 10) {
                ForEach(MirrorExpression.allCases, id: \.rawValue) { expr in
                    let isSelected = activeExpr == expr
                    let candidate = MirrorStudioCatalog.applyExpression(expr, to: avatarBase)
                    MirrorVisualPreviewTileView(
                        label: MirrorStudioCatalog.localizedExpressionTitle(expr),
                        isSelected: isSelected,
                        identity: candidate,
                        catalog: catalog,
                        cropZone: .face,
                        showGroundCrescent: false,
                        tileHeight: 114
                    ) {
                        onSelectExpression(isSelected ? nil : expr)
                    }
                }
            }

            if !availableClips.isEmpty {
                Text("Live motion")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .padding(.leading, 2)

                LazyVGrid(columns: threeColumns, spacing: 10) {
                    ForEach(availableClips, id: \.self) { clipId in
                        MirrorVisualPreviewTileView(
                            label: MirrorStudioCatalog.localizedClipName(clipId),
                            isSelected: previewClipId == clipId,
                            identity: avatarBase,
                            catalog: catalog,
                            cropZone: .fullBody,
                            showGroundCrescent: true,
                            tileHeight: 116,
                            activeClips: [MirrorActiveClipInstance(clipId: clipId)]
                        ) {
                            onSelectClip(clipId)
                        }
                    }
                }
            }

            MirrorIdentityModeSectionView(
                selectedMode: draft.mode,
                onSelectMode: onSelectMode
            )
        }
        .padding(.horizontal, 16)
        .padding(.top, 4)
        .padding(.bottom, 22)
    }
}

struct MirrorVisualPreviewTileView: View {
    let label: String
    let isSelected: Bool
    let identity: MirrorIdentityDescriptor
    let catalog: MirrorCatalog
    let cropZone: MirrorPreviewCropZone
    let showGroundCrescent: Bool
    let tileHeight: CGFloat
    var activeClips: [MirrorActiveClipInstance] = []
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                GeometryReader { proxy in
                    let translation = cropZone.computeTranslation(in: proxy.size)
                    ZStack {
                        if showGroundCrescent {
                            Ellipse()
                                .fill(VipiDesign.separator.opacity(0.55))
                                .frame(
                                    width: proxy.size.width * 0.66,
                                    height: proxy.size.height * 0.14
                                )
                                .position(
                                    x: proxy.size.width * 0.5,
                                    y: proxy.size.height * 0.88
                                )
                        }
                        MirrorAvatarCanvas(
                            identity: identity,
                            catalog: catalog,
                            surface: .mirrorStudio,
                            activeClips: activeClips,
                            explicitReduceMotion: true,
                            showHybridCornerBadge: false,
                            borderless: true,
                            framing: .fullBody,
                            viewAngle: .front
                        )
                        .scaleEffect(cropZone.zoom)
                        .offset(x: translation.width, y: translation.height)
                    }
                    .frame(width: proxy.size.width, height: proxy.size.height)
                    .clipped()
                }

                Text(verbatim: label)
                    .font(.caption2.weight(isSelected ? .semibold : .medium))
                    .foregroundStyle(isSelected ? VipiDesign.highlight : VipiDesign.ink)
                    .lineLimit(1)
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 7)
            .frame(maxWidth: .infinity)
            .frame(height: tileHeight)
            .background(
                isSelected ? VipiDesign.outgoingBubble.opacity(0.55) : VipiDesign.canvas,
                in: RoundedRectangle(cornerRadius: 18)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 18).stroke(
                    isSelected ? VipiDesign.highlight : VipiDesign.separator.opacity(0.7),
                    lineWidth: isSelected ? 2 : 1
                )
            )
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

/// Floating vertical Snapchat-style color swatch rail overlaid along the right edge of the live
/// stage when the palette button is toggled open.
struct MirrorFloatingColorRailView: View {
    let draft: MirrorIdentityDescriptor
    let selectedChannel: MirrorTintChannel
    let onCycleChannel: () -> Void
    let onSelectSwatch: (String, String) -> Void
    let onResetTints: () -> Void

    var body: some View {
        let activeToken = draft.tints[selectedChannel.rawValue]
        ScrollView(.vertical, showsIndicators: false) {
            VStack(spacing: 2) {
                Button(action: onCycleChannel) {
                    Text(verbatim: String(selectedChannel.localizedTitle.prefix(3)))
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(VipiDesign.highlight)
                        .frame(width: 44, height: 44)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text(verbatim: selectedChannel.localizedTitle))

                ForEach(selectedChannel.swatches, id: \.self) { token in
                    swatchButton(token: token, activeToken: activeToken)
                }

                if !draft.tints.isEmpty {
                    Button(action: onResetTints) {
                        Image(systemName: "arrow.counterclockwise")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(VipiDesign.secondary)
                            .frame(width: 44, height: 44)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text("Reset colors"))
                }
            }
            .padding(.vertical, 6)
        }
        .frame(width: 48)
        .frame(maxHeight: 176)
        .background(VipiDesign.surface.opacity(0.90), in: RoundedRectangle(cornerRadius: 24))
        .shadow(color: VipiDesign.ink.opacity(0.12), radius: 8, y: 2)
    }

    private func swatchButton(token: String, activeToken: String?) -> some View {
        let color = MirrorVectorGraphics.parseColor(hex: token) ?? VipiDesign.subdued
        let isSelected = activeToken?.caseInsensitiveCompare(token) == .orderedSame
        let a11y = String(
            format: String(localized: "%1$@ color %2$@"),
            selectedChannel.localizedTitle,
            token
        )
        return Button {
            onSelectSwatch(selectedChannel.rawValue, token)
        } label: {
            ZStack {
                Circle()
                    .fill(color)
                    .frame(width: 28, height: 28)
                Circle()
                    .stroke(
                        isSelected ? VipiDesign.highlight : VipiDesign.outline,
                        lineWidth: isSelected ? 2.5 : 1
                    )
                    .frame(width: 28, height: 28)
                if isSelected {
                    Image(systemName: "checkmark")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(VipiDesign.ink)
                }
            }
            .frame(width: 44, height: 44)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(verbatim: a11y))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

struct MirrorIdentityModeSectionView: View {
    let selectedMode: MirrorIdentityMode
    let onSelectMode: (MirrorIdentityMode) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("How friends see you")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)

            HStack(spacing: 8) {
                ForEach(MirrorIdentityMode.allCases, id: \.rawValue) { mode in
                    let isSelected = selectedMode == mode
                    Button {
                        onSelectMode(mode)
                    } label: {
                        Text(verbatim: Self.localizedModeTitle(mode))
                            .font(.footnote.weight(isSelected ? .semibold : .medium))
                            .foregroundStyle(isSelected ? VipiDesign.onHighlight : VipiDesign.ink)
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .background(
                                isSelected ? VipiDesign.highlight : VipiDesign.canvas,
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
        }
        .padding(.top, 8)
    }

    private static func localizedModeTitle(_ mode: MirrorIdentityMode) -> String {
        switch mode {
        case .avatar: return String(localized: "Avatar")
        case .photo: return String(localized: "Photo")
        case .hybrid: return String(localized: "Hybrid")
        }
    }
}

struct MirrorGiftTryOnSheetView: View {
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
                                clipId: envelope.previewClipId ?? "wave_hi"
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
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .foregroundStyle(VipiDesign.onHighlight)
                            .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 14))
                    }
                    .buttonStyle(VipiPressStyle())

                    Button {
                        onPreviewOnStage(previewIdentity)
                    } label: {
                        Text("Preview on Stage")
                            .font(.body.weight(.semibold))
                            .frame(maxWidth: .infinity, minHeight: 48)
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
                        .frame(minHeight: 44)
                }
            }
            .padding(24)
        }
        .background(VipiDesign.surface.ignoresSafeArea())
        .presentationDetents([.medium, .large])
    }
}
