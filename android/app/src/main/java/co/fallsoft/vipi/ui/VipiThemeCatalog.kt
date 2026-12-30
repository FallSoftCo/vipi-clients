package co.fallsoft.vipi.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.staticCompositionLocalOf
import co.fallsoft.vipi.R

/**
 * Full-spectrum conversation & chrome themes. Default [MAMBO] preserves the exact Guava & ink
 * palette and signature swimming King mackerel backdrop.
 *
 * Legacy wire IDs (`guava_cream`, `warm_espresso`, `cedar_dusk`, `mist_paper`) remain canonical so
 * existing persisted preferences migrate seamlessly without losing user selection.
 */
enum class VipiThemeId(
    val wireId: String,
    @StringRes val titleRes: Int,
    val defaultWallpaper: ConversationWallpaper,
) {
    MAMBO(
        wireId = "guava_cream",
        titleRes = R.string.me_theme_guava_cream,
        defaultWallpaper = ConversationWallpaper.MAMBO,
    ),
    STUDIO_LINEN(
        wireId = "studio_linen",
        titleRes = R.string.me_theme_studio_linen,
        defaultWallpaper = ConversationWallpaper.STUDIO_LINEN,
    ),
    TERRACOTTA(
        wireId = "warm_espresso",
        titleRes = R.string.me_theme_warm_espresso,
        defaultWallpaper = ConversationWallpaper.TERRACOTTA,
    ),
    BOTANICAL_MATCHA(
        wireId = "botanical_matcha",
        titleRes = R.string.me_theme_botanical_matcha,
        defaultWallpaper = ConversationWallpaper.BOTANICAL_MATCHA,
    ),
    STARLIGHT(
        wireId = "cedar_dusk",
        titleRes = R.string.me_theme_cedar_dusk,
        defaultWallpaper = ConversationWallpaper.STARLIGHT,
    ),
    COASTAL(
        wireId = "mist_paper",
        titleRes = R.string.me_theme_mist_paper,
        defaultWallpaper = ConversationWallpaper.COASTAL,
    );

    companion object {
        fun fromWire(raw: String?): VipiThemeId =
            when (raw?.trim()?.lowercase()) {
                "guava_cream",
                "mambo" -> MAMBO
                "studio_linen",
                "studio",
                "linen" -> STUDIO_LINEN
                "warm_espresso",
                "terracotta",
                "sunset" -> TERRACOTTA
                "botanical_matcha",
                "botanical",
                "matcha" -> BOTANICAL_MATCHA
                "cedar_dusk",
                "starlight",
                "indigo" -> STARLIGHT
                "mist_paper",
                "coastal",
                "tide" -> COASTAL
                else -> MAMBO
            }
    }
}

/**
 * Illustrated conversation wallpapers selectable alongside or independently of [VipiThemeId].
 * Swimming Mambo fish are strictly exclusive to [MAMBO].
 */
enum class ConversationWallpaper(
    val wireId: String,
    @StringRes val titleRes: Int,
) {
    MAMBO(wireId = "mambo", titleRes = R.string.wallpaper_mambo),
    STUDIO_LINEN(wireId = "studio_linen", titleRes = R.string.wallpaper_studio_linen),
    TERRACOTTA(wireId = "terracotta", titleRes = R.string.wallpaper_terracotta),
    BOTANICAL_MATCHA(wireId = "botanical_matcha", titleRes = R.string.wallpaper_botanical_matcha),
    STARLIGHT(wireId = "starlight", titleRes = R.string.wallpaper_starlight),
    COASTAL(wireId = "coastal", titleRes = R.string.wallpaper_coastal),
    PLAIN(wireId = "plain", titleRes = R.string.wallpaper_plain);

    /** True only for [MAMBO]; every other theme/wallpaper removes the swimming fish completely. */
    val usesSwimmingFish: Boolean
        get() = this == MAMBO

    companion object {
        fun fromWire(raw: String?): ConversationWallpaper? =
            when (raw?.trim()?.lowercase()) {
                "mambo" -> MAMBO
                "studio_linen",
                "studio",
                "linen" -> STUDIO_LINEN
                "terracotta",
                "sunset" -> TERRACOTTA
                "botanical_matcha",
                "botanical",
                "matcha" -> BOTANICAL_MATCHA
                "starlight",
                "indigo" -> STARLIGHT
                "coastal",
                "tide" -> COASTAL
                "plain",
                "clean" -> PLAIN
                else -> null
            }
    }
}

/** Pure policy helpers gating the signature swimming Mambo fish backdrop. */
internal object MamboWallpaperPolicy {
    fun resolveEffectiveWallpaper(
        themeId: VipiThemeId,
        wallpaperOverride: ConversationWallpaper?,
    ): ConversationWallpaper = wallpaperOverride ?: themeId.defaultWallpaper

    fun usesMamboFishBackdrop(wallpaper: ConversationWallpaper): Boolean =
        wallpaper == ConversationWallpaper.MAMBO

    fun usesMamboFishBackdrop(
        themeId: VipiThemeId,
        wallpaperOverride: ConversationWallpaper?,
    ): Boolean = usesMamboFishBackdrop(resolveEffectiveWallpaper(themeId, wallpaperOverride))
}

internal val LocalVipiThemeId = staticCompositionLocalOf { VipiThemeId.MAMBO }

internal val LocalConversationWallpaper = staticCompositionLocalOf { ConversationWallpaper.MAMBO }
