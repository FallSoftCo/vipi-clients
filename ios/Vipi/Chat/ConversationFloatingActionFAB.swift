import SwiftUI
import VipiCore

/// Manual-action-only floating icon FAB kinds surfaced unobtrusively at the trailing edge
/// above the chat composer when the software keyboard is closed.
enum ConversationFloatingActionKind: String, Equatable, Sendable {
    case changedKeys
    case groupKeys
    case sendError
    case groupSync
    case missingVoice
    case notifications
    case micPermission
    case cameraPermission
}

/// Eye-catching corner status badge communicating why a floating action FAB invites a tap.
enum ConversationFloatingActionBadge: String, Equatable, Sendable {
    case download
    case caution

    var symbolName: String {
        switch self {
        case .download: "arrow.down"
        case .caution: "exclamationmark"
        }
    }
}

/// Compact descriptor for a single trailing-edge floating action FAB (`44pt` hit target, 0–1 short word).
struct ConversationFloatingActionItem: Identifiable, Equatable, Sendable {
    var id: String { kind.rawValue }
    let kind: ConversationFloatingActionKind
    let symbolName: String
    let shortLabel: String
    let accessibilityLabel: String
    let accessibilityIdentifier: String
    var badge: ConversationFloatingActionBadge = .caution
    var isAlert: Bool = false
    var isDismissible: Bool = false
}

/// Pure policy deciding when floating manual-action FABs appear above 1:1 & Group composers.
///
/// Design invariants (`#49`):
/// - Recoverable/background work (group bootstrap/SKDM sync, unrequested voice prep, translation
///   downloads, transient retries) resolves quietly without cluttering the chat footer.
/// - Manual-action-only items appear as compact trailing icon-first FABs ONLY while the keyboard,
///   composer focus, voice recorder, and active call dock are all inactive.
/// - At most `maxVisibleFABs` (`2`) items render simultaneously so messages stay spacious.
enum ConversationFooterAlertPolicy: Sendable {
    static let maxVisibleFABs = 2
    static let fabMinSizePt: CGFloat = 44

    static func shouldShowFloatingActionFABs(
        keyboardVisible: Bool,
        composerFocused: Bool,
        voiceRecorderActive: Bool,
        activeCallDockOpen: Bool,
        isSuppressedConversation: Bool
    ) -> Bool {
        !keyboardVisible
            && !composerFocused
            && !voiceRecorderActive
            && !activeCallDockOpen
            && !isSuppressedConversation
    }

    static func shouldSurfaceManualVoiceAction(
        userRequestedVoiceAction: Bool,
        speechUnavailableOrErrored: Bool,
        neuralDownloadFailed: Bool,
        neuralDownloading: Bool
    ) -> Bool {
        guard userRequestedVoiceAction else { return false }
        return speechUnavailableOrErrored || neuralDownloadFailed || neuralDownloading
    }

    static func usesCircleOnly(itemIndex: Int, totalCount: Int) -> Bool {
        totalCount > 1 && itemIndex > 0
    }

    static func directActions(
        changedIdentities: Bool,
        sendError: String?,
        needsRetryLoad: Bool,
        needsManualVoiceAction: Bool,
        showNotificationPrompt: Bool,
        micPermissionDenied: Bool,
        cameraPermissionDenied: Bool
    ) -> [ConversationFloatingActionItem] {
        var items: [ConversationFloatingActionItem] = []
        if changedIdentities {
            items.append(
                ConversationFloatingActionItem(
                    kind: .changedKeys,
                    symbolName: "lock.trianglebadge.exclamationmark",
                    shortLabel: String(localized: "Keys"),
                    accessibilityLabel: String(localized: "Review changed keys"),
                    accessibilityIdentifier: "composer-peer-identity-review",
                    isAlert: true
                )
            )
        }
        if let sendError, !sendError.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            items.append(
                ConversationFloatingActionItem(
                    kind: .sendError,
                    symbolName: needsRetryLoad ? "arrow.clockwise" : "exclamationmark.triangle.fill",
                    shortLabel: needsRetryLoad ? String(localized: "Retry") : String(localized: "Status"),
                    accessibilityLabel: needsRetryLoad
                        ? String(localized: "Try again")
                        : String(localized: "Message status"),
                    accessibilityIdentifier: needsRetryLoad ? "composer-retry-load" : "composer-send-error",
                    isAlert: true
                )
            )
        }
        if needsManualVoiceAction {
            items.append(
                ConversationFloatingActionItem(
                    kind: .missingVoice,
                    symbolName: "speaker.wave.2.fill",
                    shortLabel: String(localized: "Voice"),
                    accessibilityLabel: String(localized: "Prepare spoken voice"),
                    accessibilityIdentifier: "chat-voice-recovery",
                    badge: .download
                )
            )
        }
        if micPermissionDenied {
            items.append(
                ConversationFloatingActionItem(
                    kind: .micPermission,
                    symbolName: "mic.slash.fill",
                    shortLabel: String(localized: "Mic"),
                    accessibilityLabel: String(localized: "Open Settings for microphone"),
                    accessibilityIdentifier: "composer-mic-permission-fab"
                )
            )
        }
        if cameraPermissionDenied {
            items.append(
                ConversationFloatingActionItem(
                    kind: .cameraPermission,
                    symbolName: "camera.fill",
                    shortLabel: String(localized: "Camera"),
                    accessibilityLabel: String(localized: "Open Settings for camera"),
                    accessibilityIdentifier: "camera-permission-notice"
                )
            )
        }
        if showNotificationPrompt {
            items.append(
                ConversationFloatingActionItem(
                    kind: .notifications,
                    symbolName: "bell.badge.fill",
                    shortLabel: String(localized: "Notify"),
                    accessibilityLabel: String(localized: "Turn on notifications"),
                    accessibilityIdentifier: "reply-notification-enable",
                    isDismissible: true
                )
            )
        }
        return Array(items.prefix(maxVisibleFABs))
    }

    static func groupActions(
        isUnbootstrapped: Bool,
        isBootstrapPending: Bool,
        hasGroupNotice: Bool,
        sendError: String?,
        needsManualVoiceAction: Bool,
        showNotificationPrompt: Bool,
        micPermissionDenied: Bool,
        cameraPermissionDenied: Bool
    ) -> [ConversationFloatingActionItem] {
        var items: [ConversationFloatingActionItem] = []
        // Recoverable SKDM/bootstrap confirmation resolves silently in the background.
        if isUnbootstrapped && !isBootstrapPending {
            items.append(
                ConversationFloatingActionItem(
                    kind: .groupKeys,
                    symbolName: "lock.trianglebadge.exclamationmark",
                    shortLabel: String(localized: "Keys"),
                    accessibilityLabel: String(localized: "Open Group info to resync encryption"),
                    accessibilityIdentifier: "group-encryption-resync-fab",
                    isAlert: true
                )
            )
        }
        if hasGroupNotice {
            items.append(
                ConversationFloatingActionItem(
                    kind: .groupSync,
                    symbolName: "arrow.clockwise",
                    shortLabel: String(localized: "Sync"),
                    accessibilityLabel: String(localized: "Refresh group"),
                    accessibilityIdentifier: "group-notice-refresh-fab",
                    isAlert: true
                )
            )
        }
        if let sendError, !sendError.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            items.append(
                ConversationFloatingActionItem(
                    kind: .sendError,
                    symbolName: "exclamationmark.triangle.fill",
                    shortLabel: String(localized: "Status"),
                    accessibilityLabel: String(localized: "Message status"),
                    accessibilityIdentifier: "group-send-error-fab",
                    isAlert: true
                )
            )
        }
        if needsManualVoiceAction {
            items.append(
                ConversationFloatingActionItem(
                    kind: .missingVoice,
                    symbolName: "speaker.wave.2.fill",
                    shortLabel: String(localized: "Voice"),
                    accessibilityLabel: String(localized: "Prepare spoken voice"),
                    accessibilityIdentifier: "group-voice-recovery-fab",
                    badge: .download
                )
            )
        }
        if micPermissionDenied {
            items.append(
                ConversationFloatingActionItem(
                    kind: .micPermission,
                    symbolName: "mic.slash.fill",
                    shortLabel: String(localized: "Mic"),
                    accessibilityLabel: String(localized: "Open Settings for microphone"),
                    accessibilityIdentifier: "group-mic-permission-fab"
                )
            )
        }
        if cameraPermissionDenied {
            items.append(
                ConversationFloatingActionItem(
                    kind: .cameraPermission,
                    symbolName: "camera.fill",
                    shortLabel: String(localized: "Camera"),
                    accessibilityLabel: String(localized: "Open Settings for camera"),
                    accessibilityIdentifier: "camera-permission-notice"
                )
            )
        }
        if showNotificationPrompt {
            items.append(
                ConversationFloatingActionItem(
                    kind: .notifications,
                    symbolName: "bell.badge.fill",
                    shortLabel: String(localized: "Notify"),
                    accessibilityLabel: String(localized: "Turn on notifications"),
                    accessibilityIdentifier: "reply-notification-enable",
                    isDismissible: true
                )
            )
        }
        return Array(items.prefix(maxVisibleFABs))
    }
}

/// Compact frosted trailing-edge floating action dock hosting manual-action-only FABs above the composer.
struct ConversationFloatingActionFABDock: View {
    let items: [ConversationFloatingActionItem]
    let keyboardVisible: Bool
    let composerFocused: Bool
    let voiceRecorderActive: Bool
    let activeCallDockOpen: Bool
    var isSuppressedConversation: Bool = false
    let onAction: (ConversationFloatingActionKind) -> Void
    var onDismiss: ((ConversationFloatingActionKind) -> Void)? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var visible: Bool {
        ConversationFooterAlertPolicy.shouldShowFloatingActionFABs(
            keyboardVisible: keyboardVisible,
            composerFocused: composerFocused,
            voiceRecorderActive: voiceRecorderActive,
            activeCallDockOpen: activeCallDockOpen,
            isSuppressedConversation: isSuppressedConversation
        ) && !items.isEmpty
    }

    var body: some View {
        if visible {
            VStack(alignment: .trailing, spacing: 8) {
                ForEach(Array(items.enumerated()), id: \.element.id) { index, item in
                    let circleOnly = ConversationFooterAlertPolicy.usesCircleOnly(
                        itemIndex: index,
                        totalCount: items.count
                    )
                    fabControl(item: item, circleOnly: circleOnly)
                }
            }
            .transition(
                reduceMotion
                    ? .opacity
                    : .opacity.combined(with: .scale(scale: 0.90, anchor: .bottomTrailing))
            )
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("conversation-floating-action-fab-dock")
        }
    }

    @ViewBuilder
    private func fabControl(item: ConversationFloatingActionItem, circleOnly: Bool) -> some View {
        let tint: Color = item.isAlert ? VipiDesign.destructiveText : VipiDesign.highlight
        let badgeColor: Color =
            item.badge == .download
            ? VipiDesign.highlight
            : (item.isAlert ? VipiDesign.destructiveText : Color(red: 0.85, green: 0.45, blue: 0.08))
        let minSize = ConversationFooterAlertPolicy.fabMinSizePt

        HStack(spacing: 4) {
            Button {
                VipiHaptics.selectionChanged()
                onAction(item.kind)
            } label: {
                if circleOnly {
                    Image(systemName: item.symbolName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(tint)
                        .frame(width: minSize, height: minSize)
                        .contentShape(Circle())
                } else {
                    HStack(spacing: 6) {
                        Image(systemName: item.symbolName)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(tint)
                        Text(verbatim: item.shortLabel)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(1)
                    }
                    .padding(.leading, 13)
                    .padding(.trailing, item.isDismissible ? 6 : 14)
                    .frame(minWidth: minSize, minHeight: minSize)
                    .contentShape(Capsule())
                }
            }
            .buttonStyle(VipiPressStyle(scale: 0.96))
            .accessibilityLabel(item.accessibilityLabel)
            .accessibilityIdentifier(item.accessibilityIdentifier)

            if item.isDismissible, !circleOnly, let onDismiss {
                Button {
                    VipiHaptics.selectionChanged()
                    onDismiss(item.kind)
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(width: 24, height: 24)
                        .background(VipiDesign.subdued, in: Circle())
                        .frame(width: 34, height: minSize)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .padding(.trailing, 4)
                .accessibilityLabel(String(localized: "Not now"))
                .accessibilityIdentifier("reply-notification-defer")
            }
        }
        .background(tint.opacity(0.11), in: Capsule())
        .background(.ultraThinMaterial, in: Capsule())
        .background(VipiDesign.surface.opacity(0.95), in: Capsule())
        .overlay(
            Capsule().strokeBorder(
                badgeColor.opacity(0.60),
                lineWidth: 1.25
            )
        )
        .overlay(alignment: .topTrailing) {
            Image(systemName: item.badge.symbolName)
                .font(.system(size: 9, weight: .heavy))
                .foregroundStyle(.white)
                .frame(width: 18, height: 18)
                .background(badgeColor, in: Circle())
                .overlay(Circle().strokeBorder(VipiDesign.surface, lineWidth: 1.5))
                .offset(x: 3, y: -4)
                .accessibilityHidden(true)
        }
        .shadow(color: badgeColor.opacity(0.22), radius: 9, y: 3)
    }
}
