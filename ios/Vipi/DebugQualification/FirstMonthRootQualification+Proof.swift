#if DEBUG
import Foundation
import UIKit

extension FirstMonthRootQualification {
    var speechObservations: [[String: Any]] {
        let arguments = ProcessInfo.processInfo.arguments
        guard let index = arguments.firstIndex(of: "-vipi-live-immersion-state"), index + 1 < arguments.count else {
            return []
        }
        let run = arguments[index + 1]
        guard run.count == 3, run.allSatisfy(\.isNumber) else { return [] }
        let file = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("live-immersion-state-\(run).jsonl")
        guard let size = try? file.resourceValues(forKeys: [.fileSizeKey]).fileSize, size <= 524_288,
            let bytes = try? Data(contentsOf: file)
        else { return [] }
        return bytes.split(separator: 10).compactMap {
            try? JSONSerialization.jsonObject(with: Data($0)) as? [String: Any]
        }
    }
    var compositionGeometry: [String: Any] {
        guard ProcessInfo.processInfo.arguments.contains("-vipi-full-translation-sdk-qa") else { return [:] }
        var windows: [[String: Any]] = []
        for scene in UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
        where scene.activationState == .foregroundActive {
            for window in scene.windows where !window.isHidden && window.alpha > 0 {
                var responders: [[String: Any]] = []
                var visited = 0
                func visit(_ view: UIView, _ depth: Int) {
                    guard depth < 32, visited < 4096 else { return }
                    visited += 1
                    if view.isFirstResponder {
                        var item: [String: Any] = [
                            "class": String(describing: type(of: view)),
                            "frame": LiveImmersionQualification.frameFields(view.convert(view.bounds, to: window))
                        ]
                        if let input = view as? any UITextInput, let range = input.selectedTextRange {
                            item["caret"] = LiveImmersionQualification.frameFields(
                                view.convert(input.caretRect(for: range.end), to: window))
                            item["selection_start"] = input.offset(from: input.beginningOfDocument, to: range.start)
                            item["selection_end"] = input.offset(from: input.beginningOfDocument, to: range.end)
                        }
                        if let input = view as? UITextView {
                            item["font_point_size"] = input.font?.pointSize ?? 0
                            item["scroll_enabled"] = input.isScrollEnabled
                            item["content_size"] = [
                                "width": input.contentSize.width, "height": input.contentSize.height
                            ]
                            item["content_offset"] = ["x": input.contentOffset.x, "y": input.contentOffset.y]
                        } else if let input = view as? UITextField {
                            item["font_point_size"] = input.font?.pointSize ?? 0
                        }
                        responders.append(item)
                    }
                    for child in view.subviews { visit(child, depth + 1) }
                }
                visit(window, 0)
                windows.append([
                    "window": LiveImmersionQualification.frameFields(window.bounds),
                    "keyboard_guide": LiveImmersionQualification.frameFields(window.keyboardLayoutGuide.layoutFrame),
                    "first_responders": responders
                ])
            }
        }
        return ["sample_uptime": ProcessInfo.processInfo.systemUptime, "windows": windows]
    }
    /// Public UIKit observations only. This existing proof is refreshed by
    /// VipiApp's 0.5-second TimelineView; it is not a synchronous audit hook.
    var systemTypeDiagnostic: [String: Any] {
        let sampledAt = ProcessInfo.processInfo.systemUptime
        let app = UIApplication.shared
        let scenes: [[String: Any]] = app.connectedScenes.compactMap { $0 as? UIWindowScene }
            .sorted { $0.session.persistentIdentifier < $1.session.persistentIdentifier }
            .map { scene in
                let windows: [[String: Any]] = scene.windows.map { window in
                    // Observe only: never force layout, change a window, or
                    // dismiss an overlay to obtain a passing audit snapshot.
                    var scrolls: [[String: Any]] = []
                    var visited = 0
                    @MainActor func visit(_ view: UIView, depth: Int) {
                        guard depth < 24, visited < 1024 else { return }
                        visited += 1
                        if let scroll = view as? UIScrollView, !scroll.isHidden, scroll.alpha > 0 {
                            var value: [String: Any] = [
                                "class": String(describing: type(of: scroll)),
                                "frame": LiveImmersionQualification.frameFields(
                                    scroll.convert(scroll.bounds, to: window)),
                                "content_width": scroll.contentSize.width, "content_height": scroll.contentSize.height,
                                "offset_x": scroll.contentOffset.x, "offset_y": scroll.contentOffset.y,
                                "alpha": scroll.alpha
                            ]
                            if let collection = scroll as? UICollectionView {
                                value["visible_cells"] = collection.visibleCells.count
                                value["section_count"] = collection.numberOfSections
                            }
                            scrolls.append(value)
                        }
                        for child in view.subviews { visit(child, depth: depth + 1) }
                    }
                    visit(window, depth: 0)
                    return [
                        "category": window.traitCollection.preferredContentSizeCategory.rawValue,
                        "class": String(describing: type(of: window)), "level": window.windowLevel.rawValue,
                        "root_class": window.rootViewController.map { String(describing: type(of: $0)) } ?? "",
                        "root_hidden": window.rootViewController?.viewIfLoaded?.isHidden ?? true,
                        "root_alpha": window.rootViewController?.viewIfLoaded?.alpha ?? 0,
                        "scrolls": scrolls, "visited_views": visited,
                        "is_key": window.isKeyWindow, "is_hidden": window.isHidden,
                        "alpha": Double(window.alpha), "has_root": window.rootViewController != nil,
                        "window_x": Double(window.frame.minX), "window_y": Double(window.frame.minY),
                        "screen_x": Double(window.screen.bounds.minX), "screen_y": Double(window.screen.bounds.minY),
                        "screen_width": Double(window.screen.bounds.width),
                        "screen_height": Double(window.screen.bounds.height),
                        "screen_scale": Double(window.screen.scale),
                        "width": Double(window.bounds.width), "height": Double(window.bounds.height)
                    ]
                }
                return [
                    "foreground_active": scene.activationState == .foregroundActive,
                    "category": scene.traitCollection.preferredContentSizeCategory.rawValue,
                    "windows": windows
                ]
            }
        return [
            "sample_uptime": sampledAt,
            "application_category": app.preferredContentSizeCategory.rawValue,
            "argument_override_present": UserDefaults.standard.volatileDomain(forName: UserDefaults.argumentDomain)
                .keys.contains("UIPreferredContentSizeCategoryName"),
            "scenes": scenes
        ]
    }
    var proof: String {
        do {
            var rows: [ChatItem] = [], draft = ""
            if ledger.profiles == 1 {
                let vault = try MessageVault(account: ledger.account)
                defer { try? vault.close() }
                let history = try ConversationHistory(vault: vault)
                rows = try history.messages(peer: ledger.peer)
                draft = try history.composeDraft(ledger.peer)
            }
            var value: [String: Any] = [
                "starts": ledger.starts, "auth_launches": ledger.launches, "exchanges": ledger.exchanges,
                "callback": ledger.callback ?? "",
                "pending_auth": try KeychainStore.read(account: "pending-sign-in") != nil,
                "session": try KeychainStore.read(account: "session") != nil, "profiles": ledger.profiles,
                "registrations": ledger.registrations,
                "peer_decryptions": ledger.decrypted, "accepted_ids": ledger.acceptedIDs.sorted(),
                "expired_ids": ledger.expiredIDs.sorted(),
                "expired_posts": ledger.expiredPosts, "receipts": ledger.receipts.count, "draft": draft,
                "texts": rows.map(\.text), "ids": rows.map { $0.id.uuidString.lowercased() },
                "states": rows.map(\.state),
                "base_active": false, "bot_active": false,
                "trial_started": "",
                "trial_ends": "",
                "purchase_ready": false, "unexpected": ledger.unexpected,
                "invitation_username": ledger.invitationCaptured == true
                    ? UserDefaults.standard.string(forKey: "invitationUsername") ?? "" : "",
                "friend_username_lookups": ledger.friendUsernameLookups ?? 0,
                "group_requests": ledger.groupRequests ?? 0,
                "composer_activity_requests": ledger.typingUpdates ?? [],
                "visible_receipt_requests": ledger.visibleReadRequests ?? 0,
                "inbox_rows": ProcessInfo.processInfo.arguments.contains("-vipi-inbox-populated-qa")
                    ? (chats.last?.threads.map { thread -> [String: Any] in
                        [
                            "peer": thread.peer.uuidString.lowercased(), "name": chats.last?.name(thread.peer) ?? "",
                            "text": thread.latest?.text ?? "", "unread": thread.unread,
                            "state": thread.latest?.state ?? ""
                        ]
                    } ?? []) : [],
                "controlled_peer_read_acknowledgement": ProcessInfo.processInfo.arguments.contains(
                    "-vipi-chat-polish-qa"),
                "notifications_authorization": PushNotifications.shared.authorization.rawValue,
                "notifications_enabled": PushNotifications.shared.enabled,
                "controlled_sdk_translation": ProcessInfo.processInfo.arguments.contains(
                    "-vipi-full-translation-sdk-qa"),
                "controlled_translation_inputs": ledger.controlledTranslations,
                "controlled_translation_failures": ledger.controlledTranslationFailures,
                "gesture_policy_seen": UserDefaults.standard.bool(forKey: "full-message-gestures-v1-seen"),
                "controlled_native_faces": speechObservations.filter {
                    $0["event"] as? String == "full_message_native_face"
                },
                "composition_geometry": compositionGeometry,
                "current_message_viewport": LiveImmersionQualification.currentMessageViewport,
                "current_message_rows": LiveImmersionQualification.currentMessageRows,
                "full_message_geometry": Array(
                    speechObservations.filter { ($0["event"] as? String ?? "").hasSuffix("_geometry") }.suffix(64)),
                // Scroll/row callbacks can fill the recent event window while
                // the composer stays still. Keep its actual latest measurement.
                "full_message_composer_geometry": speechObservations.last {
                    $0["event"] as? String == "full_message_composer_geometry"
                } ?? [:],
                "speech_inputs": speechObservations.filter { $0["event"] as? String == "speech_input" }.count,
                "speech_played": speechObservations.filter { $0["event"] as? String == "speech_file_played_back" }
                    .count,
                "speech_last_output": speechObservations.last { $0["event"] as? String == "speech_file_played_back" }
                    ?? [:],
                "speech_last_input": speechObservations.last { $0["event"] as? String == "speech_input" } ?? [:]
            ]
            if Self.siwaEnabled {
                value["created_username"] = ledger.createdUsername ?? ""
                value["created_display_name"] = ledger.createdDisplayName ?? ""
            }
            if Self.marketingEnabled {
                value["marketing"] = [
                    "controlled_screenshot_data": true, "model_inference_proof": false,
                    "account_name": "Alex", "friend_name": "Maya",
                    "originals": Self.marketingTurns.map { $0.text },
                    "practice": Self.marketingTurns.map { $0.practice }
                ]
            }
            if ProcessInfo.processInfo.arguments.contains("-vipi-inbox-populated-qa") {
                value["inbox_target"] = chats.last?.translationOwner?.pair.target ?? ""
            }
            if pendingPairEnabled, ledger.profiles == 1 {
                let vault = try MessageVault(account: ledger.account)
                defer { try? vault.close() }
                value["pending_pair"] = try vault.transaction { try pendingPairProof(rows: rows, vault: vault) }
            }
            if ProcessInfo.processInfo.environment["VIPI_SYSTEM_TYPE_DIAGNOSTIC"] == "true" {
                value["system_type_diagnostic"] = systemTypeDiagnostic
            }
            return String(
                decoding: try JSONSerialization.data(withJSONObject: value, options: [.sortedKeys]), as: UTF8.self)
        } catch { return "{\"durable_read_failed\":true}" }
    }
}
#endif
