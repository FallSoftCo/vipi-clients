package co.fallsoft.vipi.immersion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import kotlinx.coroutines.launch

/**
 * Top-bar right frosted toggle pill matching Instagram/Pinterest visual-search header affordances.
 */
@Composable
internal fun PhotoVisionHeaderToggle(state: PhotoVisionOverlayState) {
    val active = state.labelsEnabled
    val count = state.resolvedTags.size
    val accent = PhotoOverlayChromeAccent
    val containerColor = if (active) Color(0xD91A1A20) else Color(0x99141418)
    val borderColor = if (active) accent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.22f)
    val toggleLabel =
        stringResource(
            if (active) R.string.photo_vision_labels_toggle_on
            else R.string.photo_vision_labels_toggle_off
        )
    val baseLabel = stringResource(R.string.photo_vision_labels_toggle)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (active && count > 0) {
            PhotoVisionRecallToggle(state)
        }
        Box(
            modifier =
                Modifier.heightIn(min = 48.dp)
                    .toggleable(
                        value = active,
                        role = Role.Switch,
                        onValueChange = { state.toggleLabelsEnabled() },
                    )
                    .semantics { contentDescription = toggleLabel }
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("photo-vision-toggle"),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier =
                    Modifier.clip(CircleShape)
                        .background(containerColor)
                        .border(1.dp, borderColor, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (active && state.analyzing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = accent,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = if (active) accent else Color.White.copy(alpha = 0.84f),
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = if (active && count > 0) "$baseLabel · $count" else baseLabel,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Dismissible bottom frosted pill card prompting on-demand download of the ~76 MB vision pack. */
@Composable
internal fun PhotoVisionDownloadPromptCard(
    packState: PhotoVisionPackState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xE0141418),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().testTag("photo-vision-download-prompt"),
    ) {
        when (packState) {
            is PhotoVisionPackState.Downloading -> {
                val pct = (packState.progress * 100f).toInt().coerceIn(0, 100)
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            stringResource(R.string.photo_vision_downloading, pct),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onCancel,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                stringResource(android.R.string.cancel),
                                color = Color.White.copy(alpha = 0.82f),
                                fontSize = 13.sp,
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { packState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.18f),
                    )
                }
            }
            else -> {
                val failed = packState is PhotoVisionPackState.Failed
                Row(
                    Modifier.fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text =
                            if (failed) stringResource(R.string.photo_vision_download_retry_prompt)
                            else
                                stringResource(
                                    R.string.photo_vision_download_prompt,
                                    PhotoVisionStore.APPROXIMATE_MEGABYTES,
                                ),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = onDownload,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                    ) {
                        Text(
                            stringResource(
                                if (failed) R.string.photo_vision_retry_action
                                else R.string.photo_vision_download_action
                            ),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription =
                                stringResource(R.string.photo_vision_dismiss_prompt),
                            tint = Color.White.copy(alpha = 0.72f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Enforces Wi-Fi-first consent for the ~76 MB photo vision pack download. On Wi-Fi, starts
 * immediately with `allowCellular = false` (aborting if Wi-Fi drops); on metered/cellular or
 * offline networks, prompts explicitly before permitting mobile-data usage.
 */
@Composable
internal fun rememberPhotoVisionDownloadRequester(): () -> Unit {
    val app = LocalContext.current.applicationContext
    var pendingOffline by remember { mutableStateOf<Boolean?>(null) }
    val dialogOffline = pendingOffline
    if (dialogOffline != null) {
        val label =
            "${stringResource(R.string.photo_vision_settings_title)} (~${PhotoVisionStore.APPROXIMATE_MEGABYTES} MB)"
        AlertDialog(
            onDismissRequest = { pendingOffline = null },
            title = { Text(stringResource(R.string.download_languages_prompt_title, label)) },
            text = {
                Text(
                    stringResource(
                        if (dialogOffline) R.string.download_languages_prompt_offline
                        else R.string.download_languages_prompt_cellular,
                        label,
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingOffline = null
                        if (dialogOffline) {
                            val net = currentPackNetwork(app)
                            if (net.wifi) {
                                PhotoVisionStore.startDownload(app, allowCellular = false)
                            } else {
                                pendingOffline = !net.connected
                            }
                        } else {
                            PhotoVisionStore.startDownload(app, allowCellular = true)
                        }
                    }
                ) {
                    Text(
                        stringResource(
                            if (dialogOffline) R.string.try_again
                            else R.string.languages_allow_mobile_data
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOffline = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
    return {
        val network = currentPackNetwork(app)
        if (network.wifi) {
            PhotoVisionStore.startDownload(app, allowCellular = false)
        } else {
            pendingOffline = !network.connected
        }
    }
}

/** On-demand download & removal card shown in Language Downloads alongside Neural Voices. */
@Composable
internal fun PhotoVisionSettingsCard() {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    LaunchedEffect(app) { PhotoVisionStore.refreshInstalledState(app) }
    val state = PhotoVisionStore.stateFlow.collectAsState().value
    val installed = state is PhotoVisionPackState.Installed
    val requestDownload = rememberPhotoVisionDownloadRequester()

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().testTag("photo-vision-settings-card"),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    if (installed) Icons.Outlined.CheckCircle else Icons.Outlined.AutoAwesome,
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.photo_vision_settings_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                    val summary =
                        when (state) {
                            is PhotoVisionPackState.Downloading -> {
                                val pct = (state.progress * 100f).toInt().coerceIn(0, 100)
                                stringResource(R.string.photo_vision_downloading, pct)
                            }
                            is PhotoVisionPackState.Installed ->
                                stringResource(R.string.photo_vision_settings_ready)
                            is PhotoVisionPackState.Idle,
                            is PhotoVisionPackState.Failed ->
                                stringResource(
                                    R.string.photo_vision_settings_prompt,
                                    PhotoVisionStore.APPROXIMATE_MEGABYTES,
                                )
                        }
                    Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when (state) {
                is PhotoVisionPackState.Downloading -> {
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { PhotoVisionStore.cancelDownload() }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
                is PhotoVisionPackState.Installed -> {
                    TextButton(onClick = { scope.launch { PhotoVisionStore.remove(app) } }) {
                        Text(
                            stringResource(R.string.photo_vision_settings_remove_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                is PhotoVisionPackState.Idle,
                is PhotoVisionPackState.Failed -> {
                    Button(
                        onClick = requestDownload,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text =
                                if (state is PhotoVisionPackState.Failed)
                                    stringResource(R.string.photo_vision_settings_retry_action)
                                else
                                    stringResource(
                                        R.string.photo_vision_settings_download_action,
                                        PhotoVisionStore.APPROXIMATE_MEGABYTES,
                                    ),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
