#if DEBUG
import SwiftUI

/// Ownership: DebugQualification view-level geometry and pending-pair probes.
/// Threading: SwiftUI view modifiers evaluated on the main actor.
/// Security: Compiles to zero-cost identity (`self`) pass-throughs in Release.
struct PendingPairRootBinding: View {
    let autoplay: ChatAutoplay
    let speech: SpeechPlayback
    var body: some View {
        if let fixture = FirstMonthRootQualification.current, fixture.pendingPairEnabled {
            Color.clear.frame(width: 1, height: 1).allowsHitTesting(false).accessibilityHidden(true)
                .task(id: autoplay.ownerID) { fixture.bindPendingPair(autoplay: autoplay, speech: speech) }
        }
    }
}

extension View {
    func qualificationRowGeometry(messageID: UUID, outgoing: Bool) -> some View {
        onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: { value in
            LiveImmersionQualification.recordFullMessageGeometry([
                "event": "full_message_row_geometry", "message_id": messageID.uuidString,
                "outgoing": outgoing, "frame": LiveImmersionQualification.frameFields(value)
            ])
        }
    }

    func qualificationScrollGeometry(composing: Bool) -> some View {
        onScrollGeometryChange(for: FullMessageViewportGeometry.self) {
            FullMessageViewportGeometry($0)
        } action: { _, value in
            var fields = value.fields
            fields["event"] = "full_message_scroll_geometry"
            fields["composing"] = composing
            LiveImmersionQualification.recordFullMessageGeometry(fields)
        }
    }

    func qualificationPendingPairBinding(autoplay: ChatAutoplay, speech: SpeechPlayback) -> some View {
        background { PendingPairRootBinding(autoplay: autoplay, speech: speech) }
    }
}
#else
import SwiftUI

extension View {
    @inline(__always) func qualificationRowGeometry(messageID: UUID, outgoing: Bool) -> Self { self }
    @inline(__always) func qualificationScrollGeometry(composing: Bool) -> Self { self }
    @inline(__always) func qualificationPendingPairBinding(autoplay: ChatAutoplay, speech: SpeechPlayback) -> Self {
        self
    }
}
#endif
