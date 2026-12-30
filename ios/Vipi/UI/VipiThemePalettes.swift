import SwiftUI
import UIKit

/// RGBA hex stop for opaque and translucent semantic palette entries.
struct VipiColorStop: Sendable {
    let hex: UInt32
    let alpha: Double

    init(_ hex: UInt32, alpha: Double = 1.0) {
        self.hex = hex
        self.alpha = alpha
    }

    var uiColor: UIColor {
        UIColor(
            red: CGFloat((hex >> 16) & 255) / 255.0,
            green: CGFloat((hex >> 8) & 255) / 255.0,
            blue: CGFloat(hex & 255) / 255.0,
            alpha: CGFloat(alpha)
        )
    }

    var color: Color {
        Color(uiColor: uiColor)
    }
}

/// Complete light, dark, and increased-contrast color family for a single `VipiThemeId`.
struct VipiThemeFamilySpec: Sendable {
    let roles: [VipiColorRole: [VipiColorStop]]
    let avatarsLight: [UInt32]
    let avatarsDark: [UInt32]
    let lightBubbleShadowHex: UInt32
    let lightBubbleShadowOpacity: Double
    let horizonSkyLight: (top: UInt32, mid: UInt32, horizon: UInt32, sunOrb: UInt32)
    let horizonSkyDark: (top: UInt32, mid: UInt32, horizon: UInt32, sunOrb: UInt32)
}

/// Full-spectrum semantic palettes transforming every surface (`canvas`, `surface`, `incoming`,
/// `outgoing`, `ink`, `secondary`, `action`, `read`, `failed`, `focus`, `outline`, `separator`,
/// `practiceFill`, `spokenFill`, `subdued`, `avatars`, chrome, and voice waveforms) across Light
/// and Dark modes plus Increased Contrast variants.
enum VipiThemePalettes {
    private static func stops(
        _ light: UInt32,
        _ dark: UInt32,
        _ highLight: UInt32,
        _ highDark: UInt32
    ) -> [VipiColorStop] {
        [VipiColorStop(light), VipiColorStop(dark), VipiColorStop(highLight), VipiColorStop(highDark)]
    }

    private static let mamboSpec = VipiThemeFamilySpec(
        roles: [
            .canvas: stops(0xFFF8EF, 0x221B22, 0xFFF8EF, 0x181317),
            .surface: stops(0xFFFDF8, 0x30252C, 0xFFFDF8, 0x30252C),
            .incoming: stops(0xEBDDD2, 0x382B36, 0xEBDDD2, 0x382B36),
            .outgoing: stops(0xF4BAAA, 0x754756, 0xF8C9B7, 0x48252E),
            .ink: stops(0x352233, 0xF9ECE4, 0x2B1627, 0xFFF9F1),
            .secondary: stops(0x6D5263, 0xD2BDBF, 0x493043, 0xEFE0D2),
            .outgoingInk: stops(0x412335, 0xFFF0E8, 0x34172A, 0xFFEDDE),
            .outgoingSecondary: stops(0x624052, 0xF1D7D8, 0x55243C, 0xF9E7D7),
            .action: stops(0x873852, 0xF3ABAB, 0x552239, 0xF3ABAB),
            .onAction: stops(0xFFF4E9, 0x422333, 0xFFF4E9, 0x422333),
            .read: stops(0x883352, 0xF4B6B2, 0x552239, 0xF4B6B2),
            .outgoingRead: stops(0x733046, 0xFFD6A9, 0x552239, 0xFFE4AC),
            .failed: stops(0xA1283A, 0xFFB9A9, 0x761719, 0xFFB9A9),
            .outgoingFailed: stops(0x73142D, 0xFFC8BC, 0x55151B, 0xFFD9CD),
            .focus: stops(0x8C405E, 0xF5B6B7, 0x552239, 0xF5B6B7),
            .outgoingFocus: stops(0x762843, 0xFFDAAF, 0x552239, 0xFFDAAF),
            .outline: stops(0x987B81, 0xBCA5A5, 0x493043, 0xE0CABB),
            .separator: stops(0xE3D4C9, 0x54434C, 0xE3D4C9, 0x54434C),
            .practiceFill: stops(0xF6DB8D, 0x60502D, 0xF6DB8D, 0x60502D),
            .practiceInk: stops(0x56380C, 0xFFE5A6, 0x56380C, 0xFFE5A6),
            .spokenFill: stops(0x64334E, 0xF5BAA0, 0x64334E, 0xF5BAA0),
            .spokenInk: stops(0xFFF1DD, 0x46232B, 0xFFF1DD, 0x46232B),
            .subdued: stops(0xEEDFD9, 0x44323C, 0xEEDFD9, 0x44323C),
            .incomingEdge: stops(0xBCA69C, 0x54434C, 0x947A6E, 0x54434C),
            .outgoingEdge: stops(0xC38779, 0x54434C, 0xA66B60, 0x54434C),
            .waveformPlayed: stops(0x873852, 0xF3ABAB, 0x552239, 0xF3ABAB),
            .waveformUnplayed: [
                VipiColorStop(0x352233, alpha: 0.24), VipiColorStop(0xF9ECE4, alpha: 0.24),
                VipiColorStop(0x2B1627, alpha: 0.28), VipiColorStop(0xFFF9F1, alpha: 0.28)
            ],
            .outgoingWaveformPlayed: stops(0x762843, 0xFFDAAF, 0x552239, 0xFFDAAF),
            .outgoingWaveformUnplayed: [
                VipiColorStop(0x412335, alpha: 0.24), VipiColorStop(0xFFF0E8, alpha: 0.24),
                VipiColorStop(0x34172A, alpha: 0.28), VipiColorStop(0xFFEDDE, alpha: 0.28)
            ]
        ],
        avatarsLight: [0xFAD2AF, 0xE4D4E6, 0xD8DCB4, 0xF3C3C3],
        avatarsDark: [0x5C4233, 0x4F3E52, 0x434832, 0x5E3C45],
        lightBubbleShadowHex: 0x482F38,
        lightBubbleShadowOpacity: 0.12,
        horizonSkyLight: (0xF5C6B8, 0xF9DFD1, 0xFAF7F2, 0xD95B5B),
        horizonSkyDark: (0x2D2638, 0x4A333B, 0x231F24, 0xE59882)
    )

    private static let studioLinenSpec = VipiThemeFamilySpec(
        roles: [
            .canvas: stops(0xF8F3EA, 0x1E1B18, 0xF8F3EA, 0x141210),
            .surface: stops(0xFFFCF6, 0x2A2622, 0xFFFCF6, 0x2A2622),
            .incoming: stops(0xECE4D6, 0x342F2A, 0xECE4D6, 0x342F2A),
            .outgoing: stops(0xDCE4D9, 0x3A493E, 0xDCE4D9, 0x2D3C31),
            .ink: stops(0x2B2520, 0xF4EFE7, 0x1F1915, 0xFFFBF4),
            .secondary: stops(0x5B5249, 0xC7BEB3, 0x423A32, 0xE2DACF),
            .outgoingInk: stops(0x202921, 0xF1F6F0, 0x161F17, 0xF7FBF6),
            .outgoingSecondary: stops(0x475548, 0xD3DFD2, 0x2E3C30, 0xE3EEE2),
            .action: stops(0x445747, 0xB6CEB9, 0x2C3E2F, 0xB6CEB9),
            .onAction: stops(0xFBF8F2, 0x1C251E, 0xFBF8F2, 0x1C251E),
            .read: stops(0x3E5C45, 0xBED8BF, 0x2C3E2F, 0xBED8BF),
            .outgoingRead: stops(0x2F5036, 0xE0EEDB, 0x213825, 0xE0EEDB),
            .failed: stops(0x9C2D2B, 0xFFB5A6, 0x781918, 0xFFB5A6),
            .outgoingFailed: stops(0x7D1D1E, 0xFFC5B7, 0x7D1D1E, 0xFFC5B7),
            .focus: stops(0x3F5943, 0xBBD3BC, 0x2C3E2F, 0xBBD3BC),
            .outgoingFocus: stops(0x364C39, 0xCBE0C8, 0x213825, 0xCBE0C8),
            .outline: stops(0x8C8174, 0xAEA497, 0x423A32, 0xD8D0C4),
            .separator: stops(0xDCD2C2, 0x4A433B, 0xDCD2C2, 0x4A433B),
            .practiceFill: stops(0xEFE0B7, 0x56492D, 0xEFE0B7, 0x56492D),
            .practiceInk: stops(0x4A3812, 0xF7E4B6, 0x4A3812, 0xF7E4B6),
            .spokenFill: stops(0x3B4D3E, 0xC4D4BC, 0x3B4D3E, 0xC4D4BC),
            .spokenInk: stops(0xF8F5EE, 0x1F291E, 0xF8F5EE, 0x1F291E),
            .subdued: stops(0xE7DFD0, 0x3D3731, 0xE7DFD0, 0x3D3731),
            .incomingEdge: stops(0xC2B5A0, 0x4E473F, 0x8C7E69, 0x4E473F),
            .outgoingEdge: stops(0xA7B7A2, 0x55685A, 0x758970, 0x55685A),
            .waveformPlayed: stops(0x445747, 0xB6CEB9, 0x2C3E2F, 0xC9DFCB),
            .waveformUnplayed: [
                VipiColorStop(0x2B2520, alpha: 0.24), VipiColorStop(0xF4EFE7, alpha: 0.24),
                VipiColorStop(0x1F1915, alpha: 0.28), VipiColorStop(0xFFFBF4, alpha: 0.28)
            ],
            .outgoingWaveformPlayed: stops(0x364C39, 0xCBE0C8, 0x213825, 0xDCF0D9),
            .outgoingWaveformUnplayed: [
                VipiColorStop(0x202921, alpha: 0.24), VipiColorStop(0xF1F6F0, alpha: 0.24),
                VipiColorStop(0x161F17, alpha: 0.28), VipiColorStop(0xF7FBF6, alpha: 0.28)
            ]
        ],
        avatarsLight: [0xE8DAC4, 0xD8DFD2, 0xE5D8D0, 0xDADCE0],
        avatarsDark: [0x4B4237, 0x3B483D, 0x4E403A, 0x42454B],
        lightBubbleShadowHex: 0x3A3229,
        lightBubbleShadowOpacity: 0.11,
        horizonSkyLight: (0xE7DEC9, 0xF2ECE0, 0xF8F3EA, 0xC4A874),
        horizonSkyDark: (0x26231F, 0x35312A, 0x1E1B18, 0xB6CEB9)
    )

    private static let terracottaSpec = VipiThemeFamilySpec(
        roles: [
            .canvas: stops(0xFBF2EA, 0x211815, 0xFBF2EA, 0x17100E),
            .surface: stops(0xFFF9F3, 0x2F221D, 0xFFF9F3, 0x2F221D),
            .incoming: stops(0xEEDFD3, 0x3A2B24, 0xEEDFD3, 0x3A2B24),
            .outgoing: stops(0xF0C3AA, 0x6E3E2E, 0xF0C3AA, 0x562E20),
            .ink: stops(0x332018, 0xFBF0E7, 0x26150E, 0xFFF8F2),
            .secondary: stops(0x634639, 0xD8BFB1, 0x4B3025, 0xF0DCD0),
            .outgoingInk: stops(0x381E14, 0xFFF2E8, 0x2A140B, 0xFFF6F0),
            .outgoingSecondary: stops(0x5A372A, 0xF4D7C8, 0x4D2A1E, 0xFBE6DA),
            .action: stops(0x9A3F22, 0xF2A98A, 0x742A12, 0xF2A98A),
            .onAction: stops(0xFFF6EE, 0x341810, 0xFFF6EE, 0x341810),
            .read: stops(0x943C1E, 0xF4B697, 0x742A12, 0xF4B697),
            .outgoingRead: stops(0x7A2D15, 0xFFDFB5, 0x63210D, 0xFFDFB5),
            .failed: stops(0x9E2623, 0xFFB4A3, 0x781512, 0xFFB4A3),
            .outgoingFailed: stops(0x7A1816, 0xFFC5B7, 0x7A1816, 0xFFC5B7),
            .focus: stops(0x9A3F22, 0xF2A98A, 0x742A12, 0xF2A98A),
            .outgoingFocus: stops(0x7F2D14, 0xFFD0B0, 0x63210D, 0xFFD0B0),
            .outline: stops(0x9E7B6A, 0xC29E8C, 0x4B3025, 0xE3C9BA),
            .separator: stops(0xE3CEBF, 0x543F35, 0xE3CEBF, 0x543F35),
            .practiceFill: stops(0xF5D99F, 0x5C4426, 0xF5D99F, 0x5C4426),
            .practiceInk: stops(0x4F310C, 0xFFE0AA, 0x4F310C, 0xFFE0AA),
            .spokenFill: stops(0x7B301B, 0xF4B292, 0x7B301B, 0xF4B292),
            .spokenInk: stops(0xFFF4E8, 0x3B1A10, 0xFFF4E8, 0x3B1A10),
            .subdued: stops(0xF1E2D5, 0x46342C, 0xF1E2D5, 0x46342C),
            .incomingEdge: stops(0xC9B09D, 0x584339, 0x9B7D67, 0x584339),
            .outgoingEdge: stops(0xC48E72, 0x8C5542, 0xA0664B, 0x8C5542),
            .waveformPlayed: stops(0x9A3F22, 0xF2A98A, 0x742A12, 0xF8BE9F),
            .waveformUnplayed: [
                VipiColorStop(0x332018, alpha: 0.24), VipiColorStop(0xFBF0E7, alpha: 0.24),
                VipiColorStop(0x26150E, alpha: 0.28), VipiColorStop(0xFFF8F2, alpha: 0.28)
            ],
            .outgoingWaveformPlayed: stops(0x7F2D14, 0xFFD0B0, 0x63210D, 0xFFDCBF),
            .outgoingWaveformUnplayed: [
                VipiColorStop(0x381E14, alpha: 0.24), VipiColorStop(0xFFF2E8, alpha: 0.24),
                VipiColorStop(0x2A140B, alpha: 0.28), VipiColorStop(0xFFF6F0, alpha: 0.28)
            ]
        ],
        avatarsLight: [0xF6CFB0, 0xEBD2CA, 0xE5D4B8, 0xDFCEBF],
        avatarsDark: [0x5E3F30, 0x523834, 0x58432C, 0x4B3B34],
        lightBubbleShadowHex: 0x59311F,
        lightBubbleShadowOpacity: 0.12,
        horizonSkyLight: (0xF9DEC9, 0xFCECE0, 0xFBF2EA, 0xEF9364),
        horizonSkyDark: (0x231E29, 0x3B2B2D, 0x1E1916, 0xF2B880)
    )

    private static let botanicalMatchaSpec = VipiThemeFamilySpec(
        roles: [
            .canvas: stops(0xF3F6EE, 0x161E16, 0xF3F6EE, 0x0E140E),
            .surface: stops(0xFAFDF7, 0x212C21, 0xFAFDF7, 0x212C21),
            .incoming: stops(0xE1E8D8, 0x2A3729, 0xE1E8D8, 0x2A3729),
            .outgoing: stops(0xC6D8BC, 0x3B5439, 0xC6D8BC, 0x2A4128),
            .ink: stops(0x1F2B1D, 0xEEF4EA, 0x141E12, 0xF7FCF4),
            .secondary: stops(0x465842, 0xBCCAB7, 0x31422E, 0xD8E6D4),
            .outgoingInk: stops(0x1C291A, 0xF0F7EC, 0x121C10, 0xF5FBF2),
            .outgoingSecondary: stops(0x3B4F37, 0xD2E4CC, 0x263823, 0xE0F0DC),
            .action: stops(0x2E572D, 0xA7D19E, 0x1C3F1B, 0xA7D19E),
            .onAction: stops(0xF5FAF2, 0x152414, 0xF5FAF2, 0x152414),
            .read: stops(0x285B32, 0xB3DAA8, 0x1C3F1B, 0xB3DAA8),
            .outgoingRead: stops(0x204D23, 0xDDF2D3, 0x153817, 0xDDF2D3),
            .failed: stops(0x992929, 0xFFB5A6, 0x761616, 0xFFB5A6),
            .outgoingFailed: stops(0x7C1B1C, 0xFFC8BA, 0x7C1B1C, 0xFFC8BA),
            .focus: stops(0x2E572D, 0xA7D19E, 0x1C3F1B, 0xA7D19E),
            .outgoingFocus: stops(0x244B23, 0xC8E6B8, 0x153817, 0xC8E6B8),
            .outline: stops(0x7B8E76, 0x96AA92, 0x31422E, 0xC4D6BF),
            .separator: stops(0xCFDBC5, 0x3C4C3A, 0xCFDBC5, 0x3C4C3A),
            .practiceFill: stops(0xF0E19D, 0x4F4B26, 0xF0E19D, 0x4F4B26),
            .practiceInk: stops(0x483B0B, 0xF5E59E, 0x483B0B, 0xF5E59E),
            .spokenFill: stops(0x2E532D, 0xB7D9AD, 0x2E532D, 0xB7D9AD),
            .spokenInk: stops(0xF2F8EE, 0x162814, 0xF2F8EE, 0x162814),
            .subdued: stops(0xDCE4D2, 0x303E2E, 0xDCE4D2, 0x303E2E),
            .incomingEdge: stops(0xB3C0A5, 0x41543F, 0x819272, 0x41543F),
            .outgoingEdge: stops(0x90AA83, 0x567653, 0x627E56, 0x567653),
            .waveformPlayed: stops(0x2E572D, 0xA7D19E, 0x1C3F1B, 0xBAE0B2),
            .waveformUnplayed: [
                VipiColorStop(0x1F2B1D, alpha: 0.24), VipiColorStop(0xEEF4EA, alpha: 0.24),
                VipiColorStop(0x141E12, alpha: 0.28), VipiColorStop(0xF7FCF4, alpha: 0.28)
            ],
            .outgoingWaveformPlayed: stops(0x244B23, 0xC8E6B8, 0x153817, 0xD6F0C8),
            .outgoingWaveformUnplayed: [
                VipiColorStop(0x1C291A, alpha: 0.24), VipiColorStop(0xF0F7EC, alpha: 0.24),
                VipiColorStop(0x121C10, alpha: 0.28), VipiColorStop(0xF5FBF2, alpha: 0.28)
            ]
        ],
        avatarsLight: [0xCFE0C4, 0xDCE2C8, 0xC6DCD4, 0xE2D9C4],
        avatarsDark: [0x384C35, 0x444A32, 0x2F4A42, 0x4B4433],
        lightBubbleShadowHex: 0x243822,
        lightBubbleShadowOpacity: 0.11,
        horizonSkyLight: (0xD4E4C8, 0xE6EEDC, 0xF3F6EE, 0x83A87A),
        horizonSkyDark: (0x1D281D, 0x2A3A29, 0x161E16, 0xA7D19E)
    )

    private static let starlightSpec = VipiThemeFamilySpec(
        roles: [
            .canvas: stops(0xF2F3FA, 0x141726, 0xF2F3FA, 0x0C0E1B),
            .surface: stops(0xFAF9FF, 0x1E2338, 0xFAF9FF, 0x1E2338),
            .incoming: stops(0xE1E3F0, 0x272D46, 0xE1E3F0, 0x272D46),
            .outgoing: stops(0xCFD3EE, 0x3A4370, 0xCFD3EE, 0x2A325A),
            .ink: stops(0x1F2238, 0xEFF1FC, 0x14162A, 0xF8F9FF),
            .secondary: stops(0x484C6B, 0xBEC4E0, 0x323654, 0xDCE0F5),
            .outgoingInk: stops(0x1C1F38, 0xF2F4FF, 0x12142B, 0xF7F8FF),
            .outgoingSecondary: stops(0x3D4168, 0xD4D9F2, 0x292D50, 0xE4E8FA),
            .action: stops(0x3A4485, 0xB3C0FA, 0x252D66, 0xB3C0FA),
            .onAction: stops(0xF7F8FF, 0x151B3A, 0xF7F8FF, 0x151B3A),
            .read: stops(0x354082, 0xBCC9FD, 0x252D66, 0xBCC9FD),
            .outgoingRead: stops(0x27306D, 0xE4E8FF, 0x1B2358, 0xE4E8FF),
            .failed: stops(0x9B2635, 0xFFB3B0, 0x761420, 0xFFB3B0),
            .outgoingFailed: stops(0x7D1927, 0xFFC5C0, 0x7D1927, 0xFFC5C0),
            .focus: stops(0x3A4485, 0xB3C0FA, 0x252D66, 0xB3C0FA),
            .outgoingFocus: stops(0x2A3370, 0xDDE3FF, 0x1B2358, 0xDDE3FF),
            .outline: stops(0x7D82A3, 0x939BC4, 0x323654, 0xC4CAE8),
            .separator: stops(0xCECEE3, 0x3A4263, 0xCECEE3, 0x3A4263),
            .practiceFill: stops(0xF2DFAA, 0x4F4A2C, 0xF2DFAA, 0x4F4A2C),
            .practiceInk: stops(0x4D3A0D, 0xF9E8AE, 0x4D3A0D, 0xF9E8AE),
            .spokenFill: stops(0x32396E, 0xBCC6F7, 0x32396E, 0xBCC6F7),
            .spokenInk: stops(0xF2F4FF, 0x181F44, 0xF2F4FF, 0x181F44),
            .subdued: stops(0xDBDEEE, 0x2D3452, 0xDBDEEE, 0x2D3452),
            .incomingEdge: stops(0xB5B9D1, 0x3F476B, 0x8388A8, 0x3F476B),
            .outgoingEdge: stops(0x969EC9, 0x5A659C, 0x6972A2, 0x5A659C),
            .waveformPlayed: stops(0x3A4485, 0xB3C0FA, 0x252D66, 0xC8D2FF),
            .waveformUnplayed: [
                VipiColorStop(0x1F2238, alpha: 0.24), VipiColorStop(0xEFF1FC, alpha: 0.24),
                VipiColorStop(0x14162A, alpha: 0.28), VipiColorStop(0xF8F9FF, alpha: 0.28)
            ],
            .outgoingWaveformPlayed: stops(0x2A3370, 0xDDE3FF, 0x1B2358, 0xEAEFFF),
            .outgoingWaveformUnplayed: [
                VipiColorStop(0x1C1F38, alpha: 0.24), VipiColorStop(0xF2F4FF, alpha: 0.24),
                VipiColorStop(0x12142B, alpha: 0.28), VipiColorStop(0xF7F8FF, alpha: 0.28)
            ]
        ],
        avatarsLight: [0xD2D6EE, 0xE0D5EE, 0xCCDCEC, 0xE6D5E2],
        avatarsDark: [0x363D63, 0x463B63, 0x2F455C, 0x523C54],
        lightBubbleShadowHex: 0x1F2448,
        lightBubbleShadowOpacity: 0.12,
        horizonSkyLight: (0xDCE0F5, 0xECEEF9, 0xF2F3FA, 0x6F7CC2),
        horizonSkyDark: (0x141726, 0x23294B, 0x141726, 0xE5D9A8)
    )

    private static let coastalSpec = VipiThemeFamilySpec(
        roles: [
            .canvas: stops(0xF0F6F6, 0x132022, 0xF0F6F6, 0x0C1618),
            .surface: stops(0xF8FCFC, 0x1D2E31, 0xF8FCFC, 0x1D2E31),
            .incoming: stops(0xDCE9EA, 0x25393D, 0xDCE9EA, 0x25393D),
            .outgoing: stops(0xBCE0E2, 0x2B5259, 0xBCE0E2, 0x1F3E44),
            .ink: stops(0x162B2E, 0xEAF5F5, 0x0E1F22, 0xF4FCFC),
            .secondary: stops(0x3A555A, 0xB4CED1, 0x264044, 0xD2E6E8),
            .outgoingInk: stops(0x13292C, 0xECF8F8, 0x0D1E20, 0xF2FBFB),
            .outgoingSecondary: stops(0x2E4E52, 0xCBE4E6, 0x1F383B, 0xDBF0F1),
            .action: stops(0x1B5C64, 0x8ED2D8, 0x0F4248, 0x8ED2D8),
            .onAction: stops(0xF1FAFA, 0x10282C, 0xF1FAFA, 0x10282C),
            .read: stops(0x175E68, 0x9AD9DF, 0x0F4248, 0x9AD9DF),
            .outgoingRead: stops(0x0E4B53, 0xD9F3F5, 0x09363C, 0xD9F3F5),
            .failed: stops(0x9C272D, 0xFFB5AC, 0x76141A, 0xFFB5AC),
            .outgoingFailed: stops(0x7B1920, 0xFFC7C0, 0x7B1920, 0xFFC7C0),
            .focus: stops(0x1B5C64, 0x8ED2D8, 0x0F4248, 0x8ED2D8),
            .outgoingFocus: stops(0x114A52, 0xBCEEF2, 0x09363C, 0xBCEEF2),
            .outline: stops(0x729194, 0x8AAEB2, 0x264044, 0xBCD5D8),
            .separator: stops(0xC4D8DA, 0x355054, 0xC4D8DA, 0x355054),
            .practiceFill: stops(0xF4DFAC, 0x4E482A, 0xF4DFAC, 0x4E482A),
            .practiceInk: stops(0x4D390D, 0xF7E5AE, 0x4D390D, 0xF7E5AE),
            .spokenFill: stops(0x1A4F57, 0x9DD5DA, 0x1A4F57, 0x9DD5DA),
            .spokenInk: stops(0xEEFAFA, 0x112D32, 0xEEFAFA, 0x112D32),
            .subdued: stops(0xD4E3E4, 0x2B4246, 0xD4E3E4, 0x2B4246),
            .incomingEdge: stops(0xA6C0C2, 0x3A565B, 0x749295, 0x3A565B),
            .outgoingEdge: stops(0x7FB3B7, 0x487880, 0x53868A, 0x487880),
            .waveformPlayed: stops(0x1B5C64, 0x8ED2D8, 0x0F4248, 0xA6E2E7),
            .waveformUnplayed: [
                VipiColorStop(0x162B2E, alpha: 0.24), VipiColorStop(0xEAF5F5, alpha: 0.24),
                VipiColorStop(0x0E1F22, alpha: 0.28), VipiColorStop(0xF4FCFC, alpha: 0.28)
            ],
            .outgoingWaveformPlayed: stops(0x114A52, 0xBCEEF2, 0x09363C, 0xCEF5F8),
            .outgoingWaveformUnplayed: [
                VipiColorStop(0x13292C, alpha: 0.24), VipiColorStop(0xECF8F8, alpha: 0.24),
                VipiColorStop(0x0D1E20, alpha: 0.28), VipiColorStop(0xF2FBFB, alpha: 0.28)
            ]
        ],
        avatarsLight: [0xC4DFE0, 0xD0DCE8, 0xDAE6D8, 0xE4DDD2],
        avatarsDark: [0x2C4D52, 0x354558, 0x384E43, 0x4B473C],
        lightBubbleShadowHex: 0x17363A,
        lightBubbleShadowOpacity: 0.11,
        horizonSkyLight: (0xD2EAEA, 0xE6F2F2, 0xF0F6F6, 0x53949B),
        horizonSkyDark: (0x142225, 0x213E44, 0x132022, 0x8ED2D8)
    )

    static let specs: [VipiThemeId: VipiThemeFamilySpec] = [
        .mambo: mamboSpec,
        .studioLinen: studioLinenSpec,
        .terracotta: terracottaSpec,
        .botanicalMatcha: botanicalMatchaSpec,
        .starlight: starlightSpec,
        .coastal: coastalSpec
    ]

    private static let cachedUIColors: [VipiThemeId: [VipiColorRole: UIColor]] = {
        var table: [VipiThemeId: [VipiColorRole: UIColor]] = [:]
        for (themeId, spec) in specs {
            var roleMap: [VipiColorRole: UIColor] = [:]
            for role in VipiColorRole.allCases {
                let values = spec.roles[role] ?? mamboSpec.roles[role]!
                roleMap[role] = UIColor { traits in
                    let dark = traits.userInterfaceStyle == .dark
                    let high = traits.accessibilityContrast == .high
                    return values[(high ? 2 : 0) + (dark ? 1 : 0)].uiColor
                }
            }
            table[themeId] = roleMap
        }
        return table
    }()

    static func spec(for themeId: VipiThemeId) -> VipiThemeFamilySpec {
        specs[themeId] ?? mamboSpec
    }

    static func uiColor(_ role: VipiColorRole, theme themeId: VipiThemeId) -> UIColor {
        cachedUIColors[themeId]?[role] ?? cachedUIColors[.mambo]![role]!
    }

    static func color(_ role: VipiColorRole, theme themeId: VipiThemeId) -> Color {
        Color(uiColor: uiColor(role, theme: themeId))
    }

    static func resolvedStop(
        _ role: VipiColorRole,
        theme themeId: VipiThemeId,
        dark: Bool,
        increasedContrast: Bool = false
    ) -> VipiColorStop {
        let values = spec(for: themeId).roles[role] ?? mamboSpec.roles[role]!
        return values[(increasedContrast ? 2 : 0) + (dark ? 1 : 0)]
    }

    static func avatar(_ slot: Int, theme themeId: VipiThemeId) -> Color {
        precondition((0..<4).contains(slot))
        let family = spec(for: themeId)
        return Color(
            uiColor: UIColor { traits in
                let hex = (traits.userInterfaceStyle == .dark ? family.avatarsDark : family.avatarsLight)[slot]
                return VipiColorStop(hex).uiColor
            })
    }

    static func bubbleShadow(theme themeId: VipiThemeId) -> (color: Color, opacity: Double) {
        let family = spec(for: themeId)
        return (VipiColorStop(family.lightBubbleShadowHex).color, family.lightBubbleShadowOpacity)
    }
}
