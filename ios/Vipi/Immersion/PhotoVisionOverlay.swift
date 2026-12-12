import CoreGraphics
import SwiftUI
import UIKit
import VipiCore

/// Conversation photo button that presents the edge-to-edge `FullScreenPhotoViewer`
/// wired with receiver-side on-device vision tags, offline immersion, and speech playback.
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
    let load: () async throws -> CGImage

    @AppStorage("vipi.photoVision.labelsVisible") private var labelsVisible = true
    @State private var model: PhotoVisionOverlayModel?

    var body: some View {
        ConversationPhotoButton(
            available: available,
            senderName: senderName,
            timestamp: timestamp,
            caption: caption,
            zoomSourceID: zoomSourceID,
            zoomNamespace: zoomNamespace,
            onDismiss: {
                model?.teardown()
                model = nil
            },
            load: load
        ) {
            PhotoVisionLabelsToggleButton(
                labelsVisible: $labelsVisible,
                isAnalyzing: model?.isAnalyzing ?? false,
                tagCount: model?.tags.count ?? 0)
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
                model: $model)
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
            HStack(spacing: 6) {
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
            .padding(.horizontal, 14)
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

/// Mounts the per-viewer `PhotoVisionOverlayModel`, hidden `ConversationTranslationTask`,
/// and interactive floating tag pills inside `FullScreenPhotoViewer`'s viewport slot.
private struct PhotoVisionOverlayHost: View {
    let image: CGImage
    let viewport: PhotoViewportState
    let attachmentID: String
    let vault: MessageVault?
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let knownLanguage: String
    let targetLanguage: String
    let labelsVisible: Bool
    @Binding var model: PhotoVisionOverlayModel?

    var body: some View {
        Group {
            if let activeModel = model {
                PhotoVisionOverlay(
                    image: image,
                    viewport: viewport,
                    model: activeModel,
                    labelsVisible: labelsVisible
                )
                .background { ConversationTranslationTask(immersion: activeModel.photoImmersion) }
            }
        }
        .task(id: "\(attachmentID)-\(knownLanguage)-\(targetLanguage)") {
            let created = PhotoVisionOverlayModel(
                attachmentID: attachmentID,
                immersion: immersion,
                speech: speech,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage)
            model?.teardown()
            model = created
            created.start(image: image, vault: vault)
        }
        .onDisappear {
            model?.teardown()
            model = nil
        }
    }
}

/// Renders active tag bounding-box highlights, collision-free floating tag pills,
/// subtle leader dots for nudged pins, and the frosted peek card on long-press.
struct PhotoVisionOverlay: View {
    let image: CGImage
    let viewport: PhotoViewportState
    let model: PhotoVisionOverlayModel
    let labelsVisible: Bool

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

    private var placements: [PhotoVisionPinPlacement] {
        guard labelsVisible, !model.tags.isEmpty, containerSize.width > 0, containerSize.height > 0 else {
            return []
        }
        let maxPillWidth = max(120.0, min(220.0, containerSize.width - 48.0))
        let inputs: [PhotoVisionPinInput] = model.tags.enumerated().map { idx, tag in
            let resolved = model.resolved(for: tag)
            let showingReading = model.romanizedTagIDs.contains(tag.id)
            let label = resolved.displayedText(showingReading: showingReading)
            let measured = measuredPillSizes[tag.id]
            let estimatedWidth = min(maxPillWidth, max(64.0, Double(label.count) * 9.2 + 34.0))
            let pillSize = PhotoVisionSize(
                width: Double(measured?.width ?? CGFloat(estimatedWidth)),
                height: Double(measured?.height ?? 34.0))
            let anchorPt = PhotoVisionLayout.viewportPoint(
                for: tag.anchor, imageSize: imageSize, containerSize: containerSize, transform: transform)
            return PhotoVisionPinInput(
                id: tag.id, anchor: anchorPt, pillSize: pillSize, priority: model.tags.count - idx)
        }
        return PhotoVisionLayout.resolvePinLayout(pins: inputs, safeBounds: safeBounds, spacing: 8.0)
    }

    private var highlightedTag: PhotoVisionTag? {
        if let peeking = model.peekingTagID, let tag = model.tags.first(where: { $0.id == peeking }) {
            return tag
        }
        if let active = model.activeTagID, let tag = model.tags.first(where: { $0.id == active }) {
            return tag
        }
        return model.tags.first { model.isSpeaking($0.id) }
    }

    var body: some View {
        let resolvedPlacements = placements
        let placementByID = Dictionary(uniqueKeysWithValues: resolvedPlacements.map { ($0.id, $0) })
        let tagIndexByID = Dictionary(uniqueKeysWithValues: model.tags.enumerated().map { ($1.id, $0) })

        ZStack {
            if labelsVisible, let focused = highlightedTag, !focused.id.hasPrefix("av-scene-") {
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
                    ForEach(Array(model.tags.enumerated()), id: \.element.id) { index, tag in
                        if let placement = placementByID[tag.id], placement.isVisibleInViewport {
                            let resolved = model.resolved(for: tag)
                            let showingReading = model.romanizedTagIDs.contains(tag.id)
                            let speaking = model.isSpeaking(tag.id)
                            let active = model.activeTagID == tag.id || model.peekingTagID == tag.id || speaking

                            PhotoTagPillView(
                                resolved: resolved,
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
                                onToggleAccessiblePeek: {
                                    model.toggleAccessiblePeek(tag)
                                }
                            )
                            .position(x: CGFloat(placement.pillCenter.x), y: CGFloat(placement.pillCenter.y))
                        }
                    }
                }
                .allowsHitTesting(!viewport.isInteracting)

                if let peekingID = model.peekingTagID,
                    let tag = model.tags.first(where: { $0.id == peekingID }),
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
}

private enum PhotoVisionStyle {
    static let pillFill = Color(red: 0.08, green: 0.08, blue: 0.09, opacity: 0.80)
    static let peekTint = Color(red: 0.08, green: 0.08, blue: 0.09, opacity: 0.72)
    static let pillBorder = Color.white.opacity(0.18)
    static let warmAccent = Color(red: 0.96, green: 0.86, blue: 0.55)
}

private struct PhotoTagBoundingBoxView: View {
    let rect: PhotoVisionRect

    var body: some View {
        RoundedRectangle(cornerRadius: 12, style: .continuous)
            .fill(PhotoVisionStyle.warmAccent.opacity(0.10))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(PhotoVisionStyle.warmAccent.opacity(0.88), lineWidth: 1.75)
            )
            .shadow(color: .black.opacity(0.5), radius: 3)
            .frame(width: CGFloat(max(20.0, rect.width)), height: CGFloat(max(20.0, rect.height)))
            .position(x: CGFloat(rect.midX), y: CGFloat(rect.midY))
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}

private struct PhotoTagLeaderView: View {
    let anchor: PhotoVisionPoint
    let pillCenter: PhotoVisionPoint
    let pillRect: PhotoVisionRect
    let staggerIndex: Int

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var appeared = false

    /// Terminates the leader line cleanly at the outer edge of the pill capsule so it never
    /// bleeds through the translucent pill fill.
    private var pillEdgePoint: CGPoint? {
        let dx = pillCenter.x - anchor.x
        let dy = pillCenter.y - anchor.y
        guard hypot(dx, dy) > 1.0 else { return nil }
        let expanded = PhotoVisionRect(
            x: pillRect.x - 1.0,
            y: pillRect.y - 1.0,
            width: pillRect.width + 2.0,
            height: pillRect.height + 2.0)
        guard !expanded.contains(anchor) else { return nil }
        let halfW = expanded.width * 0.5
        let halfH = expanded.height * 0.5
        let tx = abs(dx) > 1e-4 ? halfW / abs(dx) : .infinity
        let ty = abs(dy) > 1e-4 ? halfH / abs(dy) : .infinity
        let tExit = min(1.0, min(tx, ty))
        return CGPoint(x: pillCenter.x - dx * tExit, y: pillCenter.y - dy * tExit)
    }

    var body: some View {
        ZStack {
            if let endPoint = pillEdgePoint {
                let startPoint = CGPoint(x: anchor.x, y: anchor.y)
                Path { path in
                    path.move(to: startPoint)
                    path.addLine(to: endPoint)
                }
                .stroke(Color.black.opacity(0.45), style: StrokeStyle(lineWidth: 2.5, lineCap: .round))

                Path { path in
                    path.move(to: startPoint)
                    path.addLine(to: endPoint)
                }
                .stroke(Color.white.opacity(0.48), style: StrokeStyle(lineWidth: 1.0, lineCap: .round))
            }

            Circle()
                .fill(Color.white.opacity(0.92))
                .frame(width: 6, height: 6)
                .overlay(Circle().strokeBorder(Color.black.opacity(0.55), lineWidth: 1))
                .position(x: CGFloat(anchor.x), y: CGFloat(anchor.y))
        }
        .opacity(appeared ? 1 : 0)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .task(id: staggerIndex) {
            if reduceMotion {
                withAnimation(VipiMotion.reducedFade) { appeared = true }
                return
            }
            appeared = false
            let delay = PhotoVisionPinStagger.delaySeconds(forIndex: staggerIndex, reduceMotion: false)
            if delay > 0 {
                do { try await Task.sleep(for: .seconds(delay)) } catch { return }
            }
            guard !Task.isCancelled else { return }
            withAnimation(VipiMotion.snappy) {
                appeared = true
            }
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

private struct PhotoTagPeekCard: View {
    let resolved: ResolvedPhotoTag
    let pillPlacement: PhotoVisionPinPlacement
    let safeBounds: PhotoVisionRect

    @State private var measuredSize = CGSize(width: 200, height: 72)

    private var cardPosition: CGPoint {
        let cardW = Double(measuredSize.width)
        let cardH = Double(measuredSize.height)
        let halfW = cardW * 0.5
        let halfH = cardH * 0.5
        let minX = safeBounds.minX + halfW
        let maxX = safeBounds.maxX - halfW
        let clampedX = minX <= maxX ? min(max(pillPlacement.pillCenter.x, minX), maxX) : safeBounds.midX
        let spaceAbove = pillPlacement.pillRect.minY - safeBounds.minY
        let showAbove = spaceAbove >= cardH + 18.0
        let preferredY =
            showAbove
            ? (pillPlacement.pillRect.minY - halfH - 14.0)
            : (pillPlacement.pillRect.maxY + halfH + 14.0)
        let minY = safeBounds.minY + halfH
        let maxY = safeBounds.maxY - halfH
        let clampedY = minY <= maxY ? min(max(preferredY, minY), maxY) : safeBounds.midY
        return CGPoint(x: clampedX, y: clampedY)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(verbatim: resolved.targetText)
                .font(.headline.weight(.semibold))
                .foregroundStyle(.white)
                .lineLimit(2)

            if let reading = resolved.reading, !reading.isEmpty {
                Text(verbatim: reading)
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(PhotoVisionStyle.warmAccent)
                    .lineLimit(2)
            }

            if let known = resolved.knownText, !known.isEmpty {
                Text(verbatim: known)
                    .font(.subheadline)
                    .foregroundStyle(.white.opacity(0.86))
                    .lineLimit(2)
            } else if resolved.reading == nil {
                Text(
                    resolved.tag.kind == .text
                        ? String(localized: "Text in photo")
                        : String(localized: "Detected object")
                )
                .font(.caption)
                .foregroundStyle(.white.opacity(0.68))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .frame(
            minWidth: 140,
            maxWidth: CGFloat(min(260.0, max(160.0, safeBounds.width - 24.0))),
            alignment: .leading
        )
        .background {
            ZStack {
                RoundedRectangle(cornerRadius: 14, style: .continuous).fill(.ultraThinMaterial)
                RoundedRectangle(cornerRadius: 14, style: .continuous).fill(PhotoVisionStyle.peekTint)
            }
        }
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(Color.white.opacity(0.22), lineWidth: 0.75)
        )
        .shadow(color: Color.black.opacity(0.42), radius: 12, y: 4)
        .onGeometryChange(for: CGSize.self) {
            $0.size
        } action: { newSize in
            if abs(measuredSize.width - newSize.width) > 0.5 || abs(measuredSize.height - newSize.height) > 0.5 {
                measuredSize = newSize
            }
        }
        .position(cardPosition)
        .allowsHitTesting(false)
        .accessibilityElement(children: .combine)
    }
}
