package co.fallsoft.vipi.immersion

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.vipiPalette

/**
 * Opens a validated public `https://` or `http://` URL in Chrome Custom Tabs with safe fallback to
 * `ACTION_VIEW`. Never launches non-web schemes (`javascript:`, `file:`, `content:`, etc.).
 */
internal fun openInExternalBrowser(context: Context, rawUrl: String): Boolean {
    if (!ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(rawUrl)) return false
    val uri = Uri.parse(rawUrl)
    val customTabOpened = runCatching {
        val intent = CustomTabsIntent.Builder().setShowTitle(true).build()
        if (context !is Activity) {
            intent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        intent.launchUrl(context, uri)
    }
        .isSuccess
    if (customTabOpened) return true
    return runCatching {
        val viewIntent =
            Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        context.startActivity(viewIntent)
    }
        .isSuccess
}

@Composable
internal fun BrowserChromeBar(
    title: String,
    host: String,
    mode: BrowserImmersionMode,
    readerExtracting: Boolean,
    speaking: Boolean,
    speechEnabled: Boolean,
    palette: VipiPalette,
    onClose: () -> Unit,
    onSelectMode: (BrowserImmersionMode) -> Unit,
    onToggleSpeech: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(palette.surface)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("browser-close-button")) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.browser_close),
                    tint = palette.ink,
                )
            }

            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(11.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = host,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = host,
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            IconButton(
                onClick = onToggleSpeech,
                enabled = speechEnabled,
                modifier = Modifier.testTag("browser-speaker-button"),
            ) {
                Icon(
                    imageVector =
                        if (speaking) Icons.AutoMirrored.Outlined.VolumeOff
                        else Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription =
                        stringResource(
                            if (speaking) R.string.browser_stop_speaking else R.string.browser_speak
                        ),
                    tint = if (speaking) palette.action else palette.ink,
                )
            }

            IconButton(
                onClick = onOpenExternal,
                modifier = Modifier.testTag("browser-open-external"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = stringResource(R.string.browser_open_external),
                    tint = palette.ink,
                )
            }
        }

        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.subdued)
                    .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            BrowserModeSegment(
                label = stringResource(R.string.browser_mode_off),
                icon = Icons.Outlined.VisibilityOff,
                selected = mode == BrowserImmersionMode.OFF,
                loading = false,
                palette = palette,
                modifier = Modifier.weight(1f).testTag("browser-mode-off"),
                onClick = { onSelectMode(BrowserImmersionMode.OFF) },
            )
            BrowserModeSegment(
                label = stringResource(R.string.browser_mode_shallow),
                icon = Icons.Outlined.Waves,
                selected = mode == BrowserImmersionMode.SHALLOW,
                loading = false,
                palette = palette,
                modifier = Modifier.weight(1f).testTag("browser-mode-shallow"),
                onClick = { onSelectMode(BrowserImmersionMode.SHALLOW) },
            )
            BrowserModeSegment(
                label = stringResource(R.string.browser_mode_reader),
                icon = Icons.Outlined.Description,
                selected = mode == BrowserImmersionMode.READER,
                loading = readerExtracting,
                palette = palette,
                modifier = Modifier.weight(1f).testTag("browser-mode-reader"),
                onClick = { onSelectMode(BrowserImmersionMode.READER) },
            )
        }
    }
}

@Composable
private fun BrowserModeSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    loading: Boolean,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = if (selected) palette.action else Color.Transparent
    val fg = if (selected) palette.onAction else palette.ink
    Row(
        modifier =
            modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(bg)
                .semantics { this.selected = selected }
                .clickable(role = Role.Tab, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = fg,
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun BrowserProgressDivider(
    readerExtracting: Boolean,
    readerProgress: Float?,
    showingReader: Boolean,
    webProgress: Int,
    palette: VipiPalette,
) {
    when {
        readerExtracting ->
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = palette.action,
            )
        readerProgress != null ->
            LinearProgressIndicator(
                progress = { readerProgress.coerceIn(0.05f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = palette.action,
            )
        !showingReader && webProgress in 1..99 ->
            LinearProgressIndicator(
                progress = { webProgress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = palette.action,
            )
        else -> HorizontalDivider(color = palette.separator)
    }
}

@Composable
internal fun BrowserModelNotReadyBanner(targetLanguage: String, palette: VipiPalette) {
    Row(
        Modifier.fillMaxWidth()
            .background(palette.subdued)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.browser_model_not_ready, languageName(targetLanguage)),
            style = MaterialTheme.typography.bodySmall,
            color = palette.ink,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun BoxScope.BrowserReaderFallbackChip(
    notice: String?,
    motionEnabled: Boolean,
    palette: VipiPalette,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit = fadeOut(VipiMotion.fadeSpec(motionEnabled)),
        modifier =
            Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        notice?.let { message ->
            Surface(
                shape = CircleShape,
                color = palette.surface,
                shadowElevation = 3.dp,
                modifier =
                    Modifier.border(1.dp, palette.separator, CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("browser-reader-fallback-chip"),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun BrowserFallbackNotice(message: String, onOpenExternal: () -> Unit) {
    val palette = vipiPalette()
    Column(
        Modifier.fillMaxSize().background(palette.canvas).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = palette.ink)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onOpenExternal) { Text(stringResource(R.string.browser_open_external)) }
    }
}
