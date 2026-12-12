import SwiftUI

private struct MatchedPhotoSourceModifier: ViewModifier {
    let id: String?
    let namespace: Namespace.ID?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @ViewBuilder func body(content: Content) -> some View {
        if !reduceMotion, let id, let namespace {
            content.matchedTransitionSource(id: id, in: namespace)
        } else {
            content
        }
    }
}

private struct PhotoViewerZoomTransitionModifier: ViewModifier {
    let sourceID: String?
    let namespace: Namespace.ID?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @ViewBuilder func body(content: Content) -> some View {
        if !reduceMotion, let sourceID, let namespace {
            content
                .navigationTransition(.zoom(sourceID: sourceID, in: namespace))
                .interactiveDismissDisabled(true)
        } else {
            content
        }
    }
}

extension View {
    func vipiMatchedPhotoSource(id: String?, in namespace: Namespace.ID?) -> some View {
        modifier(MatchedPhotoSourceModifier(id: id, namespace: namespace))
    }

    func vipiPhotoViewerZoomTransition(sourceID: String?, in namespace: Namespace.ID?) -> some View {
        modifier(PhotoViewerZoomTransitionModifier(sourceID: sourceID, namespace: namespace))
    }
}
