import SwiftUI
import VipiCore

/// Live viewport geometry and gesture state exposed to photo overlay slots.
struct PhotoViewportState: Equatable, Sendable {
    var containerSize: CGSize = .zero
    var topSafeInset: CGFloat = 0
    var bottomSafeInset: CGFloat = 0
    var scale: CGFloat = 1
    var offset: CGSize = .zero
    var dismissDragY: CGFloat = 0
    var chromeVisible: Bool = true
    var isInteracting: Bool = false
    var hasCaption: Bool = false
    var captionHeight: CGFloat = 0
}

/// Edge-to-edge full-screen photo viewer with pinch-to-zoom (`1x...5x`), double-tap zoom,
/// bounded panning, vertical swipe-to-dismiss, translucent chrome, and decoupled overlay slots.
struct FullScreenPhotoViewer<HeaderAction: View, ViewportOverlay: View>: View {
    let load: () async throws -> CGImage
    var senderName: String? = nil
    var timestamp: Date? = nil
    var caption: String? = nil
    @ViewBuilder var headerAction: () -> HeaderAction
    @ViewBuilder var viewportOverlay: (CGImage, PhotoViewportState) -> ViewportOverlay

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var attempt = 0
    @State private var phase = Phase.loading
    @State private var viewport = PhotoViewportState()
    @State private var pinchStartScale: CGFloat?
    @State private var pinchStartOffset: CGSize?
    @State private var panStartOffset: CGSize?
    @State private var draggingDismiss = false
    @State private var captionHeight: CGFloat = 0

    private enum Phase {
        case loading, opened(CGImage), unavailable, tooLarge, failed
    }

    private var phaseTransitionKey: Int {
        switch phase {
        case .loading: 0
        case .opened: 1
        case .unavailable: 2
        case .tooLarge: 3
        case .failed: 4
        }
    }

    private var trimmedCaption: String? {
        guard let raw = caption?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return nil }
        return raw
    }

    private var dismissMetrics: PhotoViewerDismissMath.DragMetrics {
        PhotoViewerDismissMath.dragMetrics(dragY: Double(viewport.dismissDragY))
    }

    private var backdropOpacity: Double {
        dismissMetrics.scrimOpacity
    }

    private var dismissScale: CGFloat {
        (reduceMotion || viewport.scale > 1.05) ? 1.0 : CGFloat(dismissMetrics.scale)
    }

    private var showChrome: Bool {
        switch phase {
        case .opened:
            return viewport.chromeVisible && abs(viewport.dismissDragY) < 4
        default:
            return true
        }
    }

    var body: some View {
        GeometryReader { outer in
            ZStack {
                Color.black.opacity(backdropOpacity)
                    .ignoresSafeArea()

                contentLayer(safeAreaInsets: outer.safeAreaInsets)
                    .ignoresSafeArea()

                chromeLayer
            }
        }
        .preferredColorScheme(.dark)
        .statusBarHidden(!showChrome)
        .onAppear { viewport.hasCaption = trimmedCaption != nil }
        .task(id: attempt) {
            phase = .loading
            viewport.scale = 1
            viewport.offset = .zero
            viewport.dismissDragY = 0
            viewport.chromeVisible = true
            do {
                let image = try await load()
                try Task.checkCancellation()
                withVipiAnimation(
                    VipiMotion.inkCrossfade,
                    reduceMotion: reduceMotion,
                    reduced: VipiMotion.reducedFade
                ) {
                    phase = .opened(image)
                }
            } catch is CancellationError {
                guard !Task.isCancelled else { return }
                withVipiAnimation(
                    VipiMotion.inkCrossfade,
                    reduceMotion: reduceMotion,
                    reduced: VipiMotion.reducedFade
                ) {
                    phase = .failed
                }
            } catch {
                guard !Task.isCancelled else { return }
                let failurePhase: Phase
                if let failure = error as? ServiceFailure, [403, 404, 410].contains(failure.status) {
                    failurePhase = .unavailable
                } else if error is AttachmentRepository.PhotoFailure {
                    failurePhase = .tooLarge
                } else {
                    failurePhase = .failed
                }
                withVipiAnimation(
                    VipiMotion.inkCrossfade,
                    reduceMotion: reduceMotion,
                    reduced: VipiMotion.reducedFade
                ) {
                    phase = failurePhase
                }
            }
        }
    }

    @ViewBuilder private func contentLayer(safeAreaInsets: EdgeInsets) -> some View {
        ZStack {
            switch phase {
            case .loading:
                ProgressView("Opening photo…")
                    .tint(.white)
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .transition(.opacity)
            case .opened(let image):
                GeometryReader { proxy in
                    let size = proxy.size
                    ZStack {
                        ZStack {
                            Color.clear
                            Image(image, scale: 1, label: Text("Opened photo"))
                                .resizable()
                                .scaledToFit()
                                .frame(width: size.width, height: size.height)
                                .scaleEffect(viewport.scale * dismissScale, anchor: .center)
                                .offset(
                                    x: viewport.offset.width,
                                    y: viewport.offset.height + viewport.dismissDragY
                                )
                                .accessibilityIdentifier("verified-photo-image")
                        }
                        .frame(width: size.width, height: size.height)
                        .contentShape(Rectangle())
                        .gesture(tapGesture(for: image))
                        .simultaneousGesture(magnifyGesture(for: image))
                        .simultaneousGesture(dragGesture(for: image))

                        viewportOverlay(image, liveViewport(size: size, safeAreaInsets: safeAreaInsets))
                    }
                    .frame(width: size.width, height: size.height)
                    .onAppear { syncGeometry(size: size, safeAreaInsets: safeAreaInsets) }
                    .onChange(of: size) { _, newSize in
                        syncGeometry(size: newSize, safeAreaInsets: safeAreaInsets)
                    }
                    .onChange(of: safeAreaInsets) { _, newInsets in
                        syncGeometry(size: size, safeAreaInsets: newInsets)
                    }
                }
                .transition(.opacity)
            case .unavailable:
                statusNotice("This photo is no longer available.")
                    .transition(.opacity)
            case .tooLarge:
                statusNotice("This photo is too large to open.")
                    .transition(.opacity)
            case .failed:
                VStack(spacing: 16) {
                    Text("Couldn’t open this photo.")
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                    Button("Try again") { attempt += 1 }
                        .buttonStyle(.borderedProminent)
                }
                .padding(24)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .transition(.opacity)
            }
        }
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade,
            value: phaseTransitionKey
        )
    }

    private func statusNotice(_ message: LocalizedStringKey) -> some View {
        Text(message)
            .foregroundStyle(.white.opacity(0.9))
            .multilineTextAlignment(.center)
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    @ViewBuilder private var chromeLayer: some View {
        VStack(spacing: 0) {
            if showChrome {
                topBar
                    .transition(.opacity)
            }
            Spacer(minLength: 0)
            if showChrome, case .opened = phase, let captionText = trimmedCaption {
                bottomCaptionBar(captionText)
                    .transition(.opacity)
            }
        }
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade,
            value: showChrome
        )
    }

    private var topBar: some View {
        HStack(spacing: 10) {
            Button {
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(.white)
                    .frame(width: 44, height: 44)
                    .background {
                        ZStack {
                            Circle().fill(.ultraThinMaterial)
                            Circle().fill(Color.black.opacity(0.32))
                        }
                    }
                    .overlay(Circle().strokeBorder(Color.white.opacity(0.20), lineWidth: 0.75))
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Close")

            if senderName != nil || timestamp != nil {
                VStack(alignment: .leading, spacing: 2) {
                    if let senderName, !senderName.isEmpty {
                        Text(senderName)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                    }
                    if let timestamp {
                        Text(Self.compactTimestamp(timestamp))
                            .font(.caption)
                            .foregroundStyle(.white.opacity(0.75))
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)
                            .allowsTightening(true)
                    }
                }
                .frame(minWidth: 0, alignment: .leading)
            }

            Spacer(minLength: 0)

            if case .opened = phase {
                headerAction()
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, 16)
        .background(
            LinearGradient(
                colors: [Color.black.opacity(0.68), Color.black.opacity(0.32), .clear],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea(edges: .top)
        )
    }

    private func bottomCaptionBar(_ text: String) -> some View {
        HStack {
            Text(text)
                .font(.subheadline)
                .foregroundStyle(.white.opacity(0.95))
                .lineLimit(4)
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 18)
        .padding(.top, 18)
        .padding(.bottom, 14)
        .background(
            LinearGradient(
                colors: [.clear, Color.black.opacity(0.42), Color.black.opacity(0.72)],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea(edges: .bottom)
        )
        .onGeometryChange(for: CGFloat.self) {
            $0.size.height
        } action: { height in
            if abs(captionHeight - height) > 0.5 {
                captionHeight = height
                viewport.captionHeight = height
            }
        }
        .allowsHitTesting(false)
    }

    private static func compactTimestamp(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = .current
        let sameYear = Calendar.current.isDate(date, equalTo: Date(), toGranularity: .year)
        formatter.dateFormat = sameYear ? "MMM d, h:mm a" : "MMM d, y, h:mm a"
        return formatter.string(from: date)
    }

    private func syncGeometry(size: CGSize, safeAreaInsets: EdgeInsets) {
        viewport.containerSize = size
        viewport.topSafeInset = safeAreaInsets.top
        viewport.bottomSafeInset = safeAreaInsets.bottom
    }

    private func liveViewport(size: CGSize, safeAreaInsets: EdgeInsets) -> PhotoViewportState {
        var current = viewport
        current.containerSize = size
        current.topSafeInset = safeAreaInsets.top
        current.bottomSafeInset = safeAreaInsets.bottom
        current.hasCaption = trimmedCaption != nil
        current.captionHeight = trimmedCaption == nil ? 0 : captionHeight
        return current
    }

    private func syncInteracting() {
        viewport.isInteracting = pinchStartScale != nil || panStartOffset != nil || draggingDismiss
    }

    private func tapGesture(for image: CGImage) -> some Gesture {
        SpatialTapGesture(count: 2)
            .onEnded { value in
                handleDoubleTap(at: value.location, image: image)
            }
            .exclusively(
                before: TapGesture(count: 1).onEnded {
                    withVipiAnimation(
                        VipiMotion.inkCrossfade,
                        reduceMotion: reduceMotion,
                        reduced: VipiMotion.reducedFade
                    ) {
                        viewport.chromeVisible.toggle()
                    }
                })
    }

    private func handleDoubleTap(at location: CGPoint, image: CGImage) {
        if viewport.scale > 1.05 {
            withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                viewport.scale = 1
                viewport.offset = .zero
                viewport.dismissDragY = 0
            }
            return
        }
        let targetScale: CGFloat = 2.5
        let centerX = viewport.containerSize.width * 0.5
        let centerY = viewport.containerSize.height * 0.5
        let rawOffset = CGSize(
            width: -(location.x - centerX) * (targetScale - 1),
            height: -(location.y - centerY) * (targetScale - 1))
        let clamped = clampedOffset(
            rawOffset, image: image, scale: targetScale, containerSize: viewport.containerSize)
        withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
            viewport.scale = targetScale
            viewport.offset = clamped
            viewport.dismissDragY = 0
        }
    }

    private func magnifyGesture(for image: CGImage) -> some Gesture {
        MagnifyGesture()
            .onChanged { value in
                if draggingDismiss {
                    draggingDismiss = false
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                        viewport.dismissDragY = 0
                    }
                }
                if panStartOffset != nil {
                    panStartOffset = nil
                }
                if pinchStartScale == nil {
                    pinchStartScale = viewport.scale
                    pinchStartOffset = viewport.offset
                }
                syncInteracting()
                let baseScale = pinchStartScale ?? 1
                let baseOffset = pinchStartOffset ?? .zero
                let nextScale = min(max(baseScale * value.magnification, 0.85), 5.0)
                let scaleRatio = nextScale / max(baseScale, 0.01)
                let scaledOffset = CGSize(
                    width: baseOffset.width * scaleRatio,
                    height: baseOffset.height * scaleRatio)
                viewport.scale = nextScale
                viewport.offset =
                    nextScale > 1.0
                    ? clampedOffset(
                        scaledOffset, image: image, scale: nextScale, containerSize: viewport.containerSize)
                    : .zero
            }
            .onEnded { _ in
                pinchStartScale = nil
                pinchStartOffset = nil
                syncInteracting()
                if viewport.scale < 1.05 {
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                        viewport.scale = 1
                        viewport.offset = .zero
                    }
                } else {
                    let finalScale = min(viewport.scale, 5.0)
                    let clamped = clampedOffset(
                        viewport.offset, image: image, scale: finalScale, containerSize: viewport.containerSize)
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                        viewport.scale = finalScale
                        viewport.offset = clamped
                    }
                }
            }
    }

    private func dragGesture(for image: CGImage) -> some Gesture {
        DragGesture(minimumDistance: 8)
            .onChanged { value in
                guard pinchStartScale == nil else { return }
                if viewport.scale > 1.05 {
                    if panStartOffset == nil { panStartOffset = viewport.offset }
                    syncInteracting()
                    let base = panStartOffset ?? .zero
                    let proposed = CGSize(
                        width: base.width + value.translation.width,
                        height: base.height + value.translation.height)
                    viewport.offset = clampedOffset(
                        proposed, image: image, scale: viewport.scale, containerSize: viewport.containerSize)
                } else {
                    if !draggingDismiss {
                        guard abs(value.translation.height) > abs(value.translation.width) * 0.85 else { return }
                        draggingDismiss = true
                    }
                    syncInteracting()
                    viewport.dismissDragY = value.translation.height
                }
            }
            .onEnded { value in
                if panStartOffset != nil {
                    panStartOffset = nil
                    syncInteracting()
                    let clamped = clampedOffset(
                        viewport.offset, image: image, scale: viewport.scale, containerSize: viewport.containerSize)
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                        viewport.offset = clamped
                    }
                } else if draggingDismiss {
                    draggingDismiss = false
                    syncInteracting()
                    let shouldDismiss = PhotoViewerDismissMath.shouldDismiss(
                        translationY: Double(value.translation.height),
                        predictedEndY: Double(value.predictedEndTranslation.height)
                    )
                    if shouldDismiss {
                        dismiss()
                    } else {
                        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                            viewport.dismissDragY = 0
                        }
                    }
                } else {
                    syncInteracting()
                }
            }
    }

    private func clampedOffset(
        _ offset: CGSize, image: CGImage, scale: CGFloat, containerSize: CGSize
    ) -> CGSize {
        let fitted = PhotoVisionLayout.fittedImageRect(
            imageSize: PhotoVisionSize(width: Double(image.width), height: Double(image.height)),
            containerSize: PhotoVisionSize(width: Double(containerSize.width), height: Double(containerSize.height)))
        let maxPanX = max(0, (CGFloat(fitted.width) * scale - containerSize.width) * 0.5)
        let maxPanY = max(0, (CGFloat(fitted.height) * scale - containerSize.height) * 0.5)
        return CGSize(
            width: min(max(offset.width, -maxPanX), maxPanX),
            height: min(max(offset.height, -maxPanY), maxPanY))
    }
}

extension FullScreenPhotoViewer where HeaderAction == EmptyView, ViewportOverlay == EmptyView {
    init(
        load: @escaping () async throws -> CGImage,
        senderName: String? = nil,
        timestamp: Date? = nil,
        caption: String? = nil
    ) {
        self.load = load
        self.senderName = senderName
        self.timestamp = timestamp
        self.caption = caption
        self.headerAction = { EmptyView() }
        self.viewportOverlay = { _, _ in EmptyView() }
    }
}
