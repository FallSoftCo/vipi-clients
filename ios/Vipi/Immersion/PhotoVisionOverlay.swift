import CoreGraphics
import SwiftUI
import UIKit
import VipiCore

/// Conversation photo button that presents the edge-to-edge `FullScreenPhotoViewer` clean by
/// default (zero auto-overlay clutter) with on-demand Photo Text OCR ("Read text") and Photo
/// Vision Labels toggles in top chrome.
struct ImmersionPhotoButton: View {
    let photo: AttachmentManifest
    let available: Bool
    let senderName: String
    let timestamp: Date
    let caption: String?
    let vault: MessageVault?
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let knownLanguage: String
    let targetLanguage: String
    var zoomSourceID: String? = nil
    var zoomNamespace: Namespace.ID? = nil
    var onOpen: (() -> Void)? = nil
    var loadThumbnail: (() async -> CGImage?)? = nil
    var onSplitReceipt: ((ReceiptParseResult) -> Void)? = nil
    let load: () async throws -> CGImage

    @State private var labelsVisible = false
    @State private var textReadingActive = false
    @State private var model: PhotoVisionOverlayModel?
    @State private var textController: PhotoTextOverlayController?
    @State private var pendingReceiptForSplit: ReceiptParseResult?
    @State private var recallModel = PhotoVisionRecallModel()

    private var thumbnailAspectRatio: CGFloat? {
        guard let w = photo.width, let h = photo.height, w > 0, h > 0 else { return nil }
        return CGFloat(w) / CGFloat(h)
    }

    private var displayedLabelCount: Int {
        guard labelsVisible, let tags = model?.tags, !tags.isEmpty else { return 0 }
        return tags.count
    }

    private var scriptCanRunOcr: Bool {
        if let textController { return textController.scriptSupport.canRunOcr }
        return PhotoTextOverlayLayout.assessScriptSupport(
            practiceLanguage: targetLanguage,
            nativeLanguage: knownLanguage
        ).canRunOcr
    }

    var body: some View {
        ConversationPhotoButton(
            available: available,
            senderName: senderName,
            timestamp: timestamp,
            caption: caption,
            thumbnailAspectRatio: thumbnailAspectRatio,
            zoomSourceID: zoomSourceID,
            zoomNamespace: zoomNamespace,
            onOpen: onOpen,
            onDismiss: {
                model?.teardown()
                model = nil
                textController?.teardown()
                textController = nil
                labelsVisible = false
                textReadingActive = false
                recallModel.reset()
                if let pending = pendingReceiptForSplit {
                    pendingReceiptForSplit = nil
                    onSplitReceipt?(pending)
                }
            },
            loadThumbnail: loadThumbnail,
            load: load
        ) {
            HStack(spacing: 6) {
                PhotoTextReadToggleButton(
                    isActive: textReadingActive,
                    isLoading: textController?.isLoading ?? false,
                    blockCount: textController?.resolvedBlocks.count ?? 0,
                    canRunOcr: scriptCanRunOcr
                ) {
                    textReadingActive.toggle()
                }

                if labelsVisible && displayedLabelCount > 0 {
                    PhotoVisionRecallToggleButton(isActive: recallModel.recallMode) {
                        recallModel.toggleRecallMode()
                    }
                }

                PhotoVisionLabelsToggleButton(
                    labelsVisible: $labelsVisible,
                    isAnalyzing: model?.isAnalyzing ?? false,
                    tagCount: displayedLabelCount)
            }
        } viewportOverlay: { image, viewport in
            PhotoVisionOverlayHost(
                image: image,
                viewport: viewport,
                attachmentID: photo.id,
                vault: vault,
                immersion: immersion,
                speech: speech,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                labelsVisible: labelsVisible,
                textReadingActive: textReadingActive,
                model: $model,
                textController: $textController,
                recallModel: recallModel,
                onRequestSplitReceipt: onSplitReceipt != nil
                    ? { receipt in pendingReceiptForSplit = receipt }
                    : nil)
        }
    }
}

/// Top-level full-screen photo viewer wrapper hosting `FullScreenPhotoViewer` + OCR/Labels/Receipt
/// overlays outside `LazyVStack` rows so async photo loads never suffer row-recycled cover dismissal.
struct ImmersionFullScreenPhotoViewer: View {
    let photo: AttachmentManifest
    let senderName: String
    let timestamp: Date
    let caption: String?
    let vault: MessageVault?
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let knownLanguage: String
    let targetLanguage: String
    var onSplitReceipt: ((ReceiptParseResult) -> Void)? = nil
    let load: () async throws -> CGImage

    @State private var labelsVisible = false
    @State private var textReadingActive = false
    @State private var model: PhotoVisionOverlayModel?
    @State private var textController: PhotoTextOverlayController?
    @State private var pendingReceiptForSplit: ReceiptParseResult?
    @State private var recallModel = PhotoVisionRecallModel()

    private var displayedLabelCount: Int {
        guard labelsVisible, let tags = model?.tags, !tags.isEmpty else { return 0 }
        return tags.count
    }

    private var scriptCanRunOcr: Bool {
        if let textController { return textController.scriptSupport.canRunOcr }
        return PhotoTextOverlayLayout.assessScriptSupport(
            practiceLanguage: targetLanguage,
            nativeLanguage: knownLanguage
        ).canRunOcr
    }

    var body: some View {
        FullScreenPhotoViewer(
            load: load,
            senderName: senderName,
            timestamp: timestamp,
            caption: caption
        ) {
            HStack(spacing: 6) {
                PhotoTextReadToggleButton(
                    isActive: textReadingActive,
                    isLoading: textController?.isLoading ?? false,
                    blockCount: textController?.resolvedBlocks.count ?? 0,
                    canRunOcr: scriptCanRunOcr
                ) {
                    textReadingActive.toggle()
                }

                if labelsVisible && displayedLabelCount > 0 {
                    PhotoVisionRecallToggleButton(isActive: recallModel.recallMode) {
                        recallModel.toggleRecallMode()
                    }
                }

                PhotoVisionLabelsToggleButton(
                    labelsVisible: $labelsVisible,
                    isAnalyzing: model?.isAnalyzing ?? false,
                    tagCount: displayedLabelCount)
            }
        } viewportOverlay: { image, viewport in
            PhotoVisionOverlayHost(
                image: image,
                viewport: viewport,
                attachmentID: photo.id,
                vault: vault,
                immersion: immersion,
                speech: speech,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage,
                labelsVisible: labelsVisible,
                textReadingActive: textReadingActive,
                model: $model,
                textController: $textController,
                recallModel: recallModel,
                onRequestSplitReceipt: onSplitReceipt != nil
                    ? { receipt in pendingReceiptForSplit = receipt }
                    : nil)
        }
        .onDisappear {
            model?.teardown()
            model = nil
            textController?.teardown()
            textController = nil
            labelsVisible = false
            textReadingActive = false
            recallModel.reset()
            if let pending = pendingReceiptForSplit {
                pendingReceiptForSplit = nil
                onSplitReceipt?(pending)
            }
        }
    }
}

/// Top-bar frosted toggle pill controlling floating photo tag visibility (`>= 44pt` hit target).
struct PhotoVisionLabelsToggleButton: View {
    @Binding var labelsVisible: Bool
    let isAnalyzing: Bool
    let tagCount: Int
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Button {
            withVipiAnimation(
                VipiMotion.inkCrossfade,
                reduceMotion: reduceMotion,
                reduced: VipiMotion.reducedFade
            ) {
                labelsVisible.toggle()
            }
        } label: {
            HStack(spacing: 5) {
                if isAnalyzing {
                    ProgressView()
                        .controlSize(.mini)
                        .tint(.white)
                } else {
                    Image(systemName: "sparkles")
                        .font(.footnote.weight(.semibold))
                }
                Text("Labels")
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                if tagCount > 0 {
                    Text(tagCount, format: .number)
                        .font(.caption2.weight(.bold))
                        .monospacedDigit()
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(
                            labelsVisible ? PhotoVisionStyle.warmAccent.opacity(0.28) : Color.white.opacity(0.16),
                            in: Capsule())
                }
            }
            .foregroundStyle(labelsVisible ? .white : .white.opacity(0.76))
            .padding(.horizontal, 10)
            .frame(minHeight: 44)
            .background {
                ZStack {
                    Capsule().fill(.ultraThinMaterial)
                    Capsule().fill(Color.black.opacity(labelsVisible ? 0.44 : 0.30))
                }
            }
            .overlay(
                Capsule().strokeBorder(
                    labelsVisible ? PhotoVisionStyle.warmAccent.opacity(0.55) : PhotoVisionStyle.pillBorder,
                    lineWidth: labelsVisible ? 1.1 : 0.75))
        }
        .buttonStyle(VipiPressStyle())
        .fixedSize(horizontal: true, vertical: false)
        .layoutPriority(1)
        .accessibilityLabel("Photo labels")
        .accessibilityValue(labelsVisible ? String(localized: "On") : String(localized: "Off"))
        .accessibilityHint("Double-tap to show or hide photo labels.")
        .accessibilityIdentifier("photo-vision-labels-toggle")
    }
}

/// Mounts the per-viewer `PhotoVisionOverlayModel`, `PhotoTextOverlayController`, hidden
/// `ConversationTranslationTask` owners, and interactive overlays inside `FullScreenPhotoViewer`.
struct PhotoVisionOverlayHost: View {
    let image: CGImage
    let viewport: PhotoViewportState
    let attachmentID: String
    let vault: MessageVault?
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let knownLanguage: String
    let targetLanguage: String
    let labelsVisible: Bool
    let textReadingActive: Bool
    @Binding var model: PhotoVisionOverlayModel?
    @Binding var textController: PhotoTextOverlayController?
    var recallModel: PhotoVisionRecallModel? = nil
    var onRequestSplitReceipt: ((ReceiptParseResult) -> Void)? = nil

    @Environment(\.dismiss) private var dismissViewer
    @State private var dismissedReceiptPill = false
    @State private var fallbackCurrency = "USD"

    private var detectedReceipt: ReceiptParseResult? {
        guard onRequestSplitReceipt != nil, !dismissedReceiptPill,
            let lines = textController?.snapshot?.lines, !lines.isEmpty
        else { return nil }
        let parsed = ReceiptLayoutParser.parse(lines: lines, fallbackCurrency: fallbackCurrency)
        return parsed.isReceipt ? parsed : nil
    }

    private var fittedHeightPx: Double {
        let fitted = PhotoVisionLayout.fittedImageRect(
            imageSize: PhotoVisionSize(width: Double(image.width), height: Double(image.height)),
            containerSize: PhotoVisionSize(
                width: Double(viewport.containerSize.width),
                height: Double(viewport.containerSize.height)))
        return fitted.height > 0 ? fitted.height : max(480.0, Double(viewport.containerSize.height))
    }

    var body: some View {
        ZStack {
            if let activeText = textController {
                PhotoTextOverlayView(
                    image: image,
                    viewport: viewport,
                    controller: activeText
                )
                .background { ConversationTranslationTask(immersion: activeText.textImmersion) }
            }

            if let activeModel = model {
                PhotoVisionOverlay(
                    image: image,
                    viewport: viewport,
                    model: activeModel,
                    labelsVisible: labelsVisible,
                    textController: textController,
                    recallModel: recallModel,
                    vault: vault,
                    attachmentID: attachmentID,
                    targetLanguage: targetLanguage
                )
                .background { ConversationTranslationTask(immersion: activeModel.photoImmersion) }
            }

            if let receipt = detectedReceipt, let onRequestSplitReceipt, viewport.chromeVisible {
                VStack(spacing: 0) {
                    Spacer(minLength: 0)
                    PhotoReceiptSplitPill(
                        receipt: receipt,
                        onSplit: {
                            onRequestSplitReceipt(receipt)
                            dismissViewer()
                        },
                        onDismiss: { dismissedReceiptPill = true }
                    )
                    .padding(
                        .bottom,
                        max(24, viewport.bottomSafeInset + (viewport.hasCaption ? viewport.captionHeight + 14 : 18)))
                }
                .transition(.opacity)
            }
        }
        .task(id: "\(attachmentID)-\(knownLanguage)-\(targetLanguage)") {
            let createdModel = PhotoVisionOverlayModel(
                attachmentID: attachmentID,
                immersion: immersion,
                speech: speech,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage)
            let createdText = PhotoTextOverlayController(
                attachmentID: attachmentID,
                immersion: immersion,
                speech: speech,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage)
            model?.teardown()
            textController?.teardown()
            model = createdModel
            textController = createdText
            if labelsVisible {
                createdModel.start(image: image, vault: vault)
            }
            if textReadingActive {
                createdText.activate(
                    image: image,
                    viewportImageHeightPx: fittedHeightPx,
                    objectTags: createdModel.tags.filter { $0.kind == .object })
            }
        }
        .onChange(of: labelsVisible) { _, visible in
            if visible {
                model?.start(image: image, vault: vault)
            }
        }
        .task(id: attachmentID) {
            if let vault {
                let loadedCurrency = PeerPaymentProfileStore.loadOwn(in: vault).defaultCurrency
                if let normalized = PaymentHandleValidator.normalizeCurrency(loadedCurrency) {
                    fallbackCurrency = normalized
                }
            }
        }
        .onChange(of: textReadingActive) { _, active in
            guard let textController else { return }
            if active {
                textController.activate(
                    image: image,
                    viewportImageHeightPx: fittedHeightPx,
                    objectTags: model?.tags.filter { $0.kind == .object } ?? [])
            } else {
                textController.deactivate()
            }
        }
        .onDisappear {
            model?.teardown()
            model = nil
            textController?.teardown()
            textController = nil
        }
        .modifier(
            ImmersionQuotaSheetModifier(
                coordinator: immersion.quotaCoordinator ?? ImmersionQuotaCoordinator.active,
                hostTarget: .photoViewer,
                visiblePausedItemIds: { [] }
            )
        )
    }
}

/// Renders active tag bounding-box highlights, collision-free floating tag pills (coexisting cleanly
/// with scene-routed OCR regions by suppressing overlapping container pins and nudging concrete pins
/// clear), subtle leader dots, and the frosted peek card on long-press.
struct PhotoVisionOverlay: View {
    let image: CGImage
    let viewport: PhotoViewportState
    let model: PhotoVisionOverlayModel
    let labelsVisible: Bool
    var textController: PhotoTextOverlayController? = nil
    var recallModel: PhotoVisionRecallModel? = nil
    var vault: MessageVault? = nil
    var attachmentID: String = ""
    var targetLanguage: String = ""

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var measuredPillSizes: [String: CGSize] = [:]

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

    private var activeLayout:
        (
            tags: [PhotoVisionTag], placements: [PhotoVisionPinPlacement], stripTags: [PhotoVisionTag]
        )
    {
        guard labelsVisible, !model.tags.isEmpty, containerSize.width > 0, containerSize.height > 0 else {
            return ([], [], [])
        }
        let maxPillWidth = max(120.0, min(220.0, containerSize.width - 48.0))
        func pillSize(for tag: PhotoVisionTag) -> PhotoVisionSize {
            let resolved = model.resolved(for: tag)
            let showingReading = model.romanizedTagIDs.contains(tag.id)
            let label = resolved.displayedText(showingReading: showingReading)
            let measured = measuredPillSizes[tag.id]
            let estimatedWidth = min(maxPillWidth, max(64.0, Double(label.count) * 9.2 + 34.0))
            return PhotoVisionSize(
                width: Double(measured?.width ?? CGFloat(estimatedWidth)),
                height: Double(measured?.height ?? 34.0))
        }

        if let tc = textController, tc.isActive, !tc.resolvedBlocks.isEmpty {
            let objectTags = model.tags.filter { $0.kind == .object }
            guard !objectTags.isEmpty else { return ([], [], model.tags) }
            let sizes = Dictionary(uniqueKeysWithValues: objectTags.map { ($0.id, pillSize(for: $0)) })
            let plan = tc.coexistencePlan(
                objectTags: objectTags,
                imageSize: imageSize,
                containerSize: containerSize,
                transform: transform,
                safeBounds: safeBounds,
                pillSizesByID: sizes)
            let shownIDs = Set(plan.keptObjects.map(\.id))
            let remaining = model.tags.filter { !shownIDs.contains($0.id) }
            return (plan.keptObjects, plan.resolvedPins, remaining)
        }

        let inputs: [PhotoVisionPinInput] = model.tags.enumerated().map { idx, tag in
            let anchorPt = PhotoVisionLayout.viewportPoint(
                for: tag.anchor, imageSize: imageSize, containerSize: containerSize, transform: transform)
            return PhotoVisionPinInput(
                id: tag.id, anchor: anchorPt, pillSize: pillSize(for: tag), priority: model.tags.count - idx)
        }
        return (model.tags, PhotoVisionLayout.resolvePinLayout(pins: inputs, safeBounds: safeBounds, spacing: 8.0), [])
    }

    private func highlightedTag(in tags: [PhotoVisionTag]) -> PhotoVisionTag? {
        if let peeking = model.peekingTagID, let tag = tags.first(where: { $0.id == peeking }) {
            return tag
        }
        if let active = model.activeTagID, let tag = tags.first(where: { $0.id == active }) {
            return tag
        }
        return tags.first { model.isSpeaking($0.id) }
    }

    var body: some View {
        let layout = activeLayout
        let visibleTags = layout.tags
        let stripTags = layout.stripTags
        let resolvedPlacements = layout.placements
        let placementByID = Dictionary(uniqueKeysWithValues: resolvedPlacements.map { ($0.id, $0) })
        let tagIndexByID = Dictionary(uniqueKeysWithValues: visibleTags.enumerated().map { ($1.id, $0) })

        ZStack {
            if labelsVisible, let focused = highlightedTag(in: visibleTags), !focused.id.hasPrefix("av-scene-") {
                let boxRect = PhotoVisionLayout.viewportRect(
                    for: focused.bbox, imageSize: imageSize, containerSize: containerSize, transform: transform)
                PhotoTagBoundingBoxView(rect: boxRect)
                    .transition(.opacity)
            }

            if labelsVisible {
                ForEach(resolvedPlacements, id: \.id) { placement in
                    if placement.isVisibleInViewport, placement.isNudged {
                        PhotoTagLeaderView(
                            anchor: placement.anchor,
                            pillCenter: placement.pillCenter,
                            pillRect: placement.pillRect,
                            staggerIndex: tagIndexByID[placement.id] ?? 0
                        )
                    }
                }

                Group {
                    ForEach(Array(visibleTags.enumerated()), id: \.element.id) { index, tag in
                        if let placement = placementByID[tag.id], placement.isVisibleInViewport {
                            floatingPillView(index: index, tag: tag, placement: placement)
                        }
                    }
                }
                .allowsHitTesting(!viewport.isInteracting)

                if !stripTags.isEmpty {
                    VStack(spacing: 0) {
                        let calmNoticeOffset: CGFloat =
                            (textController?.isActive == true && !(textController?.calmNotice ?? "").isEmpty) ? 68 : 0
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(Array(stripTags.enumerated()), id: \.element.id) { index, tag in
                                    let resolved = model.resolved(for: tag)
                                    let showingReading = model.romanizedTagIDs.contains(tag.id)
                                    let speaking = model.isSpeaking(tag.id)
                                    let active =
                                        model.activeTagID == tag.id || model.peekingTagID == tag.id || speaking
                                    PhotoTagPillView(
                                        resolved: resolved,
                                        showingReading: showingReading,
                                        isActive: active,
                                        isSpeaking: speaking,
                                        staggerIndex: index,
                                        onMeasureVisualSize: { _ in },
                                        onTap: {
                                            UIImpactFeedbackGenerator(style: .light).impactOccurred()
                                            model.handleTap(tag)
                                        },
                                        onDoubleTap: {
                                            VipiHaptics.scriptSwitchDoubleTap()
                                            model.handleDoubleTap(tag)
                                        },
                                        onPeekChanged: { peeking in
                                            if peeking { VipiHaptics.immersionRevealHold() }
                                            model.setPeeking(tag, active: peeking)
                                        },
                                        onToggleAccessiblePeek: { model.toggleAccessiblePeek(tag) }
                                    )
                                }
                            }
                            .padding(.horizontal, 16)
                        }
                        .padding(.top, CGFloat(safeBounds.minY) + 2 + calmNoticeOffset)
                        Spacer(minLength: 0)
                    }
                    .allowsHitTesting(!viewport.isInteracting)
                    .accessibilityIdentifier("photo-vision-coexistence-strip")
                }

                if let peekingID = model.peekingTagID,
                    let tag = visibleTags.first(where: { $0.id == peekingID }),
                    let placement = placementByID[peekingID]
                {
                    let resolved = model.resolved(for: tag)
                    PhotoTagPeekCard(
                        resolved: resolved,
                        pillPlacement: placement,
                        safeBounds: safeBounds
                    )
                    .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.94)))
                }

                recallPromptOverlay(visibleTags: visibleTags)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .opacity(abs(viewport.dismissDragY) > 12 ? 0.25 : 1.0)
        .onChange(of: viewport.isInteracting) { _, interacting in
            if interacting { model.peekingTagID = nil }
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: model.activeTagID)
        .animation(
            reduceMotion
                ? VipiMotion.reducedFade
                : (model.peekingTagID != nil ? VipiMotion.snappy : VipiMotion.exitFast),
            value: model.peekingTagID
        )
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: labelsVisible)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: viewport.chromeVisible)
    }

    @ViewBuilder
    private func floatingPillView(
        index: Int,
        tag: PhotoVisionTag,
        placement: PhotoVisionPinPlacement
    ) -> some View {
        let resolved = model.resolved(for: tag)
        let blurred = recallModel?.isBlurred(tag.id) ?? false
        let displayResolved =
            blurred
            ? ResolvedPhotoTag(
                tag: resolved.tag,
                targetText: "•••",
                knownText: resolved.knownText,
                reading: nil,
                speakLanguage: resolved.speakLanguage,
                canSpeak: false
            )
            : resolved
        let showingReading = !blurred && model.romanizedTagIDs.contains(tag.id)
        let speaking = model.isSpeaking(tag.id)
        let active =
            model.activeTagID == tag.id || model.peekingTagID == tag.id
            || recallModel?.activeTagID == tag.id || speaking

        PhotoTagPillView(
            resolved: displayResolved,
            showingReading: showingReading,
            isActive: active,
            isSpeaking: speaking,
            staggerIndex: index,
            onMeasureVisualSize: { newSize in
                if measuredPillSizes[tag.id] != newSize {
                    measuredPillSizes[tag.id] = newSize
                }
            },
            onTap: {
                UIImpactFeedbackGenerator(style: .light).impactOccurred()
                if blurred {
                    recallModel?.selectForRecall(tag.id)
                } else {
                    model.handleTap(tag)
                }
            },
            onDoubleTap: {
                VipiHaptics.scriptSwitchDoubleTap()
                model.handleDoubleTap(tag)
            },
            onPeekChanged: { peeking in
                if peeking { VipiHaptics.immersionRevealHold() }
                model.setPeeking(tag, active: peeking)
            },
            onToggleAccessiblePeek: {
                model.toggleAccessiblePeek(tag)
            }
        )
        .viewportSpeechCandidate(
            id: "photo-pin:\(tag.id)",
            text: blurred ? "" : resolved.targetText,
            language: resolved.speakLanguage,
            readingHint: blurred ? nil : resolved.reading,
            sourceKind: .photoVisionTag,
            onReplay: blurred ? nil : { @MainActor in model.handleTap(tag) }
        )
        .position(x: CGFloat(placement.pillCenter.x), y: CGFloat(placement.pillCenter.y))
    }

    @ViewBuilder
    private func recallPromptOverlay(visibleTags: [PhotoVisionTag]) -> some View {
        if let recallModel, recallModel.recallMode, let activeID = recallModel.activeTagID,
            let activeTag = visibleTags.first(where: { $0.id == activeID })
        {
            let resolved = model.resolved(for: activeTag)
            VStack(spacing: 0) {
                Spacer(minLength: 0)
                PhotoVisionRecallPromptBar(resolved: resolved, recallModel: recallModel) { producedText in
                    guard let vault, !targetLanguage.isEmpty else { return }
                    let sourceID = "photo-recall:\(attachmentID):\(activeTag.id)"
                    Task.detached(priority: .utility) {
                        SpacedExposureStore.recordProducedWords(
                            vault: vault,
                            targetLanguage: targetLanguage,
                            text: producedText,
                            provenanceID: sourceID
                        )
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, max(20, viewport.bottomSafeInset + 16))
            }
            .transition(.opacity)
        }
    }
}

private struct PhotoTagPillView: View {
    let resolved: ResolvedPhotoTag
    let showingReading: Bool
    let isActive: Bool
    let isSpeaking: Bool
    let staggerIndex: Int
    let onMeasureVisualSize: (CGSize) -> Void
    let onTap: () -> Void
    let onDoubleTap: () -> Void
    let onPeekChanged: (Bool) -> Void
    let onToggleAccessiblePeek: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @GestureState private var isHolding = false
    @State private var lastHoldEndedAt: Date = .distantPast
    @State private var bloomed = false

    private var labelText: String {
        resolved.displayedText(showingReading: showingReading)
    }

    private var accessibilityDescription: String {
        var parts = [resolved.targetText]
        if let reading = resolved.reading, !reading.isEmpty { parts.append(reading) }
        if let known = resolved.knownText, !known.isEmpty { parts.append(known) }
        return parts.joined(separator: ", ")
    }

    private var accessibilityHintText: String {
        if resolved.hasReading {
            return String(localized: "Tap to hear pronunciation. Double-tap to switch script. Hold for meaning.")
        }
        return String(localized: "Tap to hear pronunciation. Hold for meaning.")
    }

    var body: some View {
        let bloomScale: CGFloat = (bloomed || reduceMotion) ? 1.0 : 0.86
        let holdScale: CGFloat = (isHolding && !reduceMotion) ? 1.05 : 1.0
        HStack(spacing: 5) {
            if isSpeaking {
                Image(systemName: "speaker.wave.2.fill")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(PhotoVisionStyle.warmAccent)
                    .symbolEffect(.variableColor.iterative, isActive: isSpeaking && !reduceMotion)
            } else if resolved.tag.kind == .text {
                Image(systemName: "textformat")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(.white.opacity(0.68))
            }
            Text(verbatim: labelText)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.white)
                .lineLimit(1)
                .truncationMode(.tail)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 7)
        .frame(maxWidth: 210)
        .background(PhotoVisionStyle.pillFill, in: Capsule())
        .overlay(
            Capsule().strokeBorder(
                isActive ? PhotoVisionStyle.warmAccent : PhotoVisionStyle.pillBorder,
                lineWidth: isActive ? 1.75 : 0.75)
        )
        .shadow(color: Color.black.opacity(0.32), radius: 6, y: 2)
        .onGeometryChange(for: CGSize.self) {
            $0.size
        } action: {
            onMeasureVisualSize($0)
        }
        .scaleEffect(bloomScale * holdScale)
        .opacity(bloomed ? 1.0 : 0.0)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isHolding)
        .frame(minWidth: 44, minHeight: 44)
        .contentShape(Rectangle())
        .modifier(
            PhotoTagTapModifier(
                hasReading: resolved.hasReading,
                shouldIgnoreTap: { Date().timeIntervalSince(lastHoldEndedAt) <= 0.2 },
                onTap: onTap,
                onDoubleTap: onDoubleTap)
        )
        .simultaneousGesture(holdPeekGesture)
        .onChange(of: isHolding) { old, holding in
            if old && !holding { lastHoldEndedAt = Date() }
            onPeekChanged(holding)
        }
        .task(id: resolved.tag.id) {
            if reduceMotion {
                withAnimation(VipiMotion.reducedFade) {
                    bloomed = true
                }
                return
            }
            bloomed = false
            let delay = PhotoVisionPinStagger.delaySeconds(forIndex: staggerIndex, reduceMotion: false)
            if delay > 0 {
                do { try await Task.sleep(for: .seconds(delay)) } catch { return }
            }
            guard !Task.isCancelled else { return }
            withAnimation(VipiMotion.snappy) {
                bloomed = true
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isButton)
        .accessibilityLabel(Text(verbatim: accessibilityDescription))
        .accessibilityHint(accessibilityHintText)
        .accessibilityActions {
            Button("Show meaning") { onToggleAccessiblePeek() }
            if resolved.hasReading {
                Button("Switch script") { onDoubleTap() }
            }
        }
        .accessibilityIdentifier("photo-vision-tag-\(resolved.tag.id)")
    }

    private var holdPeekGesture: some Gesture {
        LongPressGesture(minimumDuration: 0.32)
            .sequenced(before: DragGesture(minimumDistance: 0))
            .updating($isHolding) { value, state, _ in
                if case .second(true, _) = value {
                    state = true
                }
            }
    }
}

private struct PhotoTagTapModifier: ViewModifier {
    let hasReading: Bool
    let shouldIgnoreTap: () -> Bool
    let onTap: () -> Void
    let onDoubleTap: () -> Void

    @ViewBuilder func body(content: Content) -> some View {
        if hasReading {
            content.highPriorityGesture(
                TapGesture(count: 2)
                    .onEnded { if !shouldIgnoreTap() { onDoubleTap() } }
                    .exclusively(
                        before: TapGesture(count: 1).onEnded {
                            if !shouldIgnoreTap() { onTap() }
                        }))
        } else {
            content.highPriorityGesture(
                TapGesture(count: 1).onEnded {
                    if !shouldIgnoreTap() { onTap() }
                })
        }
    }
}
