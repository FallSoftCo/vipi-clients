import SwiftUI

/// Shared scroll-behavior modifier supplying pull-to-refresh, composer-focus
/// bottom-follow scrolling, and Dynamic Type re-anchoring across conversations.
struct VipiConversationScrollBehavior: ViewModifier {
    let isComposing: Bool
    let followingLatest: Bool
    let dynamicTypeSize: DynamicTypeSize
    let onRefresh: @Sendable () async -> Void
    let onComposerFocusScroll: () -> Void
    let onDynamicTypeReanchor: () -> Void

    func body(content: Content) -> some View {
        content
            .refreshable(action: onRefresh)
            .onChange(of: isComposing) { _, focused in
                if focused && followingLatest {
                    onComposerFocusScroll()
                }
            }
            .onChange(of: dynamicTypeSize) { _, _ in
                onDynamicTypeReanchor()
            }
    }
}
