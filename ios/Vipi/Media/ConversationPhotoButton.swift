import SwiftUI

struct ConversationPhotoButton<HeaderAction: View, ViewportOverlay: View>: View {
    let available: Bool
    var senderName: String? = nil
    var timestamp: Date? = nil
    var caption: String? = nil
    var zoomSourceID: String? = nil
    var zoomNamespace: Namespace.ID? = nil
    var onDismiss: (() -> Void)? = nil
    let load: () async throws -> CGImage
    @ViewBuilder var headerAction: () -> HeaderAction
    @ViewBuilder var viewportOverlay: (CGImage, PhotoViewportState) -> ViewportOverlay

    @Environment(\.scenePhase) private var scenePhase
    @State private var showing = false

    var body: some View {
        Button {
            showing = true
        } label: {
            Label("Open photo", systemImage: "photo")
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .vipiMatchedPhotoSource(id: zoomSourceID, in: zoomNamespace)
        .disabled(!available)
        .fullScreenCover(isPresented: $showing, onDismiss: onDismiss) {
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
        .onChange(of: available) { _, allowed in if !allowed { showing = false } }
        .onChange(of: scenePhase) { _, phase in if phase != .active { showing = false } }
    }
}

extension ConversationPhotoButton where HeaderAction == EmptyView, ViewportOverlay == EmptyView {
    init(
        available: Bool,
        senderName: String? = nil,
        timestamp: Date? = nil,
        caption: String? = nil,
        zoomSourceID: String? = nil,
        zoomNamespace: Namespace.ID? = nil,
        onDismiss: (() -> Void)? = nil,
        load: @escaping () async throws -> CGImage
    ) {
        self.available = available
        self.senderName = senderName
        self.timestamp = timestamp
        self.caption = caption
        self.zoomSourceID = zoomSourceID
        self.zoomNamespace = zoomNamespace
        self.onDismiss = onDismiss
        self.load = load
        self.headerAction = { EmptyView() }
        self.viewportOverlay = { _, _ in EmptyView() }
    }
}
