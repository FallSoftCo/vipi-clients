package co.fallsoft.vipi.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

private data class IllustratedWallpaperLayerKey(
    val widthPx: Int,
    val heightPx: Int,
    val densityMilli: Int,
    val wallpaperId: String,
    val canvasArgb: Int,
    val actionArgb: Int,
    val dark: Boolean,
    val listSurface: Boolean,
    val calmWatermark: Boolean,
)

/**
 * Unified conversation & inbox wallpaper host reacting live to [LocalConversationWallpaper] and
 * [vipiPalette].
 *
 * Strictly delegates to [ConversationWaterScene] ONLY when the effective wallpaper is
 * [ConversationWallpaper.MAMBO]; every other theme/wallpaper removes the swimming fish completely
 * and renders its own cached, bespoke illustrated `Canvas` wallpaper at `0%` idle CPU.
 */
@Composable
internal fun ConversationWallpaperBackdrop(
    deep: Boolean,
    motionEnabled: Boolean,
    modifier: Modifier,
    clock: WaterClock,
    plainBackground: Boolean = false,
    listSurface: Boolean = false,
    calmWatermark: Boolean = false,
    wallpaperOverride: ConversationWallpaper? = null,
) {
    val activeWallpaper = wallpaperOverride ?: LocalConversationWallpaper.current
    if (MamboWallpaperPolicy.usesMamboFishBackdrop(activeWallpaper)) {
        ConversationWaterScene(
            deep = deep,
            motionEnabled = motionEnabled,
            modifier = modifier,
            clock = clock,
            plainBackground = plainBackground,
            listSurface = listSurface,
            calmWatermark = calmWatermark,
        )
        return
    }
    val palette = vipiPalette()
    val dark = palette.canvas.luminance() < 0.5f
    val density = LocalDensity.current
    val staticLayer = rememberGraphicsLayer()
    val cachedKey = remember { arrayOfNulls<IllustratedWallpaperLayerKey>(1) }
    val effectiveWallpaper = if (plainBackground) ConversationWallpaper.PLAIN else activeWallpaper
    Box(
        modifier.clipToBounds().drawWithCache {
            val safeW = size.width.roundToInt().coerceIn(1, StaticWaterLayerKey.MAX_STATIC_LAYER_PX)
            val safeH =
                size.height.roundToInt().coerceIn(1, StaticWaterLayerKey.MAX_STATIC_LAYER_PX)
            if (size.width <= 1f || size.height <= 1f) {
                return@drawWithCache onDrawBehind {}
            }
            val key =
                IllustratedWallpaperLayerKey(
                    widthPx = safeW,
                    heightPx = safeH,
                    densityMilli = (density.density * 1000f).roundToInt(),
                    wallpaperId = effectiveWallpaper.wireId,
                    canvasArgb = palette.canvas.toArgb(),
                    actionArgb = palette.action.toArgb(),
                    dark = dark,
                    listSurface = listSurface,
                    calmWatermark = calmWatermark,
                )
            if (cachedKey[0] != key) {
                staticLayer.record(size = IntSize(safeW, safeH)) {
                    drawIllustratedWallpaper(
                        wallpaper = effectiveWallpaper,
                        palette = palette,
                        dark = dark,
                        listSurface = listSurface,
                        calmWatermark = calmWatermark,
                        miniPreview = false,
                    )
                }
                cachedKey[0] = key
            }
            onDrawBehind { drawLayer(staticLayer) }
        }
    )
}

/**
 * Lightweight static `Canvas` wallpaper preview used inside the 3-column mini-chat preview tiles
 * for both theme and wallpaper pickers.
 */
@Composable
internal fun ConversationWallpaperCanvasPreview(
    wallpaper: ConversationWallpaper,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
) {
    val dark = palette.canvas.luminance() < 0.5f
    Canvas(modifier = modifier.clipToBounds()) {
        drawIllustratedWallpaper(
            wallpaper = wallpaper,
            palette = palette,
            dark = dark,
            listSurface = false,
            calmWatermark = false,
            miniPreview = true,
        )
    }
}
