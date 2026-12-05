package co.fallsoft.vipi.ui

import androidx.compose.ui.graphics.Color

/**
 * Guava & ink semantic palette, bound to design/palette.json. Input SHA256
 * 289c91ee5e04b8d49890c0798265fa965b89b0300e61e237d30b489e64fc61fb.
 */
internal object VipiPalettes {
    val Light =
        VipiPalette(
            canvas = Color(0xFFFFF8EF),
            surface = Color(0xFFFFFDF8),
            incoming = Color(0xFFEBDDD2),
            outgoing = Color(0xFFF4BAAA),
            ink = Color(0xFF352233),
            secondary = Color(0xFF6D5263),
            action = Color(0xFF873852),
            onAction = Color(0xFFFFF4E9),
            read = Color(0xFF883352),
            failed = Color(0xFFA1283A),
            focus = Color(0xFF8C405E),
            outline = Color(0xFF987B81),
            separator = Color(0xFFE3D4C9),
            practiceFill = Color(0xFFF6DB8D),
            practiceInk = Color(0xFF56380C),
            spokenFill = Color(0xFF64334E),
            spokenInk = Color(0xFFFFF1DD),
            subdued = Color(0xFFEEDFD9),
            outgoingInk = Color(0xFF412335),
            outgoingSecondary = Color(0xFF624052),
            outgoingRead = Color(0xFF733046),
            outgoingFailed = Color(0xFF73142D),
            outgoingFocus = Color(0xFF762843),
            avatars =
                listOf(Color(0xFFFAD2AF), Color(0xFFE4D4E6), Color(0xFFD8DCB4), Color(0xFFF3C3C3)),
            avatarInk = Color(0xFF352233),
            incomingOutline = Color(0xFFBCA69C),
            outgoingOutline = Color(0xFFC38779),
            bubbleShadow = Color(0xFF482F38).copy(alpha = .12f),
        )
    val Dark =
        VipiPalette(
            canvas = Color(0xFF221B22),
            surface = Color(0xFF30252C),
            incoming = Color(0xFF382B36),
            outgoing = Color(0xFF754756),
            ink = Color(0xFFF9ECE4),
            secondary = Color(0xFFD2BDBF),
            action = Color(0xFFF3ABAB),
            onAction = Color(0xFF422333),
            read = Color(0xFFF4B6B2),
            failed = Color(0xFFFFB9A9),
            focus = Color(0xFFF5B6B7),
            outline = Color(0xFFBCA5A5),
            separator = Color(0xFF54434C),
            practiceFill = Color(0xFF60502D),
            practiceInk = Color(0xFFFFE5A6),
            spokenFill = Color(0xFFF5BAA0),
            spokenInk = Color(0xFF46232B),
            subdued = Color(0xFF44323C),
            outgoingInk = Color(0xFFFFF0E8),
            outgoingSecondary = Color(0xFFF1D7D8),
            outgoingRead = Color(0xFFFFD6A9),
            outgoingFailed = Color(0xFFFFC8BC),
            outgoingFocus = Color(0xFFFFDAAF),
            avatars =
                listOf(Color(0xFF5C4233), Color(0xFF4F3E52), Color(0xFF434832), Color(0xFF5E3C45)),
            avatarInk = Color(0xFFF9ECE4),
        )
    val IncreasedContrastLight =
        VipiPalette(
            canvas = Color(0xFFFFF8EF),
            surface = Color(0xFFFFFDF8),
            incoming = Color(0xFFEBDDD2),
            outgoing = Color(0xFFF8C9B7),
            ink = Color(0xFF2B1627),
            secondary = Color(0xFF493043),
            action = Color(0xFF552239),
            onAction = Color(0xFFFFF4E9),
            read = Color(0xFF552239),
            failed = Color(0xFF761719),
            focus = Color(0xFF552239),
            outline = Color(0xFF493043),
            separator = Color(0xFFE3D4C9),
            practiceFill = Color(0xFFF6DB8D),
            practiceInk = Color(0xFF56380C),
            spokenFill = Color(0xFF64334E),
            spokenInk = Color(0xFFFFF1DD),
            subdued = Color(0xFFEEDFD9),
            outgoingInk = Color(0xFF34172A),
            outgoingSecondary = Color(0xFF55243C),
            outgoingRead = Color(0xFF552239),
            outgoingFailed = Color(0xFF55151B),
            outgoingFocus = Color(0xFF552239),
            avatars =
                listOf(Color(0xFFFAD2AF), Color(0xFFE4D4E6), Color(0xFFD8DCB4), Color(0xFFF3C3C3)),
            avatarInk = Color(0xFF2B1627),
            incomingOutline = Color(0xFF947A6E),
            outgoingOutline = Color(0xFFA66B60),
            bubbleShadow = Color(0xFF482F38).copy(alpha = .12f),
        )
    val IncreasedContrastDark =
        VipiPalette(
            canvas = Color(0xFF181317),
            surface = Color(0xFF30252C),
            incoming = Color(0xFF382B36),
            outgoing = Color(0xFF48252E),
            ink = Color(0xFFFFF9F1),
            secondary = Color(0xFFEFE0D2),
            action = Color(0xFFF3ABAB),
            onAction = Color(0xFF422333),
            read = Color(0xFFF4B6B2),
            failed = Color(0xFFFFB9A9),
            focus = Color(0xFFF5B6B7),
            outline = Color(0xFFE0CABB),
            separator = Color(0xFF54434C),
            practiceFill = Color(0xFF60502D),
            practiceInk = Color(0xFFFFE5A6),
            spokenFill = Color(0xFFF5BAA0),
            spokenInk = Color(0xFF46232B),
            subdued = Color(0xFF44323C),
            outgoingInk = Color(0xFFFFEDDE),
            outgoingSecondary = Color(0xFFF9E7D7),
            outgoingRead = Color(0xFFFFE4AC),
            outgoingFailed = Color(0xFFFFD9CD),
            outgoingFocus = Color(0xFFFFDAAF),
            avatars =
                listOf(Color(0xFF5C4233), Color(0xFF4F3E52), Color(0xFF434832), Color(0xFF5E3C45)),
            avatarInk = Color(0xFFFFF9F1),
        )
}
