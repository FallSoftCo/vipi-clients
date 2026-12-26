import SwiftUI
import VipiCore

struct MirrorWardrobeSectionView: View {
    let draft: MirrorIdentityDescriptor
    let catalog: MirrorCatalog
    let selectedTab: MirrorWardrobeTab
    let previewClipId: String
    let onSelectTab: (MirrorWardrobeTab) -> Void
    let onEquipPart: (String, String?) -> Void
    let onSelectExpression: (MirrorExpression?) -> Void
    let onSelectClip: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Wardrobe")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MirrorWardrobeTab.allCases) { tab in
                        MirrorSelectablePillView(
                            title: tab.localizedTitle,
                            isSelected: selectedTab == tab
                        ) {
                            onSelectTab(tab)
                        }
                    }
                }
            }

            if selectedTab == .expression {
                expressionAndMotionBody
            } else {
                ForEach(MirrorStudioCatalog.slotGroups(for: selectedTab), id: \.slot) { group in
                    wardrobeSlotRow(group: group)
                }
            }
        }
    }

    private var expressionAndMotionBody: some View {
        let activeExpr = MirrorStudioCatalog.activeExpression(for: draft)
        return VStack(alignment: .leading, spacing: 10) {
            MirrorFlowLayout(spacing: 8) {
                MirrorSelectablePillView(
                    title: String(localized: "None"),
                    isSelected: activeExpr == nil
                ) {
                    onSelectExpression(nil)
                }
                ForEach(MirrorExpression.allCases, id: \.rawValue) { expr in
                    MirrorSelectablePillView(
                        title: MirrorStudioCatalog.localizedExpressionTitle(expr),
                        isSelected: activeExpr == expr
                    ) {
                        onSelectExpression(expr)
                    }
                }
            }
            Text("Live motion")
                .font(.footnote.weight(.medium))
                .foregroundStyle(VipiDesign.secondary)

            MirrorFlowLayout(spacing: 8) {
                ForEach(
                    MirrorStudioCatalog.poseClips.filter { catalog.clips[$0] != nil },
                    id: \.self
                ) { clipId in
                    MirrorSelectablePillView(
                        title: MirrorStudioCatalog.localizedClipName(clipId),
                        isSelected: previewClipId == clipId
                    ) {
                        onSelectClip(clipId)
                    }
                }
            }
        }
    }

    private func wardrobeSlotRow(group: MirrorSlotGroupSpec) -> some View {
        let defaults = catalog.species[draft.speciesId]?.defaultParts ?? [:]
        let explicit = draft.parts[group.slot]
        let defaultNonAnatomy: String? = defaults[group.slot].flatMap { candidate in
            MirrorStudioCatalog.isAnatomyDefaultPart(candidate, slot: group.slot, catalog: catalog)
                ? nil : candidate
        }
        let currentPartId: String? =
            explicit == MirrorPolicy.removedPartSentinel ? nil : (explicit ?? defaultNonAnatomy)
        let partsForSlot = MirrorStudioCatalog.wardrobeParts(
            for: group.slot,
            speciesId: draft.speciesId,
            catalog: catalog
        )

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
                        onEquipPart(group.slot, nil)
                    }
                }
                ForEach(partsForSlot, id: \.partId) { part in
                    MirrorSelectablePillView(
                        title: part.name,
                        isSelected: currentPartId == part.partId
                    ) {
                        onEquipPart(group.slot, part.partId)
                    }
                }
            }
        }
    }
}

struct MirrorTintSectionView: View {
    let draft: MirrorIdentityDescriptor
    let selectedChannel: MirrorTintChannel
    let onSelectChannel: (MirrorTintChannel) -> Void
    let onSelectSwatch: (String, String) -> Void
    let onResetTints: () -> Void

    var body: some View {
        let activeToken = draft.tints[selectedChannel.rawValue]
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Guava & Ink palette")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Spacer()
                if !draft.tints.isEmpty {
                    Button(action: onResetTints) {
                        Text("Reset colors")
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(VipiDesign.highlight)
                            .frame(minHeight: 44)
                    }
                }
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(MirrorTintChannel.allCases) { channel in
                        MirrorSelectablePillView(
                            title: channel.localizedTitle,
                            isSelected: selectedChannel == channel
                        ) {
                            onSelectChannel(channel)
                        }
                    }
                }
            }

            MirrorFlowLayout(spacing: 12) {
                ForEach(selectedChannel.swatches, id: \.self) { token in
                    swatchButton(token: token, activeToken: activeToken)
                }
            }
        }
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
            selectedChannel.localizedTitle,
            token
        )
        return Button {
            onSelectSwatch(selectedChannel.rawValue, token)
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
}

struct MirrorIdentityModeSectionView: View {
    let selectedMode: MirrorIdentityMode
    let onSelectMode: (MirrorIdentityMode) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("How friends see you")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)

            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) { modeButtons }
                VStack(spacing: 8) { modeButtons }
            }

            Text(verbatim: Self.localizedModeHint(selectedMode))
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    @ViewBuilder
    private var modeButtons: some View {
        ForEach(MirrorIdentityMode.allCases, id: \.rawValue) { mode in
            let isSelected = selectedMode == mode
            Button {
                onSelectMode(mode)
            } label: {
                Text(verbatim: Self.localizedModeTitle(mode))
                    .font(.subheadline.weight(isSelected ? .semibold : .regular))
                    .foregroundStyle(isSelected ? VipiDesign.onHighlight : VipiDesign.ink)
                    .frame(maxWidth: .infinity, minHeight: 44)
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
}

struct MirrorGiftActionsSectionView: View {
    let onExportGift: () -> Void
    let onOpenTryOn: () -> Void

    var body: some View {
        VStack(spacing: 10) {
            Button(action: onExportGift) {
                HStack(spacing: 8) {
                    Image(systemName: "gift")
                    Text("Export Gift (.vipiavatarpack)")
                        .font(.subheadline.weight(.semibold))
                }
                .frame(maxWidth: .infinity, minHeight: 48)
                .foregroundStyle(VipiDesign.onHighlight)
                .background(VipiDesign.highlight, in: RoundedRectangle(cornerRadius: 16))
            }
            .buttonStyle(VipiPressStyle())

            Button(action: onOpenTryOn) {
                HStack(spacing: 8) {
                    Image(systemName: "eye")
                    Text("Try On Gift")
                        .font(.subheadline.weight(.semibold))
                }
                .frame(maxWidth: .infinity, minHeight: 48)
                .foregroundStyle(VipiDesign.highlight)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(VipiDesign.highlight, lineWidth: 1))
            }
            .buttonStyle(VipiPressStyle())
        }
    }
}

struct MirrorSelectablePillView: View {
    let title: String
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(verbatim: title)
                .font(.footnote.weight(isSelected ? .semibold : .regular))
                .foregroundStyle(isSelected ? VipiDesign.onHighlight : VipiDesign.ink)
                .padding(.horizontal, 15)
                .frame(minHeight: 44)
                .background(
                    isSelected ? VipiDesign.highlight : VipiDesign.surface.opacity(0.78),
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

/// Dynamic Type AX3-safe wrapping layout for wardrobe pills and tint swatches.
struct MirrorFlowLayout: Layout {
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
