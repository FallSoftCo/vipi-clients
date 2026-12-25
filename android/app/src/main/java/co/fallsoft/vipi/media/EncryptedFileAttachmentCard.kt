package co.fallsoft.vipi.media

import android.app.Activity
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.vipiPalette
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Returns a short sanitized uppercase file-type badge (`PDF`, `ZIP`, `DOCX`, `FILE`, etc.). */
internal fun formatAttachmentTypeBadge(contentType: String, filename: String): String {
    val cleanMime = contentType.trim().lowercase(Locale.ROOT).substringBefore(';')
    when (cleanMime) {
        "application/pdf" -> return "PDF"
        "application/zip" -> return "ZIP"
        "text/plain" -> return "TXT"
        "image/jpeg" -> return "JPG"
        "image/png" -> return "PNG"
        "image/webp" -> return "WEBP"
        "image/gif" -> return "GIF"
        "image/heic" -> return "HEIC"
        "image/heif" -> return "HEIF"
        "image/avif" -> return "AVIF"
    }
    val dot = filename.lastIndexOf('.')
    if (dot in 1 until filename.length - 1) {
        val ext = filename.substring(dot + 1)
        if (
            ext.length in 2..6 &&
                ext.all { it.isLetterOrDigit() } &&
                !ShareTargetCore.isExecutableExtension(filename)
        ) {
            return ext.uppercase(Locale.ROOT)
        }
    }
    val subtype = cleanMime.substringAfter('/', "")
    if (
        subtype.isNotEmpty() &&
            subtype != "octet-stream" &&
            !subtype.startsWith("x-") &&
            !subtype.startsWith("vnd.") &&
            subtype.length <= 6 &&
            subtype.all { it.isLetterOrDigit() }
    ) {
        return subtype.uppercase(Locale.ROOT)
    }
    return "FILE"
}

/**
 * Non-auto-executing encrypted generic file card (`AttachmentKind.FILE`) shared by 1:1 and Groups
 * v2 timelines. Decrypts strictly on explicit user tap, copies into the isolated `shared-file-view`
 * `FileProvider` cache slot, re-verifies magic bytes, and opens an external OS viewer chooser.
 */
@Composable
internal fun EncryptedFileAttachmentCard(
    attachment: AttachmentManifest,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onOpenFailed: ((String) -> Unit)? = null,
    openDecryptedFile: suspend () -> File,
) {
    val context = LocalContext.current
    val palette = vipiPalette()
    val scope = rememberCoroutineScope()
    val latestOpen by rememberUpdatedState(openDecryptedFile)
    val openErrorCopy = stringResource(R.string.media_open_error)
    var opening by remember(attachment.id) { mutableStateOf(false) }

    val safeName =
        remember(attachment.filename) { ShareTargetCore.sanitizeFilename(attachment.filename) }
    val badge =
        remember(attachment.contentType, safeName) {
            formatAttachmentTypeBadge(attachment.contentType, safeName)
        }
    val sizeLabel =
        remember(context, attachment.original.plaintextBytes) {
            Formatter.formatShortFileSize(context, attachment.original.plaintextBytes)
        }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.surface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.72f)),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = enabled && !opening) {
                    opening = true
                    scope.launch {
                        try {
                            val viewIntent =
                                withContext(Dispatchers.IO) {
                                    val decrypted = latestOpen()
                                    val staged =
                                        try {
                                            ShareInboxStorage.stageDecryptedFileForView(
                                                cacheDir = context.cacheDir,
                                                decryptedFile = decrypted,
                                                manifest = attachment,
                                            )
                                        } finally {
                                            if (decrypted.exists()) decrypted.delete()
                                        }
                                    ShareInboxStorage.buildSafeViewIntent(
                                        context = context,
                                        decryptedFile = staged,
                                        manifest = attachment,
                                    )
                                }
                            val chooser =
                                Intent.createChooser(viewIntent, safeName).apply {
                                    if (context !is Activity) {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                }
                            context.startActivity(chooser)
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            onOpenFailed?.invoke(openErrorCopy)
                        } finally {
                            opening = false
                        }
                    }
                }
                .testTag("encrypted-file-card-${attachment.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.practiceFill,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = stringResource(R.string.media_file),
                        tint = palette.action,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = safeName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$badge · $sizeLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (opening) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = palette.action,
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = stringResource(R.string.drawer_open_action),
                    tint = palette.secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
