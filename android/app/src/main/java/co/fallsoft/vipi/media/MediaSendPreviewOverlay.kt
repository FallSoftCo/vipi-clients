package co.fallsoft.vipi.media

import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.R

internal typealias MediaCaptionInput =
    @Composable
    (
        caption: String,
        onCaptionChange: (String) -> Unit,
        enabled: Boolean,
        modifier: Modifier,
    ) -> Unit

/**
 * Full-screen WhatsApp/Signal-style media send preview with high-res photo preview, video playback,
 * inline caption field, and recipient pill.
 */
@Composable
internal fun MediaSendPreviewOverlay(
    staging: AttachmentRepository,
    item: AttachmentManifest,
    recipient: String,
    initialCaption: String,
    enabled: Boolean,
    busy: Boolean,
    onDiscard: () -> Unit,
    onSend: (caption: String) -> Unit,
    captionInput: MediaCaptionInput? = null,
) {
    var editedCaption by rememberSaveable(item.id) { mutableStateOf(initialCaption) }
    val previewBitmap by
        produceState<Bitmap?>(null, staging, item.id) {
            value =
                suspendRunCatching { staging.localPhotoPreview(item, maxDimension = 1536) }
                    .getOrNull()
                    ?: suspendRunCatching { staging.localPhotoThumbnail(item) }.getOrNull()
        }

    val recipientTitle =
        stringResource(
            if (item.kind == AttachmentKind.PHOTO) R.string.photo_recipient
            else R.string.media_recipient,
            recipient,
        )
    val sendLabel =
        stringResource(
            if (item.kind == AttachmentKind.PHOTO) R.string.photo_send else R.string.media_send
        )

    Dialog(
        onDismissRequest = { if (!busy) onDiscard() },
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = !busy,
                dismissOnClickOutside = false,
            ),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("media-send-preview")) {
            // Center full-bleed photo or video preview
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (item.kind == AttachmentKind.PHOTO) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bmp.asImageBitmap(),
                            stringResource(R.string.photo_preview),
                            Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                    } else {
                        CircularProgressIndicator(color = Color.White)
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        previewBitmap?.let { bmp ->
                            Image(
                                bmp.asImageBitmap(),
                                stringResource(R.string.photo_preview),
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Fit,
                            )
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                stringResource(item.kind.mediaLabel()) +
                                    " · " +
                                    DateUtils.formatElapsedTime((item.durationMillis ?: 0L) / 1000),
                                color = Color.White,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        PrivateMediaPlayback(
                            kind = item.kind,
                            durationHintMs = item.durationMillis ?: 0L,
                        ) {
                            staging.openLocal(item)
                        }
                    }
                }
            }

            // Top bar: Close/Discard + Recipient pill
            MediaSendPreviewTopBar(
                recipientTitle = recipientTitle,
                busy = busy,
                onDiscard = onDiscard,
                modifier = Modifier.align(Alignment.TopCenter),
            )

            // Bottom bar: WhatsApp-style caption field + circular Send button
            Column(
                Modifier.fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                        )
                    )
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val captionModifier = Modifier.weight(1f).testTag("media-caption-input")
                    if (captionInput != null) {
                        captionInput(
                            editedCaption,
                            { next ->
                                if (next.toByteArray(Charsets.UTF_8).size <= 32768) {
                                    editedCaption = next
                                }
                            },
                            !busy,
                            captionModifier,
                        )
                    } else {
                        OutlinedTextField(
                            value = editedCaption,
                            onValueChange = { next ->
                                if (next.toByteArray(Charsets.UTF_8).size <= 32768) {
                                    editedCaption = next
                                }
                            },
                            enabled = !busy,
                            placeholder = {
                                Text(
                                    stringResource(R.string.media_caption_hint),
                                    color = Color.White.copy(alpha = 0.65f),
                                )
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            colors =
                                OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    cursorColor = Color.White,
                                    focusedContainerColor = Color(0xFF1F2429).copy(alpha = 0.9f),
                                    unfocusedContainerColor = Color(0xFF1F2429).copy(alpha = 0.85f),
                                    focusedBorderColor = Color.White.copy(alpha = 0.35f),
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                                ),
                            modifier = captionModifier,
                        )
                    }
                    FilledIconButton(
                        enabled = enabled && !busy,
                        onClick = { onSend(editedCaption) },
                        colors =
                            IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        modifier =
                            Modifier.size(52.dp)
                                .semantics { contentDescription = sendLabel }
                                .testTag("media-preview-send"),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                Modifier.size(22.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Outlined.ArrowUpward, sendLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaSendPreviewTopBar(
    recipientTitle: String,
    busy: Boolean,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent))
            )
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconButton(
            enabled = !busy,
            onClick = onDiscard,
            modifier =
                Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.42f)),
        ) {
            Icon(
                Icons.Outlined.Close,
                stringResource(android.R.string.cancel),
                tint = Color.White,
            )
        }
        Surface(
            color = Color.Black.copy(alpha = 0.48f),
            shape = RoundedCornerShape(999.dp),
        ) {
            Text(
                recipientTitle,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}
