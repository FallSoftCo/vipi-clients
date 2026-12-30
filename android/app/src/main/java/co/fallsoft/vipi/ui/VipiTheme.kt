package co.fallsoft.vipi.ui

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import co.fallsoft.vipi.R

/** User-selectable color mode persisted under SharedPreferences key `"appearance"`. */
enum class Appearance {
    SYSTEM,
    LIGHT,
    DARK,
}

/**
 * Root Compose theme supplying Material3 color scheme, semantic VipiPalette, typography, and
 * edge-to-edge system bar icon polarity.
 */
@Composable
internal fun VipiTheme(
    appearance: Appearance,
    themeId: VipiThemeId = VipiThemeId.MAMBO,
    wallpaper: ConversationWallpaper = themeId.defaultWallpaper,
    content: @Composable () -> Unit,
) {
    val dark =
        appearance == Appearance.DARK || (appearance == Appearance.SYSTEM && isSystemInDarkTheme())
    val activity =
        generateSequence(LocalContext.current) { context ->
                (context as? ContextWrapper)?.baseContext?.takeIf { it !== context }
            }
            .filterIsInstance<Activity>()
            .firstOrNull()
    SideEffect {
        activity?.let { host ->
            val lightStatusBars =
                StatusBarAppearanceRegistry.forWindow(host.window).updateThemeDefault(!dark)
            WindowCompat.getInsetsController(host.window, host.window.decorView).apply {
                isAppearanceLightStatusBars = lightStatusBars
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val increased = prefersIncreasedContrast()
    val palette =
        remember(themeId, dark, increased) {
            VipiThemePalettes.resolve(themeId, dark = dark, increasedContrast = increased)
        }
    val colors = palette.materialColors(dark)
    MaterialTheme(
        colorScheme = colors,
        typography =
            Typography(
                bodyLarge = TextStyle(fontSize = 18.sp, lineHeight = 27.sp),
                bodyMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
                bodySmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
                labelLarge =
                    TextStyle(
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
            ),
    ) {
        CompositionLocalProvider(
            LocalVipiPalette provides palette,
            LocalVipiThemeId provides themeId,
            LocalConversationWallpaper provides wallpaper,
            LocalContentColor provides palette.ink,
            LocalTextSelectionColors provides
                TextSelectionColors(palette.focus, palette.practiceFill),
        ) {
            content()
        }
    }
}

@Composable
internal fun VipiMark(size: Int = 36) {
    val art =
        if (MaterialTheme.colorScheme.background.luminance() < .5f) R.drawable.vipi_mark_night
        else R.drawable.vipi_mark_day
    // Transparent optical artwork follows the selected app appearance. The
    // launcher owns its separate full-bleed asset; no in-app tile or clipping.
    Image(
        painter = painterResource(art),
        contentDescription = null,
        modifier = Modifier.size(size.dp),
    )
}

@Composable
internal fun vipiPrimaryBusyButtonColors(spinnerActive: Boolean) =
    ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        disabledContainerColor =
            if (spinnerActive) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        disabledContentColor =
            if (spinnerActive) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    )

@Composable
internal fun PrimaryButton(
    title: String,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val active = enabled && !busy
    Button(
        onClick = onClick,
        enabled = active,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(18.dp),
        colors = vipiPrimaryBusyButtonColors(spinnerActive = busy),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 17.dp),
        modifier = Modifier.fillMaxWidth().vipiPressScale(interactionSource, enabled = active),
    ) {
        if (busy)
            CircularProgressIndicator(
                Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
            )
        else {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(10.dp))
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp))
        }
    }
}
