import SwiftUI

struct ConversationPhotoButton<HeaderAction: View, ViewportOverlay: View>: View {
    let available: Bool
    var senderName: String? = nil
    var timestamp: Date? = nil
    var caption: String? = nil
    var thumbnailAspectRatio: CGFloat? = nil
    var zoomSourceID: String? = nil
    var zoomNamespace: Namespace.ID? = nil
    var onOpen: (() -> Void)? = nil
    var onDismiss: (() -> Void)? = nil
    var loadThumbnail: (() async -> CGImage?)? = nil
    let load: () async throws -> CGImage
    @ViewBuilder var headerAction: () -> HeaderAction
    @ViewBuilder var viewportOverlay: (CGImage, PhotoViewportState) -> ViewportOverlay

    @Environment(\.scenePhase) private var scenePhase
    @State private var showing = false
    @State private var thumbnail: CGImage?

    private var previewSize: CGSize {
        let maxWidth: CGFloat = 236
        let ratio = min(max(thumbnailAspectRatio ?? 1.25, 0.72), 1.85)
        let computedHeight = maxWidth / ratio
        return CGSize(width: maxWidth, height: min(max(computedHeight, 120), 260))
    }

    var body: some View {
        Button {
            if let onOpen {
                onOpen()
            } else {
                showing = true
            }
        } label: {
            if let thumbnail {
                let size = previewSize
                Image(thumbnail, scale: 1, label: Text("Open photo"))
                    .resizable()
                    .scaledToFill()
                    .frame(width: size.width, height: size.height)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(Color.primary.opacity(0.08), lineWidth: 0.75)
                    )
                    .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            } else {
                Label("Open photo", systemImage: "photo")
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(Text("Open photo"))
        .vipiMatchedPhotoSource(id: onOpen == nil ? zoomSourceID : nil, in: onOpen == nil ? zoomNamespace : nil)
        .disabled(!available)
        .task(id: available) {
            guard available else {
                thumbnail = nil
                return
            }
            guard thumbnail == nil, let loadThumbnail else { return }
            let loaded = await loadThumbnail()
            guard !Task.isCancelled else { return }
            if let loaded { thumbnail = loaded }
        }
        .fullScreenCover(
            isPresented: Binding(
                get: { onOpen == nil && showing },
                set: { showing = $0 }
            ),
            onDismiss: onDismiss
        ) {
            FullScreenPhotoViewer(
                load: load,
                senderName: senderName,
                timestamp: timestamp,
                caption: caption,
                headerAction: headerAction,
                viewportOverlay: viewportOverlay
            )
            .vipiPhotoViewerZoomTransition(sourceID: zoomSourceID, in: zoomNamespace)
        }
        .onChange(of: available) { _, allowed in
            if !allowed {
                showing = false
                thumbnail = nil
            }
        }
        .onChange(of: scenePhase) { _, phase in if phase != .active { showing = false } }
    }
}

extension ConversationPhotoButton where HeaderAction == EmptyView, ViewportOverlay == EmptyView {
    init(
        available: Bool,
        senderName: String? = nil,
        timestamp: Date? = nil,
        caption: String? = nil,
        thumbnailAspectRatio: CGFloat? = nil,
        zoomSourceID: String? = nil,
        zoomNamespace: Namespace.ID? = nil,
        onOpen: (() -> Void)? = nil,
        onDismiss: (() -> Void)? = nil,
        loadThumbnail: (() async -> CGImage?)? = nil,
        load: @escaping () async throws -> CGImage
    ) {
        self.available = available
        self.senderName = senderName
        self.timestamp = timestamp
        self.caption = caption
        self.thumbnailAspectRatio = thumbnailAspectRatio
        self.zoomSourceID = zoomSourceID
        self.zoomNamespace = zoomNamespace
        self.onOpen = onOpen
        self.onDismiss = onDismiss
        self.loadThumbnail = loadThumbnail
        self.load = load
        self.headerAction = { EmptyView() }
        self.viewportOverlay = { _, _ in EmptyView() }
    }
}
