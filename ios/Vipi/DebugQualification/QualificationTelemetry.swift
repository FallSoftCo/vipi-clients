#if DEBUG
import AVFAudio
import CryptoKit
import SwiftUI
import UIKit

/// Ownership: DebugQualification telemetry sink for owned QA instrumentation.
/// Threading: All observation recording is `@MainActor`-isolated; writes append
/// bounded JSONL (< 512 KiB) inside the app Documents directory only when explicit
/// launch arguments opt in.
/// Security: Never records message plaintext, keys, tokens, or audio; hashes text
/// with SHA-256 and compiles to zero-cost no-op stubs in Release builds.
struct FullMessageViewportGeometry: Equatable {
    let offset: CGPoint, content: CGSize, container: CGSize, visible: CGRect
    let leading: CGFloat, trailing: CGFloat, top: CGFloat, bottom: CGFloat
    init(_ value: ScrollGeometry) {
        offset = value.contentOffset
        content = value.contentSize
        container = value.containerSize
        visible = value.visibleRect
        leading = value.contentInsets.leading
        trailing = value.contentInsets.trailing
        top = value.contentInsets.top
        bottom = value.contentInsets.bottom
    }
    var fields: [String: Any] {
        [
            "offset_x": offset.x, "offset_y": offset.y, "content_width": content.width,
            "content_height": content.height,
            "container_width": container.width, "container_height": container.height,
            "visible_x": visible.minX, "visible_y": visible.minY, "visible_width": visible.width,
            "visible_height": visible.height,
            "inset_leading": leading, "inset_trailing": trailing, "inset_top": top, "inset_bottom": bottom
        ]
    }
}

/// Explicit debug-only observation of owned live QA sessions. Contains no
/// message text, keys, tokens or audio; it never changes presentation state.
@MainActor enum LiveImmersionQualification {
    static func installHooks() {
        QualificationHooks.fullMessageGeometryEnabled = { fullMessageGeometryEnabled }
        QualificationHooks.onParagraphGeometry = { rect, digest in
            recordFullMessageGeometry([
                "event": "full_message_paragraph_geometry",
                "text_sha256": digest, "frame": frameFields(rect)
            ])
        }
        QualificationHooks.onSpeech = { message, spans in
            recordSpeech(message, spans: spans)
        }
        QualificationHooks.onSpeechActiveWord = { messageID, sampleTime, start, length in
            recordSpeechActiveWord(messageID: messageID, sampleTime: sampleTime, start: start, length: length)
        }
        QualificationHooks.onSpeechFileScheduled = { messageID, fileName, frames, sampleRate in
            recordSpeechFileScheduled(
                messageID: messageID, fileName: fileName, frames: frames, sampleRate: sampleRate)
        }
        QualificationHooks.onSpeechFilePlayedBack = {
            messageID, fileName, frames, sampleRate, sampleTime, engineRunning in
            recordFirstMonthSpeechOutput([
                "event": "speech_file_played_back",
                "message_id": messageID, "audio_file": fileName,
                "frames": frames, "sample_rate": sampleRate,
                "node_sample_time": sampleTime, "engine_running": engineRunning,
                "callback": "dataPlayedBack", "epoch_matches": true
            ])
        }
        QualificationHooks.onNativeFace = { showingMeaning, showingNativeScript, original, displayed in
            recordNativeFace(
                showingMeaning: showingMeaning, showingNativeScript: showingNativeScript,
                original: original, displayed: displayed)
        }
        QualificationHooks.onTimelineViewportAndRows = { viewport, rows in
            recordTimelineViewportAndRows(viewport: viewport, rows: rows)
        }
        QualificationHooks.onVisibleGeometry = { viewport, incoming, outgoing, foreground in
            recordVisibleGeometry(
                viewport: viewport, incoming: incoming, outgoing: outgoing, foreground: foreground)
        }
        QualificationHooks.onComposerGeometry = { frame in
            recordComposerGeometry(frame)
        }
        QualificationHooks.onModeSwitch = { next, followingLatest, composing, count, offset, bottomInset in
            recordModeSwitch(
                next: next, followingLatest: followingLatest, composing: composing,
                count: count, offset: offset, bottomInset: bottomInset)
        }
        QualificationHooks.onLatestScrollCommand = {
            reason, target, topInset, fallback, leadingInset, offset, viewportHeight, bottomInset,
            followingLatest, scrolling in
            recordLatestScrollCommand(
                reason: reason, target: target, topInset: topInset, fallback: fallback,
                leadingInset: leadingInset, offset: offset, viewportHeight: viewportHeight,
                bottomInset: bottomInset, followingLatest: followingLatest, scrolling: scrolling)
        }
        QualificationHooks.onViewportChange = {
            offset, visibleOffset, height, content, bottomInset, topInset,
            followingLatest, scrolling, userScrolling, composing, draftEmpty in
            recordViewportChange(
                offset: offset, visibleOffset: visibleOffset, height: height, content: content,
                bottomInset: bottomInset, topInset: topInset, followingLatest: followingLatest,
                scrolling: scrolling, userScrolling: userScrolling, composing: composing, draftEmpty: draftEmpty)
        }
        QualificationHooks.onTextSizeAnchor = { messageID, latest, actual, desired, delta in
            recordTextSizeAnchor(
                messageID: messageID, latest: latest, actual: actual, desired: desired, delta: delta)
        }
    }

    private static func digest(_ text: String) -> String {
        SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
    }
    static func recordSpeech(_ message: String, spans: [(text: String, language: String)]) {
        let arguments = ProcessInfo.processInfo.arguments
        let authoredWelcome =
            arguments.contains("-vipi-welcome") && Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa"
        let ownedFirstMonth =
            Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa" && arguments.contains("-vipi-first-month-root-qa")
            && FirstMonthRootQualification.current != nil
        guard (arguments.contains("-vipi-timeline-qa") || authoredWelcome || ownedFirstMonth),
            arguments.contains("-vipi-live-immersion-state")
        else { return }
        record([
            "event": "speech_input", "message_id": message,
            "inputs": spans.map { span in
                [
                    "language": span.language, "utf8_bytes": span.text.utf8.count,
                    "sha256": digest(span.text)
                ] as [String: Any]
            }
        ])
    }
    static func recordSpeechActiveWord(messageID: String, sampleTime: Int64, start: Int, length: Int) {
        recordFirstMonthSpeechOutput([
            "event": "speech_active_word", "message_id": messageID,
            "source": "synthesis_metadata_and_player_sample_time", "sample_time": sampleTime,
            "start": start, "length": length
        ])
    }
    static func recordSpeechFileScheduled(messageID: String, fileName: String, frames: Int64, sampleRate: Double) {
        recordFirstMonthSpeechOutput([
            "event": "speech_file_scheduled",
            "message_id": messageID, "audio_file": fileName,
            "frames": frames, "sample_rate": sampleRate
        ])
    }
    static func recordSpeechFilePlayedBack(
        messageID: String, fileName: String, frames: Int64, sampleRate: Double,
        player: AVAudioPlayerNode?, engineRunning: Bool
    ) {
        let sampleTime =
            player.flatMap { node in
                node.lastRenderTime.flatMap { node.playerTime(forNodeTime: $0)?.sampleTime }
            } ?? 0
        recordFirstMonthSpeechOutput([
            "event": "speech_file_played_back",
            "message_id": messageID, "audio_file": fileName,
            "frames": frames, "sample_rate": sampleRate,
            "node_sample_time": sampleTime, "engine_running": engineRunning,
            "callback": "dataPlayedBack", "epoch_matches": true
        ])
    }
    static func recordNativeFace(
        showingMeaning: Bool, showingNativeScript: Bool, original: String, displayed: String
    ) {
        guard Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa",
            ProcessInfo.processInfo.arguments.contains("-vipi-full-translation-sdk-qa"),
            FirstMonthRootQualification.current != nil
        else { return }
        record([
            "event": "full_message_native_face",
            "showing_meaning": showingMeaning, "showing_native_script": showingNativeScript,
            "original_sha256": digest(original), "displayed_sha256": digest(displayed)
        ])
    }
    static func recordTimelineViewportAndRows(viewport: CGRect, rows: [UUID: CGRect]) {
        recordCurrentMessageViewport(viewport)
        recordCurrentMessageRows(rows)
    }
    static func recordVisibleGeometry(
        viewport: CGRect, incoming: Set<UUID>, outgoing: Set<UUID>, foreground: Bool
    ) {
        recordFullMessageGeometry([
            "event": "full_message_visible_geometry",
            "viewport": frameFields(viewport),
            "incoming": incoming.map { $0.uuidString.lowercased() }.sorted(),
            "outgoing": outgoing.map { $0.uuidString.lowercased() }.sorted(), "foreground": foreground
        ])
    }
    static func recordComposerGeometry(_ frame: CGRect) {
        recordFullMessageGeometry([
            "event": "full_message_composer_geometry", "frame": frameFields(frame)
        ])
    }
    static func recordModeSwitch(
        next: String, followingLatest: Bool, composing: Bool, count: Int, offset: CGFloat, bottomInset: CGFloat
    ) {
        record([
            "event": "mode_switch", "next": next,
            "following_latest": followingLatest, "composing": composing, "count": count,
            "offset": Double(offset), "bottom_inset": Double(bottomInset)
        ])
    }
    static func recordLatestScrollCommand(
        reason: String, target: CGFloat, topInset: CGFloat, fallback: CGFloat, leadingInset: CGFloat,
        offset: CGFloat, viewportHeight: CGFloat, bottomInset: CGFloat, followingLatest: Bool, scrolling: Bool
    ) {
        record([
            "event": "latest_scroll_command", "reason": reason,
            "target_y": Double(target), "command_y": Double(target + topInset),
            "fallback_y": Double(fallback), "target_x": Double(-leadingInset),
            "offset_y": Double(offset),
            "viewport_height": Double(viewportHeight), "bottom_inset": Double(bottomInset),
            "following_latest": followingLatest, "scrolling": scrolling
        ])
    }
    static func recordViewportChange(
        offset: CGFloat, visibleOffset: CGFloat, height: CGFloat, content: CGFloat,
        bottomInset: CGFloat, topInset: CGFloat, followingLatest: Bool, scrolling: Bool,
        userScrolling: Bool, composing: Bool, draftEmpty: Bool
    ) {
        record([
            "event": "viewport", "offset": Double(offset), "visible_offset": Double(visibleOffset),
            "height": Double(height), "content": Double(content),
            "bottom_inset": Double(bottomInset), "top_inset": Double(topInset),
            "following_latest": followingLatest, "scrolling": scrolling, "user_scrolling": userScrolling,
            "composing": composing, "draft_empty": draftEmpty
        ])
    }
    static func recordTextSizeAnchor(
        messageID: UUID, latest: Bool, actual: CGFloat, desired: CGFloat, delta: CGFloat
    ) {
        record([
            "event": "text_size_anchor", "message_id": messageID.uuidString,
            "latest": latest, "actual": Double(actual), "desired": Double(desired),
            "delta": Double(delta)
        ])
    }
    static var fullMessageGeometryEnabled: Bool {
        Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa"
            && ProcessInfo.processInfo.arguments.contains("-vipi-full-translation-sdk-qa")
            && FirstMonthRootQualification.current != nil
    }
    private(set) static var currentMessageViewport: [String: Double] = [:]
    private(set) static var currentMessageRows: [String: [String: Any]] = [:]
    static func recordCurrentMessageRows(_ frames: [UUID: CGRect]) {
        guard fullMessageGeometryEnabled else { return }
        currentMessageRows = Dictionary(
            uniqueKeysWithValues: frames.map { ($0.key.uuidString.lowercased(), frameFields($0.value)) })
    }
    static func recordCurrentMessageViewport(_ frame: CGRect) {
        guard fullMessageGeometryEnabled,
            [frame.minX, frame.minY, frame.width, frame.height].allSatisfy({ $0.isFinite })
        else { return }
        currentMessageViewport = [
            "x": Double(frame.minX), "y": Double(frame.minY), "width": Double(frame.width),
            "height": Double(frame.height)
        ]
    }
    static func recordFullMessageGeometry(_ fields: [String: Any]) {
        guard fullMessageGeometryEnabled else { return }
        record(fields)
    }
    static func frameFields(_ value: CGRect) -> [String: Any] {
        guard [value.minX, value.minY, value.width, value.height].allSatisfy({ $0.isFinite }) else {
            return ["unavailable": true]
        }
        return ["x": value.minX, "y": value.minY, "width": value.width, "height": value.height]
    }
    static func recordFirstMonthSpeechOutput(_ fields: [String: Any]) {
        guard Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa",
            ProcessInfo.processInfo.arguments.contains("-vipi-first-month-root-qa"),
            FirstMonthRootQualification.current != nil
        else { return }
        record(fields)
    }
    static func record(_ fields: [String: Any]) {
        let arguments = ProcessInfo.processInfo.arguments
        guard let index = arguments.firstIndex(of: "-vipi-live-immersion-state"), index + 1 < arguments.count else {
            return
        }
        let revision = arguments[index + 1]
        guard revision.count == 3, revision.allSatisfy(\.isNumber) else { return }
        let file = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent(
            "live-immersion-state-\(revision).jsonl")
        if let size = try? file.resourceValues(forKeys: [.fileSizeKey]).fileSize, size > 524_288 { return }
        var row = fields
        row["at"] = Date().timeIntervalSince1970
        guard var data = try? JSONSerialization.data(withJSONObject: row, options: [.sortedKeys]) else { return }
        data.append(10)
        if !FileManager.default.fileExists(atPath: file.path) {
            FileManager.default.createFile(atPath: file.path, contents: nil)
        }
        guard let handle = try? FileHandle(forWritingTo: file) else { return }
        defer { try? handle.close() }
        try? handle.seekToEnd()
        try? handle.write(contentsOf: data)
    }
}

/// Records real platform state only in the explicitly selected synthetic QA
/// conversation. Absent from Release, and never enabled for a signed-in chat.
@MainActor enum VoiceOverQualification {
    static func record(_ event: String, enabled: Bool, original: Bool) {
        let arguments = ProcessInfo.processInfo.arguments
        guard arguments.contains("-vipi-timeline-qa"),
            let index = arguments.firstIndex(of: "-vipi-voiceover-qa"), index + 1 < arguments.count
        else { return }
        let revision = arguments[index + 1]
        guard revision.count == 3, revision.allSatisfy(\.isNumber) else { return }
        let row: [String: Any] = [
            "event": event, "at": Date().timeIntervalSince1970,
            "swiftui_voiceover": enabled, "uikit_voiceover": UIAccessibility.isVoiceOverRunning,
            "original_phase": original, "app_state": UIApplication.shared.applicationState.rawValue
        ]
        guard var data = try? JSONSerialization.data(withJSONObject: row, options: [.sortedKeys]) else { return }
        data.append(10)
        let file = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("voiceover-state-\(revision).jsonl")
        if !FileManager.default.fileExists(atPath: file.path) {
            FileManager.default.createFile(atPath: file.path, contents: nil)
        }
        guard let handle = try? FileHandle(forWritingTo: file) else { return }
        defer { try? handle.close() }
        try? handle.seekToEnd()
        try? handle.write(contentsOf: data)
    }
}
#else
import AVFAudio
import CoreGraphics
import Foundation
import UIKit

@MainActor enum LiveImmersionQualification {
    @inline(__always) static func installHooks() {}
    @inline(__always) static func recordSpeech(_ message: String, spans: [(text: String, language: String)]) {}
    @inline(__always) static func recordSpeechActiveWord(messageID: String, sampleTime: Int64, start: Int, length: Int)
    {}
    @inline(__always) static func recordSpeechFileScheduled(
        messageID: String, fileName: String, frames: Int64, sampleRate: Double
    ) {}
    @inline(__always) static func recordSpeechFilePlayedBack(
        messageID: String, fileName: String, frames: Int64, sampleRate: Double,
        player: AVAudioPlayerNode?, engineRunning: Bool
    ) {}
    @inline(__always) static func recordNativeFace(
        showingMeaning: Bool, showingNativeScript: Bool, original: String, displayed: String
    ) {}
    @inline(__always) static func recordTimelineViewportAndRows(viewport: CGRect, rows: [UUID: CGRect]) {}
    @inline(__always) static func recordVisibleGeometry(
        viewport: CGRect, incoming: Set<UUID>, outgoing: Set<UUID>, foreground: Bool
    ) {}
    @inline(__always) static func recordComposerGeometry(_ frame: CGRect) {}
    @inline(__always) static func recordModeSwitch(
        next: String, followingLatest: Bool, composing: Bool, count: Int, offset: CGFloat, bottomInset: CGFloat
    ) {}
    @inline(__always) static func recordLatestScrollCommand(
        reason: String, target: CGFloat, topInset: CGFloat, fallback: CGFloat, leadingInset: CGFloat,
        offset: CGFloat, viewportHeight: CGFloat, bottomInset: CGFloat, followingLatest: Bool, scrolling: Bool
    ) {}
    @inline(__always) static func recordViewportChange(
        offset: CGFloat, visibleOffset: CGFloat, height: CGFloat, content: CGFloat,
        bottomInset: CGFloat, topInset: CGFloat, followingLatest: Bool, scrolling: Bool,
        userScrolling: Bool, composing: Bool, draftEmpty: Bool
    ) {}
    @inline(__always) static func recordTextSizeAnchor(
        messageID: UUID, latest: Bool, actual: CGFloat, desired: CGFloat, delta: CGFloat
    ) {}
}
#endif
