#if DEBUG
import SwiftUI
import UIKit

/// Ownership: DebugQualification observer for copy-original preservation proofs.
/// Threading: SwiftUI view and `TimelineView` evaluated on the main actor.
/// Security: Active only under owned uxqa bundle with isolated clipboard env;
/// compiles to an identity `self` pass-through in Release builds.
struct CopyOriginalProof: View {
    let context: CopyOriginalContext
    let autoplay: ChatAutoplay
    let speech: SpeechPlayback
    var body: some View {
        if Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa",
            ProcessInfo.processInfo.arguments.contains("-vipi-first-month-root-qa"),
            ProcessInfo.processInfo.arguments.contains("-vipi-copy-original-root-qa"),
            !ProcessInfo.processInfo.arguments.contains("-vipi-draft-boundary-root-qa"),
            ProcessInfo.processInfo.environment["VIPI_COPY_CLIPBOARD_ISOLATED"] == "true"
        {
            TimelineView(.periodic(from: .now, by: 0.1)) { _ in
                Text("Copy QA").font(.system(size: 1)).frame(width: 1, height: 1)
                    .accessibilityIdentifier("copy-original-proof|" + proof)
                    .allowsHitTesting(false)
            }
        }
    }
    private var proof: String {
        var value: [String: Any] = [
            "holding_layout": context.holdingLayout,
            "autoplay": autoplay.enabled, "speech_state": String(describing: speech.state),
            "active_message": speech.activeMessage ?? "",
            "clipboard": UIPasteboard.general.string ?? ""
        ]
        value.merge(context.anchorProof, uniquingKeysWith: { _, new in new })
        if let window = context.anchor?.window {
            value["keyboard_visible"] = context.keyboardVisible(in: window).map { $0 as Any } ?? NSNull()
            value["capture_stage"] = context.captureStage
            value["capture_revision"] = context.captureRevision
            value["menu_generation"] = context.menuGeneration
            value["menu_signal_attached"] = context.menuSignalAttached
            value["captured_keyboard_visible"] = context.capturedKeyboardVisible.map { $0 as Any } ?? NSNull()
            value["restore_outcome"] = context.restoreOutcome
            value["captured_timeline_scrolls"] = context.capturedTimelineScrolls
            value["selection"] = context.selectionProof(in: window)
        }
        return String(
            decoding: (try? JSONSerialization.data(withJSONObject: value, options: .sortedKeys)) ?? Data(),
            as: UTF8.self)
    }
}

extension View {
    @ViewBuilder func copyOriginalProof(context: CopyOriginalContext, autoplay: ChatAutoplay, speech: SpeechPlayback)
        -> some View
    {
        overlay(alignment: .topLeading) { CopyOriginalProof(context: context, autoplay: autoplay, speech: speech) }
    }
}
#else
import SwiftUI

extension View {
    @inline(__always) func copyOriginalProof(
        context: CopyOriginalContext, autoplay: ChatAutoplay, speech: SpeechPlayback
    ) -> Self {
        self
    }
}
#endif
