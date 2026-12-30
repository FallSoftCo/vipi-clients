import os
import SwiftUI
import UIKit

enum VipiColorRole: String, CaseIterable, Sendable {
    case canvas
    case surface
    case incoming
    case outgoing
    case ink
    case secondary
    case outgoingInk = "outgoing_ink"
    case outgoingSecondary = "outgoing_secondary"
    case action
    case onAction = "on_action"
    case read
    case outgoingRead = "outgoing_read"
    case failed
    case outgoingFailed = "outgoing_failed"
    case focus
    case outgoingFocus = "outgoing_focus"
    case outline
    case separator
    case practiceFill = "practice_fill"
    case practiceInk = "practice_ink"
    case spokenFill = "spoken_fill"
    case spokenInk = "spoken_ink"
    case subdued
    case incomingEdge = "incoming_edge"
    case outgoingEdge = "outgoing_edge"
    case waveformPlayed = "waveform_played"
    case waveformUnplayed = "waveform_unplayed"
    case outgoingWaveformPlayed = "outgoing_waveform_played"
    case outgoingWaveformUnplayed = "outgoing_waveform_unplayed"
}

/// Opaque and alpha-calibrated sRGB roles resolved dynamically against the active `VipiThemeId`,
/// appearance, and accessibility contrast traits.
enum VipiPalette {
    private static let activeThemeLock = OSAllocatedUnfairLock<VipiThemeId>(initialState: .mambo)

    static var activeThemeId: VipiThemeId {
        activeThemeLock.withLock { $0 }
    }

    static func setActiveTheme(_ themeId: VipiThemeId) {
        activeThemeLock.withLock { $0 = themeId }
    }

    static func uiColor(_ role: VipiColorRole) -> UIColor {
        VipiThemePalettes.uiColor(role, theme: activeThemeId)
    }

    static func uiColor(_ role: VipiColorRole, theme: VipiThemeId) -> UIColor {
        VipiThemePalettes.uiColor(role, theme: theme)
    }

    static func color(_ role: VipiColorRole) -> Color {
        VipiThemePalettes.color(role, theme: activeThemeId)
    }

    static func color(_ role: VipiColorRole, theme: VipiThemeId) -> Color {
        VipiThemePalettes.color(role, theme: theme)
    }

    static func avatar(_ slot: Int) -> Color {
        VipiThemePalettes.avatar(slot, theme: activeThemeId)
    }

    static func avatar(_ slot: Int, theme: VipiThemeId) -> Color {
        VipiThemePalettes.avatar(slot, theme: theme)
    }
}

private struct OutgoingMessageKey: EnvironmentKey { static let defaultValue = false }
extension EnvironmentValues {
    var vipiOutgoingMessage: Bool {
        get { self[OutgoingMessageKey.self] }
        set { self[OutgoingMessageKey.self] = newValue }
    }
}

enum VipiLightBubbleDepth {
    static let strokeWidth: CGFloat = 1
    static let shadowColor = Color(red: 72 / 255.0, green: 47 / 255.0, blue: 56 / 255.0)
    static let shadowOpacity: Double = 0.12
    static let shadowRadius: CGFloat = 2
    static let shadowY: CGFloat = 1
}
