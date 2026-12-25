import CoreGraphics
import SwiftUI
import UIKit
import VipiCore

/// Top-bar frosted toggle pill for on-demand photo text OCR immersion (`>= 44pt` hit target).
struct PhotoTextReadToggleButton: View {
    let isActive: Bool
    let isLoading: Bool
    let blockCount: Int
    let canRunOcr: Bool
    let onToggle: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Button {
            withVipiAnimation(
                VipiMotion.inkCrossfade,
                reduceMotion: reduceMotion,
                reduced: VipiMotion.reducedFade
            ) {
                onToggle()
            }
        } label: {
            HStack(spacing: 5) {
                if isLoading {
                    ProgressView()
                        .controlSize(.mini)
                        .tint(.white)
                } else {
                    Image(systemName: "doc.text.viewfinder")
                        .font(.footnote.weight(.semibold))
                }
                Text("Text")
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                if isActive && blockCount > 0 {
                    Text(blockCount, format: .number)
                        .font(.caption2.weight(.bold))
                        .monospacedDigit()
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(PhotoTextStyle.warmAccent.opacity(0.28), in: Capsule())
                }
            }
            .foregroundStyle(isActive ? .white : .white.opacity(canRunOcr ? 0.80 : 0.56))
            .padding(.horizontal, 10)
            .frame(minHeight: 44)
            .background {
                ZStack {
                    Capsule().fill(.ultraThinMaterial)
                    Capsule().fill(Color.black.opacity(isActive ? 0.44 : 0.30))
                }
            }
            .overlay(
                Capsule().strokeBorder(
                    isActive ? PhotoTextStyle.warmAccent.opacity(0.58) : PhotoTextStyle.pillBorder,
                    lineWidth: isActive ? 1.1 : 0.75))
        }
        .buttonStyle(VipiPressStyle())
        .fixedSize(horizontal: true, vertical: false)
        .layoutPriority(1)
        .accessibilityLabel("Read text")
        .accessibilityValue(isActive ? String(localized: "On") : String(localized: "Off"))
        .accessibilityHint("Double-tap to read and translate text in this photo.")
        .accessibilityIdentifier("photo-text-ocr-toggle")
    }
}

/// Scene-routed photo text OCR overlay layer inside `FullScreenPhotoViewer`:
/// - `.inlineOverlay`: oriented `OcrQuad` matched-backdrop cards with WCAG AA ink, Hold-to-Reveal,
///   and tap-to-peek with explicit Speaker playback.
/// - `.sheet`: subtle oriented highlight outlines on the photo + calm reading-order sheet.
/// - `.peekCaption`: translucent bottom caption card without opaque patches over busy memes.
struct PhotoTextOverlayView: View {
    let image: CGImage
    let viewport: PhotoViewportState
    let controller: PhotoTextOverlayController

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var imageSize: PhotoVisionSize {
        PhotoVisionSize(width: Double(image.width), height: Double(image.height))
    }

    private var containerSize: PhotoVisionSize {
        PhotoVisionSize(width: Double(viewport.containerSize.width), height: Double(viewport.containerSize.height))
    }

    private var transform: PhotoVisionViewportTransform {
        PhotoVisionViewportTransform(
            scale: Double(viewport.scale),
            offsetX: Double(viewport.offset.width),
            offsetY: Double(viewport.offset.height),
            dismissDragY: Double(viewport.dismissDragY))
    }

    private var safeBounds: PhotoVisionRect {
        let topMargin = Double(viewport.topSafeInset) + (viewport.chromeVisible ? 70.0 : 20.0)
        let captionSpace =
            viewport.hasCaption && viewport.chromeVisible
            ? max(32.0, Double(viewport.captionHeight) + 12.0)
            : 32.0
        let bottomMargin = Double(viewport.bottomSafeInset) + captionSpace
        let horizontalMargin = 16.0
        let width = max(40.0, containerSize.width - horizontalMargin * 2.0)
        let height = max(40.0, containerSize.height - topMargin - bottomMargin)
        return PhotoVisionRect(x: horizontalMargin, y: topMargin, width: width, height: height)
    }

    private var fittedImageRect: PhotoVisionRect {
        PhotoVisionLayout.fittedImageRect(imageSize: imageSize, containerSize: containerSize)
    }

    var body: some View {
        ZStack {
            if controller.isActive {
                switch controller.presentationMode {
                case .inlineOverlay:
                    inlineOverlayLayer
                case .sheet:
                    sheetOutlineLayer
                case .peekCaption:
                    peekCaptionLayer
                }

                if let peek = controller.activePeekBlock, controller.presentationMode != .peekCaption {
                    PhotoTextPeekCard(
                        item: peek,
                        isSpeaking: controller.isSpeakingBlock(peek.id),
                        showingReading: controller.showingReadingBlockIDs.contains(peek.id),
                        safeBounds: safeBounds,
                        bottomMargin: CGFloat(max(0.0, containerSize.height - safeBounds.maxY)),
                        onSpeak: { controller.speakBlock(peek) },
                        onToggleReading: { controller.toggleReading(for: peek.id) },
                        onClose: { controller.setPeekingBlock(nil) }
                    )
                    .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.95)))
                }

                if controller.isQuotaPaused, controller.activeQuotaCoordinator?.showsSubtlePausedGlyph == true {
                    VStack(spacing: 0) {
                        Button {
                            controller.requestUnlockCheckout()
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "sparkles")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(PhotoTextStyle.warmAccent)
                                Text("Immersion paused")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.white)
                            }
                            .padding(.horizontal, 14)
                            .frame(minHeight: 44)
                            .background {
                                ZStack {
                                    Capsule().fill(.ultraThinMaterial)
                                    Capsule().fill(Color.black.opacity(0.54))
                                }
                            }
                            .overlay(Capsule().strokeBorder(PhotoTextStyle.warmAccent.opacity(0.45), lineWidth: 1))
                        }
                        .buttonStyle(VipiPressStyle())
                        .padding(.top, CGFloat(safeBounds.minY) + 4)
                        .accessibilityIdentifier("photo-text-quota-paused-pill")
                        Spacer(minLength: 0)
                    }
                    .transition(.opacity)
                }

                if let notice = controller.calmNotice, !notice.isEmpty {
                    VStack(spacing: 0) {
                        PhotoTextCalmNoticeBanner(message: notice) {
                            controller.dismissNotice()
                        }
                        .padding(.top, CGFloat(safeBounds.minY) + 4)
                        .padding(.horizontal, 16)
                        Spacer(minLength: 0)
                    }
                    .transition(.opacity)
                }

                if controller.presentationMode == .sheet, !controller.isSheetPresented,
                    !controller.resolvedBlocks.isEmpty
                {
                    VStack(spacing: 0) {
                        Spacer(minLength: 0)
                        reopenSheetPill
                            .padding(.bottom, CGFloat(containerSize.height - safeBounds.maxY) + 10)
                    }
                    .transition(.opacity)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .opacity(abs(viewport.dismissDragY) > 12 ? 0.25 : 1.0)
        .onChange(of: viewport.isInteracting) { _, interacting in
            if interacting {
                controller.revealedBlockID = nil
                controller.peekingBlockID = nil
            }
        }
        .sheet(
            isPresented: Binding(
                get: { controller.isActive && controller.isSheetPresented && !controller.isQuotaPaused },
                set: { controller.isSheetPresented = $0 }
            )
        ) {
            PhotoTextTranslatedSheet(controller: controller)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
                .presentationBackgroundInteraction(.enabled(upThrough: .medium))
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: controller.isActive)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: controller.peekingBlockID)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: controller.calmNotice)
    }

    // MARK: - Inline Oriented Quad Overlay (Clean Screenshots & Simple Signs)

    @ViewBuilder private var inlineOverlayLayer: some View {
        let fitted = fittedImageRect
        Group {
            ForEach(controller.resolvedBlocks) { item in
                if PhotoTextOverlayLayout.isBlockReadableAtZoom(
                    item.block,
                    imageSize: imageSize,
                    containerSize: containerSize,
                    transform: transform
                ), item.expansionFit.status != .overflowCollision {
                    let vpQuad = PhotoTextOverlayLayout.viewportQuad(
                        for: item.block.quad,
                        imageSize: imageSize,
                        containerSize: containerSize,
                        transform: transform)
                    let baseFontPx =
                        (item.block.averageLineHeightNorm / 1000.0)
                        * fitted.height
                        * transform.scale
                        * item.expansionFit.fontScale
                        * 0.80
                    let fontSize = CGFloat(min(max(baseFontPx, 10.0), 32.0))
                    let cardWidth = CGFloat(max(44.0, vpQuad.edgeWidth))
                    let maxAvailWidth = CGFloat(
                        max(
                            Double(cardWidth),
                            (item.expansionFit.availableWidthNorm / 1000.0) * fitted.width * transform.scale))
                    let cardHeight = CGFloat(max(20.0, vpQuad.edgeHeight))
                    let isRevealing = controller.revealedBlockID == item.id
                    let isPeeking = controller.peekingBlockID == item.id
                    let isSpeaking = controller.isSpeakingBlock(item.id)
                    let showingReading = controller.showingReadingBlockIDs.contains(item.id)

                    PhotoTextInlineCardView(
                        item: item,
                        fontSize: fontSize,
                        minWidth: cardWidth + 10,
                        maxWidth: min(max(maxAvailWidth, cardWidth + 10), max(cardWidth * 1.15, cardWidth + 10)),
                        minHeight: cardHeight + 8,
                        isRevealing: isRevealing,
                        isSelected: isPeeking || isSpeaking,
                        showingReading: showingReading,
                        onTap: {
                            UIImpactFeedbackGenerator(style: .light).impactOccurred()
                            controller.setPeekingBlock(item.id)
                        },
                        onHoldRevealChanged: { holding in
                            if holding { VipiHaptics.immersionRevealHold() }
                            controller.setRevealingBlock(item.id, active: holding)
                        }
                    )
                    .rotationEffect(.radians(vpQuad.angleRadians))
                    .position(x: CGFloat(vpQuad.center.x), y: CGFloat(vpQuad.center.y))
                }
            }
        }
        .allowsHitTesting(!viewport.isInteracting)
    }

    // MARK: - Sheet Mode Subtle Quad Outlines (Dense Menus & Overflowing Docs)

    private var sheetOutlineLayer: some View {
        ZStack {
            Canvas { context, _ in
                for item in controller.resolvedBlocks {
                    let q = PhotoTextOverlayLayout.viewportQuad(
                        for: item.block.quad,
                        imageSize: imageSize,
                        containerSize: containerSize,
                        transform: transform)
                    let path = quadPath(q)
                    let highlighted = controller.peekingBlockID == item.id || controller.isSpeakingBlock(item.id)
                    context.stroke(
                        path,
                        with: .color(Color.black.opacity(0.42)),
                        lineWidth: highlighted ? 3.5 : 2.2)
                    context.stroke(
                        path,
                        with: .color(PhotoTextStyle.warmAccent.opacity(highlighted ? 0.95 : 0.62)),
                        lineWidth: highlighted ? 2.0 : 1.2)
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)

            Group {
                ForEach(controller.resolvedBlocks) { item in
                    let q = PhotoTextOverlayLayout.viewportQuad(
                        for: item.block.quad,
                        imageSize: imageSize,
                        containerSize: containerSize,
                        transform: transform)
                    Color.clear
                        .frame(width: CGFloat(max(36.0, q.edgeWidth)), height: CGFloat(max(28.0, q.edgeHeight)))
                        .contentShape(Rectangle())
                        .onTapGesture {
                            UIImpactFeedbackGenerator(style: .light).impactOccurred()
                            controller.setPeekingBlock(item.id)
                        }
                        .rotationEffect(.radians(q.angleRadians))
                        .position(x: CGFloat(q.center.x), y: CGFloat(q.center.y))
                        .accessibilityHidden(true)
                }
            }
            .allowsHitTesting(!viewport.isInteracting)
        }
    }

    // MARK: - Peek Caption Mode (Busy Memes — Zero Opaque Patches Over Focal Photo)

    private var peekCaptionLayer: some View {
        ZStack {
            Canvas { context, _ in
                for item in controller.resolvedBlocks {
                    let q = PhotoTextOverlayLayout.viewportQuad(
                        for: item.block.quad,
                        imageSize: imageSize,
                        containerSize: containerSize,
                        transform: transform)
                    let path = quadPath(q)
                    context.stroke(path, with: .color(Color.black.opacity(0.35)), lineWidth: 2.0)
                    context.stroke(path, with: .color(PhotoTextStyle.warmAccent.opacity(0.45)), lineWidth: 1.0)
                }
            }
            .allowsHitTesting(false)
            .accessibilityHidden(true)

            if !controller.resolvedBlocks.isEmpty {
                VStack(spacing: 0) {
                    Spacer(minLength: 0)
                    PhotoTextMemeCaptionCard(controller: controller)
                        .padding(.horizontal, 16)
                        .padding(.bottom, CGFloat(containerSize.height - safeBounds.maxY) + 10)
                }
                .allowsHitTesting(!viewport.isInteracting)
            }
        }
    }

    private var reopenSheetPill: some View {
        Button {
            controller.isSheetPresented = true
        } label: {
            HStack(spacing: 8) {
                Image(systemName: "doc.text")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(PhotoTextStyle.warmAccent)
                Text("Translated text")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.white)
                Text(controller.resolvedBlocks.count, format: .number)
                    .font(.caption2.weight(.bold))
                    .monospacedDigit()
                    .foregroundStyle(.white)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(PhotoTextStyle.warmAccent.opacity(0.28), in: Capsule())
            }
            .padding(.horizontal, 16)
            .frame(minHeight: 44)
            .background {
                ZStack {
                    Capsule().fill(.ultraThinMaterial)
                    Capsule().fill(Color.black.opacity(0.54))
                }
            }
            .overlay(Capsule().strokeBorder(PhotoTextStyle.warmAccent.opacity(0.50), lineWidth: 1))
            .shadow(color: .black.opacity(0.35), radius: 10, y: 3)
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityIdentifier("photo-text-reopen-sheet")
    }

    private func quadPath(_ q: PhotoVisionViewportQuad) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: q.topLeft.x, y: q.topLeft.y))
        path.addLine(to: CGPoint(x: q.topRight.x, y: q.topRight.y))
        path.addLine(to: CGPoint(x: q.bottomRight.x, y: q.bottomRight.y))
        path.addLine(to: CGPoint(x: q.bottomLeft.x, y: q.bottomLeft.y))
        path.closeSubpath()
        return path
    }
}

private struct PhotoTextInlineCardView: View {
    let item: ResolvedPhotoTextBlock
    let fontSize: CGFloat
    let minWidth: CGFloat
    let maxWidth: CGFloat
    let minHeight: CGFloat
    let isRevealing: Bool
    let isSelected: Bool
    let showingReading: Bool
    let onTap: () -> Void
    let onHoldRevealChanged: (Bool) -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @GestureState private var isHolding = false
    @State private var lastHoldEndedAt: Date = .distantPast

    private var showTransparentReveal: Bool {
        isRevealing && item.revealsUnderlyingPhotoText
    }

    private var displayedText: String {
        if isRevealing && !item.revealsUnderlyingPhotoText {
            return item.revealText
        }
        return item.primaryText(showingReading: showingReading)
    }

    var body: some View {
        let corner: CGFloat = item.appearance.style == .inPlaceMatchedCard ? 6 : 10
        let rawArgb = item.appearance.backdropArgb
        let backdrop =
            item.appearance.style == .inPlaceMatchedCard
            ? PhotoTextStyle.color(argb: 0xFF00_0000 | (rawArgb & 0x00FF_FFFF))
            : PhotoTextStyle.color(argb: rawArgb)
        let ink = PhotoTextStyle.color(argb: item.appearance.inkArgb)

        Text(verbatim: displayedText)
            .font(.system(size: fontSize, weight: .medium))
            .foregroundStyle(isRevealing && !showTransparentReveal ? .white : ink)
            .multilineTextAlignment(.leading)
            .lineLimit(max(1, item.expansionFit.renderedLines + 1))
            .minimumScaleFactor(0.76)
            .opacity(showTransparentReveal ? 0.04 : 1.0)
            .padding(.horizontal, 6)
            .padding(.vertical, 3)
            .frame(minWidth: minWidth, maxWidth: maxWidth, minHeight: minHeight, alignment: .leading)
            .background {
                RoundedRectangle(cornerRadius: corner, style: .continuous)
                    .fill(
                        showTransparentReveal
                            ? Color.black.opacity(0.05)
                            : (isRevealing ? PhotoTextStyle.revealBackdrop : backdrop))
            }
            .overlay(
                RoundedRectangle(cornerRadius: corner, style: .continuous)
                    .strokeBorder(
                        (isRevealing || isSelected) ? PhotoTextStyle.warmAccent : Color.white.opacity(0.14),
                        lineWidth: (isRevealing || isSelected) ? 1.5 : 0.75)
            )
            .contentShape(Rectangle())
            .highPriorityGesture(
                TapGesture(count: 1).onEnded {
                    if Date().timeIntervalSince(lastHoldEndedAt) > 0.2 {
                        onTap()
                    }
                }
            )
            .simultaneousGesture(
                LongPressGesture(minimumDuration: 0.24)
                    .sequenced(before: DragGesture(minimumDistance: 0))
                    .updating($isHolding) { value, state, _ in
                        if case .second(true, _) = value {
                            state = true
                        }
                    }
            )
            .onChange(of: isHolding) { old, holding in
                if old && !holding { lastHoldEndedAt = Date() }
                onHoldRevealChanged(holding)
            }
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: isRevealing)
            .accessibilityElement(children: .ignore)
            .accessibilityAddTraits(.isButton)
            .accessibilityLabel(Text(verbatim: item.translatedText))
            .accessibilityHint("Tap to inspect and listen. Hold to reveal original photo text.")
            .accessibilityAction(named: Text("Show original")) {
                onHoldRevealChanged(!isRevealing)
            }
            .accessibilityIdentifier("photo-text-block-\(item.id)")
    }
}
