package co.fallsoft.vipi.ui

import androidx.compose.ui.graphics.Color

/**
 * Full-spectrum semantic palettes transforming EVERY surface (`canvas`, `surface`, `incoming`,
 * `outgoing`, `ink`, `secondary`, `action`, `read`, `failed`, `focus`, `outline`, `separator`,
 * `practiceFill`, `spokenFill`, `subdued`, `avatars`, chrome, AND voice waveforms) across BOTH
 * Light and Dark modes (plus Increased Contrast variants).
 *
 * [VipiThemeId.MAMBO] directly delegates to [VipiPalettes] so default branding stays exact.
 */
internal object VipiThemePalettes {
    private data class PaletteFamily(
        val light: VipiPalette,
        val dark: VipiPalette,
        val increasedLight: VipiPalette,
        val increasedDark: VipiPalette,
    )

    private val families: Map<VipiThemeId, PaletteFamily> by lazy {
        mapOf(
            VipiThemeId.MAMBO to
                PaletteFamily(
                    VipiPalettes.Light,
                    VipiPalettes.Dark,
                    VipiPalettes.IncreasedContrastLight,
                    VipiPalettes.IncreasedContrastDark,
                ),
            VipiThemeId.STUDIO_LINEN to
                PaletteFamily(
                    StudioLinenLight,
                    StudioLinenDark,
                    StudioLinenIncreasedLight,
                    StudioLinenIncreasedDark,
                ),
            VipiThemeId.TERRACOTTA to
                PaletteFamily(
                    TerracottaLight,
                    TerracottaDark,
                    TerracottaIncreasedLight,
                    TerracottaIncreasedDark,
                ),
            VipiThemeId.BOTANICAL_MATCHA to
                PaletteFamily(
                    BotanicalLight,
                    BotanicalDark,
                    BotanicalIncreasedLight,
                    BotanicalIncreasedDark,
                ),
            VipiThemeId.STARLIGHT to
                PaletteFamily(
                    StarlightLight,
                    StarlightDark,
                    StarlightIncreasedLight,
                    StarlightIncreasedDark,
                ),
            VipiThemeId.COASTAL to
                PaletteFamily(
                    CoastalLight,
                    CoastalDark,
                    CoastalIncreasedLight,
                    CoastalIncreasedDark,
                ),
        )
    }

    fun resolve(
        themeId: VipiThemeId,
        dark: Boolean,
        increasedContrast: Boolean = false,
    ): VipiPalette {
        val family = families.getValue(themeId)
        return when {
            dark && increasedContrast -> family.increasedDark
            dark -> family.dark
            increasedContrast -> family.increasedLight
            else -> family.light
        }
    }

    // --- Studio Linen (editorial stationery paper + sage-walnut accents) ---
    private val StudioLinenLight =
        VipiPalette(
            canvas = Color(0xFFF8F3EA),
            surface = Color(0xFFFFFCF6),
            incoming = Color(0xFFECE4D6),
            outgoing = Color(0xFFDCE4D9),
            ink = Color(0xFF2B2520),
            secondary = Color(0xFF5B5249),
            action = Color(0xFF445747),
            onAction = Color(0xFFFBF8F2),
            read = Color(0xFF3E5C45),
            failed = Color(0xFF9C2D2B),
            focus = Color(0xFF3F5943),
            outline = Color(0xFF8C8174),
            separator = Color(0xFFDCD2C2),
            practiceFill = Color(0xFFEFE0B7),
            practiceInk = Color(0xFF4A3812),
            spokenFill = Color(0xFF3B4D3E),
            spokenInk = Color(0xFFF8F5EE),
            subdued = Color(0xFFE7DFD0),
            outgoingInk = Color(0xFF202921),
            outgoingSecondary = Color(0xFF475548),
            outgoingRead = Color(0xFF2F5036),
            outgoingFailed = Color(0xFF7D1D1E),
            outgoingFocus = Color(0xFF364C39),
            avatars =
                listOf(Color(0xFFE8DAC4), Color(0xFFD8DFD2), Color(0xFFE5D8D0), Color(0xFFDADCE0)),
            avatarInk = Color(0xFF2B2520),
            incomingOutline = Color(0xFFC2B5A0),
            outgoingOutline = Color(0xFFA7B7A2),
            bubbleShadow = Color(0xFF3A3229).copy(alpha = 0.11f),
            waveformPlayed = Color(0xFF445747),
            waveformUnplayed = Color(0xFF2B2520).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFF364C39),
            outgoingWaveformUnplayed = Color(0xFF202921).copy(alpha = 0.24f),
        )

    private val StudioLinenIncreasedLight =
        StudioLinenLight.copy(
            ink = Color(0xFF1F1915),
            secondary = Color(0xFF423A32),
            action = Color(0xFF2C3E2F),
            read = Color(0xFF2C3E2F),
            failed = Color(0xFF781918),
            focus = Color(0xFF2C3E2F),
            outline = Color(0xFF423A32),
            outgoingInk = Color(0xFF161F17),
            outgoingSecondary = Color(0xFF2E3C30),
            outgoingRead = Color(0xFF213825),
            outgoingFocus = Color(0xFF213825),
            incomingOutline = Color(0xFF8C7E69),
            outgoingOutline = Color(0xFF758970),
            avatarInk = Color(0xFF1F1915),
            waveformPlayed = Color(0xFF2C3E2F),
            outgoingWaveformPlayed = Color(0xFF213825),
        )

    private val StudioLinenDark =
        VipiPalette(
            canvas = Color(0xFF1E1B18),
            surface = Color(0xFF2A2622),
            incoming = Color(0xFF342F2A),
            outgoing = Color(0xFF3A493E),
            ink = Color(0xFFF4EFE7),
            secondary = Color(0xFFC7BEB3),
            action = Color(0xFFB6CEB9),
            onAction = Color(0xFF1C251E),
            read = Color(0xFFBED8BF),
            failed = Color(0xFFFFB5A6),
            focus = Color(0xFFBBD3BC),
            outline = Color(0xFFAEA497),
            separator = Color(0xFF4A433B),
            practiceFill = Color(0xFF56492D),
            practiceInk = Color(0xFFF7E4B6),
            spokenFill = Color(0xFFC4D4BC),
            spokenInk = Color(0xFF1F291E),
            subdued = Color(0xFF3D3731),
            outgoingInk = Color(0xFFF1F6F0),
            outgoingSecondary = Color(0xFFD3DFD2),
            outgoingRead = Color(0xFFE0EEDB),
            outgoingFailed = Color(0xFFFFC5B7),
            outgoingFocus = Color(0xFFCBE0C8),
            avatars =
                listOf(Color(0xFF4B4237), Color(0xFF3B483D), Color(0xFF4E403A), Color(0xFF42454B)),
            avatarInk = Color(0xFFF4EFE7),
            incomingOutline = Color(0xFF4E473F),
            outgoingOutline = Color(0xFF55685A),
            waveformPlayed = Color(0xFFB6CEB9),
            waveformUnplayed = Color(0xFFF4EFE7).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFFCBE0C8),
            outgoingWaveformUnplayed = Color(0xFFF1F6F0).copy(alpha = 0.24f),
        )

    private val StudioLinenIncreasedDark =
        StudioLinenDark.copy(
            canvas = Color(0xFF141210),
            ink = Color(0xFFFFFBF4),
            secondary = Color(0xFFE2DACF),
            outline = Color(0xFFD8D0C4),
            outgoing = Color(0xFF2D3C31),
            outgoingInk = Color(0xFFF7FBF6),
            outgoingSecondary = Color(0xFFE3EEE2),
            waveformPlayed = Color(0xFFC9DFCB),
            outgoingWaveformPlayed = Color(0xFFDCF0D9),
        )

    // --- Terracotta Sunset (desert clay arches + roasted espresso dark) ---
    private val TerracottaLight =
        VipiPalette(
            canvas = Color(0xFFFBF2EA),
            surface = Color(0xFFFFF9F3),
            incoming = Color(0xFFEEDFD3),
            outgoing = Color(0xFFF0C3AA),
            ink = Color(0xFF332018),
            secondary = Color(0xFF634639),
            action = Color(0xFF9A3F22),
            onAction = Color(0xFFFFF6EE),
            read = Color(0xFF943C1E),
            failed = Color(0xFF9E2623),
            focus = Color(0xFF9A3F22),
            outline = Color(0xFF9E7B6A),
            separator = Color(0xFFE3CEBF),
            practiceFill = Color(0xFFF5D99F),
            practiceInk = Color(0xFF4F310C),
            spokenFill = Color(0xFF7B301B),
            spokenInk = Color(0xFFFFF4E8),
            subdued = Color(0xFFF1E2D5),
            outgoingInk = Color(0xFF381E14),
            outgoingSecondary = Color(0xFF5A372A),
            outgoingRead = Color(0xFF7A2D15),
            outgoingFailed = Color(0xFF7A1816),
            outgoingFocus = Color(0xFF7F2D14),
            avatars =
                listOf(Color(0xFFF6CFB0), Color(0xFFEBD2CA), Color(0xFFE5D4B8), Color(0xFFDFCEBF)),
            avatarInk = Color(0xFF332018),
            incomingOutline = Color(0xFFC9B09D),
            outgoingOutline = Color(0xFFC48E72),
            bubbleShadow = Color(0xFF59311F).copy(alpha = 0.12f),
            waveformPlayed = Color(0xFF9A3F22),
            waveformUnplayed = Color(0xFF332018).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFF7F2D14),
            outgoingWaveformUnplayed = Color(0xFF381E14).copy(alpha = 0.24f),
        )

    private val TerracottaIncreasedLight =
        TerracottaLight.copy(
            ink = Color(0xFF26150E),
            secondary = Color(0xFF4B3025),
            action = Color(0xFF742A12),
            read = Color(0xFF742A12),
            failed = Color(0xFF781512),
            focus = Color(0xFF742A12),
            outline = Color(0xFF4B3025),
            outgoingInk = Color(0xFF2A140B),
            outgoingSecondary = Color(0xFF4D2A1E),
            outgoingRead = Color(0xFF63210D),
            outgoingFocus = Color(0xFF63210D),
            incomingOutline = Color(0xFF9B7D67),
            outgoingOutline = Color(0xFFA0664B),
            avatarInk = Color(0xFF26150E),
            waveformPlayed = Color(0xFF742A12),
            outgoingWaveformPlayed = Color(0xFF63210D),
        )

    private val TerracottaDark =
        VipiPalette(
            canvas = Color(0xFF211815),
            surface = Color(0xFF2F221D),
            incoming = Color(0xFF3A2B24),
            outgoing = Color(0xFF6E3E2E),
            ink = Color(0xFFFBF0E7),
            secondary = Color(0xFFD8BFB1),
            action = Color(0xFFF2A98A),
            onAction = Color(0xFF341810),
            read = Color(0xFFF4B697),
            failed = Color(0xFFFFB4A3),
            focus = Color(0xFFF2A98A),
            outline = Color(0xFFC29E8C),
            separator = Color(0xFF543F35),
            practiceFill = Color(0xFF5C4426),
            practiceInk = Color(0xFFFFE0AA),
            spokenFill = Color(0xFFF4B292),
            spokenInk = Color(0xFF3B1A10),
            subdued = Color(0xFF46342C),
            outgoingInk = Color(0xFFFFF2E8),
            outgoingSecondary = Color(0xFFF4D7C8),
            outgoingRead = Color(0xFFFFDFB5),
            outgoingFailed = Color(0xFFFFC5B7),
            outgoingFocus = Color(0xFFFFD0B0),
            avatars =
                listOf(Color(0xFF5E3F30), Color(0xFF523834), Color(0xFF58432C), Color(0xFF4B3B34)),
            avatarInk = Color(0xFFFBF0E7),
            incomingOutline = Color(0xFF584339),
            outgoingOutline = Color(0xFF8C5542),
            waveformPlayed = Color(0xFFF2A98A),
            waveformUnplayed = Color(0xFFFBF0E7).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFFFFD0B0),
            outgoingWaveformUnplayed = Color(0xFFFFF2E8).copy(alpha = 0.24f),
        )

    private val TerracottaIncreasedDark =
        TerracottaDark.copy(
            canvas = Color(0xFF17100E),
            ink = Color(0xFFFFF8F2),
            secondary = Color(0xFFF0DCD0),
            outline = Color(0xFFE3C9BA),
            outgoing = Color(0xFF562E20),
            outgoingInk = Color(0xFFFFF6F0),
            outgoingSecondary = Color(0xFFFBE6DA),
            waveformPlayed = Color(0xFFF8BE9F),
            outgoingWaveformPlayed = Color(0xFFFFDCBF),
        )

    // --- Botanical Matcha (sage & jade leaf sanctuary) ---
    private val BotanicalLight =
        VipiPalette(
            canvas = Color(0xFFF3F6EE),
            surface = Color(0xFFFAFDF7),
            incoming = Color(0xFFE1E8D8),
            outgoing = Color(0xFFC6D8BC),
            ink = Color(0xFF1F2B1D),
            secondary = Color(0xFF465842),
            action = Color(0xFF2E572D),
            onAction = Color(0xFFF5FAF2),
            read = Color(0xFF285B32),
            failed = Color(0xFF992929),
            focus = Color(0xFF2E572D),
            outline = Color(0xFF7B8E76),
            separator = Color(0xFFCFDBC5),
            practiceFill = Color(0xFFF0E19D),
            practiceInk = Color(0xFF483B0B),
            spokenFill = Color(0xFF2E532D),
            spokenInk = Color(0xFFF2F8EE),
            subdued = Color(0xFFDCE4D2),
            outgoingInk = Color(0xFF1C291A),
            outgoingSecondary = Color(0xFF3B4F37),
            outgoingRead = Color(0xFF204D23),
            outgoingFailed = Color(0xFF7C1B1C),
            outgoingFocus = Color(0xFF244B23),
            avatars =
                listOf(Color(0xFFCFE0C4), Color(0xFFDCE2C8), Color(0xFFC6DCD4), Color(0xFFE2D9C4)),
            avatarInk = Color(0xFF1F2B1D),
            incomingOutline = Color(0xFFB3C0A5),
            outgoingOutline = Color(0xFF90AA83),
            bubbleShadow = Color(0xFF243822).copy(alpha = 0.11f),
            waveformPlayed = Color(0xFF2E572D),
            waveformUnplayed = Color(0xFF1F2B1D).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFF244B23),
            outgoingWaveformUnplayed = Color(0xFF1C291A).copy(alpha = 0.24f),
        )

    private val BotanicalIncreasedLight =
        BotanicalLight.copy(
            ink = Color(0xFF141E12),
            secondary = Color(0xFF31422E),
            action = Color(0xFF1C3F1B),
            read = Color(0xFF1C3F1B),
            failed = Color(0xFF761616),
            focus = Color(0xFF1C3F1B),
            outline = Color(0xFF31422E),
            outgoingInk = Color(0xFF121C10),
            outgoingSecondary = Color(0xFF263823),
            outgoingRead = Color(0xFF153817),
            outgoingFocus = Color(0xFF153817),
            incomingOutline = Color(0xFF819272),
            outgoingOutline = Color(0xFF627E56),
            avatarInk = Color(0xFF141E12),
            waveformPlayed = Color(0xFF1C3F1B),
            outgoingWaveformPlayed = Color(0xFF153817),
        )

    private val BotanicalDark =
        VipiPalette(
            canvas = Color(0xFF161E16),
            surface = Color(0xFF212C21),
            incoming = Color(0xFF2A3729),
            outgoing = Color(0xFF3B5439),
            ink = Color(0xFFEEF4EA),
            secondary = Color(0xFFBCCAB7),
            action = Color(0xFFA7D19E),
            onAction = Color(0xFF152414),
            read = Color(0xFFB3DAA8),
            failed = Color(0xFFFFB5A6),
            focus = Color(0xFFA7D19E),
            outline = Color(0xFF96AA92),
            separator = Color(0xFF3C4C3A),
            practiceFill = Color(0xFF4F4B26),
            practiceInk = Color(0xFFF5E59E),
            spokenFill = Color(0xFFB7D9AD),
            spokenInk = Color(0xFF162814),
            subdued = Color(0xFF303E2E),
            outgoingInk = Color(0xFFF0F7EC),
            outgoingSecondary = Color(0xFFD2E4CC),
            outgoingRead = Color(0xFFDDF2D3),
            outgoingFailed = Color(0xFFFFC8BA),
            outgoingFocus = Color(0xFFC8E6B8),
            avatars =
                listOf(Color(0xFF384C35), Color(0xFF444A32), Color(0xFF2F4A42), Color(0xFF4B4433)),
            avatarInk = Color(0xFFEEF4EA),
            incomingOutline = Color(0xFF41543F),
            outgoingOutline = Color(0xFF567653),
            waveformPlayed = Color(0xFFA7D19E),
            waveformUnplayed = Color(0xFFEEF4EA).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFFC8E6B8),
            outgoingWaveformUnplayed = Color(0xFFF0F7EC).copy(alpha = 0.24f),
        )

    private val BotanicalIncreasedDark =
        BotanicalDark.copy(
            canvas = Color(0xFF0E140E),
            ink = Color(0xFFF7FCF4),
            secondary = Color(0xFFD8E6D4),
            outline = Color(0xFFC4D6BF),
            outgoing = Color(0xFF2A4128),
            outgoingInk = Color(0xFFF5FBF2),
            outgoingSecondary = Color(0xFFE0F0DC),
            waveformPlayed = Color(0xFFBAE0B2),
            outgoingWaveformPlayed = Color(0xFFD6F0C8),
        )

    // --- Starlight Indigo (peaceful night sky + crescent shimmer) ---
    private val StarlightLight =
        VipiPalette(
            canvas = Color(0xFFF2F3FA),
            surface = Color(0xFFFAF9FF),
            incoming = Color(0xFFE1E3F0),
            outgoing = Color(0xFFCFD3EE),
            ink = Color(0xFF1F2238),
            secondary = Color(0xFF484C6B),
            action = Color(0xFF3A4485),
            onAction = Color(0xFFF7F8FF),
            read = Color(0xFF354082),
            failed = Color(0xFF9B2635),
            focus = Color(0xFF3A4485),
            outline = Color(0xFF7D82A3),
            separator = Color(0xFFCECEE3),
            practiceFill = Color(0xFFF2DFAA),
            practiceInk = Color(0xFF4D3A0D),
            spokenFill = Color(0xFF32396E),
            spokenInk = Color(0xFFF2F4FF),
            subdued = Color(0xFFDBDEEE),
            outgoingInk = Color(0xFF1C1F38),
            outgoingSecondary = Color(0xFF3D4168),
            outgoingRead = Color(0xFF27306D),
            outgoingFailed = Color(0xFF7D1927),
            outgoingFocus = Color(0xFF2A3370),
            avatars =
                listOf(Color(0xFFD2D6EE), Color(0xFFE0D5EE), Color(0xFFCCDCEC), Color(0xFFE6D5E2)),
            avatarInk = Color(0xFF1F2238),
            incomingOutline = Color(0xFFB5B9D1),
            outgoingOutline = Color(0xFF969EC9),
            bubbleShadow = Color(0xFF1F2448).copy(alpha = 0.12f),
            waveformPlayed = Color(0xFF3A4485),
            waveformUnplayed = Color(0xFF1F2238).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFF2A3370),
            outgoingWaveformUnplayed = Color(0xFF1C1F38).copy(alpha = 0.24f),
        )

    private val StarlightIncreasedLight =
        StarlightLight.copy(
            ink = Color(0xFF14162A),
            secondary = Color(0xFF323654),
            action = Color(0xFF252D66),
            read = Color(0xFF252D66),
            failed = Color(0xFF761420),
            focus = Color(0xFF252D66),
            outline = Color(0xFF323654),
            outgoingInk = Color(0xFF12142B),
            outgoingSecondary = Color(0xFF292D50),
            outgoingRead = Color(0xFF1B2358),
            outgoingFocus = Color(0xFF1B2358),
            incomingOutline = Color(0xFF8388A8),
            outgoingOutline = Color(0xFF6972A2),
            avatarInk = Color(0xFF14162A),
            waveformPlayed = Color(0xFF252D66),
            outgoingWaveformPlayed = Color(0xFF1B2358),
        )

    private val StarlightDark =
        VipiPalette(
            canvas = Color(0xFF141726),
            surface = Color(0xFF1E2338),
            incoming = Color(0xFF272D46),
            outgoing = Color(0xFF3A4370),
            ink = Color(0xFFEFF1FC),
            secondary = Color(0xFFBEC4E0),
            action = Color(0xFFB3C0FA),
            onAction = Color(0xFF151B3A),
            read = Color(0xFFBCC9FD),
            failed = Color(0xFFFFB3B0),
            focus = Color(0xFFB3C0FA),
            outline = Color(0xFF939BC4),
            separator = Color(0xFF3A4263),
            practiceFill = Color(0xFF4F4A2C),
            practiceInk = Color(0xFFF9E8AE),
            spokenFill = Color(0xFFBCC6F7),
            spokenInk = Color(0xFF181F44),
            subdued = Color(0xFF2D3452),
            outgoingInk = Color(0xFFF2F4FF),
            outgoingSecondary = Color(0xFFD4D9F2),
            outgoingRead = Color(0xFFE4E8FF),
            outgoingFailed = Color(0xFFFFC5C0),
            outgoingFocus = Color(0xFFDDE3FF),
            avatars =
                listOf(Color(0xFF363D63), Color(0xFF463B63), Color(0xFF2F455C), Color(0xFF523C54)),
            avatarInk = Color(0xFFEFF1FC),
            incomingOutline = Color(0xFF3F476B),
            outgoingOutline = Color(0xFF5A659C),
            waveformPlayed = Color(0xFFB3C0FA),
            waveformUnplayed = Color(0xFFEFF1FC).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFFDDE3FF),
            outgoingWaveformUnplayed = Color(0xFFF2F4FF).copy(alpha = 0.24f),
        )

    private val StarlightIncreasedDark =
        StarlightDark.copy(
            canvas = Color(0xFF0C0E1B),
            ink = Color(0xFFF8F9FF),
            secondary = Color(0xFFDCE0F5),
            outline = Color(0xFFC4CAE8),
            outgoing = Color(0xFF2A325A),
            outgoingInk = Color(0xFFF7F8FF),
            outgoingSecondary = Color(0xFFE4E8FA),
            waveformPlayed = Color(0xFFC8D2FF),
            outgoingWaveformPlayed = Color(0xFFEAEFFF),
        )

    // --- Coastal Tide (sea-glass waves + calm driftwood mist) ---
    private val CoastalLight =
        VipiPalette(
            canvas = Color(0xFFF0F6F6),
            surface = Color(0xFFF8FCFC),
            incoming = Color(0xFFDCE9EA),
            outgoing = Color(0xFFBCE0E2),
            ink = Color(0xFF162B2E),
            secondary = Color(0xFF3A555A),
            action = Color(0xFF1B5C64),
            onAction = Color(0xFFF1FAFA),
            read = Color(0xFF175E68),
            failed = Color(0xFF9C272D),
            focus = Color(0xFF1B5C64),
            outline = Color(0xFF729194),
            separator = Color(0xFFC4D8DA),
            practiceFill = Color(0xFFF4DFAC),
            practiceInk = Color(0xFF4D390D),
            spokenFill = Color(0xFF1A4F57),
            spokenInk = Color(0xFFEEFAFA),
            subdued = Color(0xFFD4E3E4),
            outgoingInk = Color(0xFF13292C),
            outgoingSecondary = Color(0xFF2E4E52),
            outgoingRead = Color(0xFF0E4B53),
            outgoingFailed = Color(0xFF7B1920),
            outgoingFocus = Color(0xFF114A52),
            avatars =
                listOf(Color(0xFFC4DFE0), Color(0xFFD0DCE8), Color(0xFFDAE6D8), Color(0xFFE4DDD2)),
            avatarInk = Color(0xFF162B2E),
            incomingOutline = Color(0xFFA6C0C2),
            outgoingOutline = Color(0xFF7FB3B7),
            bubbleShadow = Color(0xFF17363A).copy(alpha = 0.11f),
            waveformPlayed = Color(0xFF1B5C64),
            waveformUnplayed = Color(0xFF162B2E).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFF114A52),
            outgoingWaveformUnplayed = Color(0xFF13292C).copy(alpha = 0.24f),
        )

    private val CoastalIncreasedLight =
        CoastalLight.copy(
            ink = Color(0xFF0E1F22),
            secondary = Color(0xFF264044),
            action = Color(0xFF0F4248),
            read = Color(0xFF0F4248),
            failed = Color(0xFF76141A),
            focus = Color(0xFF0F4248),
            outline = Color(0xFF264044),
            outgoingInk = Color(0xFF0D1E20),
            outgoingSecondary = Color(0xFF1F383B),
            outgoingRead = Color(0xFF09363C),
            outgoingFocus = Color(0xFF09363C),
            incomingOutline = Color(0xFF749295),
            outgoingOutline = Color(0xFF53868A),
            avatarInk = Color(0xFF0E1F22),
            waveformPlayed = Color(0xFF0F4248),
            outgoingWaveformPlayed = Color(0xFF09363C),
        )

    private val CoastalDark =
        VipiPalette(
            canvas = Color(0xFF132022),
            surface = Color(0xFF1D2E31),
            incoming = Color(0xFF25393D),
            outgoing = Color(0xFF2B5259),
            ink = Color(0xFFEAF5F5),
            secondary = Color(0xFFB4CED1),
            action = Color(0xFF8ED2D8),
            onAction = Color(0xFF10282C),
            read = Color(0xFF9AD9DF),
            failed = Color(0xFFFFB5AC),
            focus = Color(0xFF8ED2D8),
            outline = Color(0xFF8AAEB2),
            separator = Color(0xFF355054),
            practiceFill = Color(0xFF4E482A),
            practiceInk = Color(0xFFF7E5AE),
            spokenFill = Color(0xFF9DD5DA),
            spokenInk = Color(0xFF112D32),
            subdued = Color(0xFF2B4246),
            outgoingInk = Color(0xFFECF8F8),
            outgoingSecondary = Color(0xFFCBE4E6),
            outgoingRead = Color(0xFFD9F3F5),
            outgoingFailed = Color(0xFFFFC7C0),
            outgoingFocus = Color(0xFFBCEEF2),
            avatars =
                listOf(Color(0xFF2C4D52), Color(0xFF354558), Color(0xFF384E43), Color(0xFF4B473C)),
            avatarInk = Color(0xFFEAF5F5),
            incomingOutline = Color(0xFF3A565B),
            outgoingOutline = Color(0xFF487880),
            waveformPlayed = Color(0xFF8ED2D8),
            waveformUnplayed = Color(0xFFEAF5F5).copy(alpha = 0.24f),
            outgoingWaveformPlayed = Color(0xFFBCEEF2),
            outgoingWaveformUnplayed = Color(0xFFECF8F8).copy(alpha = 0.24f),
        )

    private val CoastalIncreasedDark =
        CoastalDark.copy(
            canvas = Color(0xFF0C1618),
            ink = Color(0xFFF4FCFC),
            secondary = Color(0xFFD2E6E8),
            outline = Color(0xFFBCD5D8),
            outgoing = Color(0xFF1F3E44),
            outgoingInk = Color(0xFFF2FBFB),
            outgoingSecondary = Color(0xFFDBF0F1),
            waveformPlayed = Color(0xFFA6E2E7),
            outgoingWaveformPlayed = Color(0xFFCEF5F8),
        )
}
