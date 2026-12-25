package co.fallsoft.vipi.chat

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.openInExternalBrowser
import co.fallsoft.vipi.immersion.translateLinkTitleIfReady
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.ShareTargetCore
import co.fallsoft.vipi.media.formatAttachmentTypeBadge
import co.fallsoft.vipi.ui.vipiPalette
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

internal fun drawerBucketLabelRes(bucket: DrawerBucket): Int =
    when (bucket) {
        DrawerBucket.MUSIC -> R.string.drawer_bucket_music
        DrawerBucket.VIDEO -> R.string.drawer_bucket_video
        DrawerBucket.SOCIAL -> R.string.drawer_bucket_social
        DrawerBucket.PLACES -> R.string.drawer_bucket_places
        DrawerBucket.ARTICLES -> R.string.drawer_bucket_articles
        DrawerBucket.PHOTOS -> R.string.drawer_bucket_photos
        DrawerBucket.VOICE -> R.string.drawer_bucket_voice
    }

internal fun drawerBucketIcon(bucket: DrawerBucket): ImageVector =
    when (bucket) {
        DrawerBucket.MUSIC -> Icons.Outlined.MusicNote
        DrawerBucket.VIDEO -> Icons.Outlined.PlayCircle
        DrawerBucket.SOCIAL -> Icons.Outlined.Forum
        DrawerBucket.PLACES -> Icons.Outlined.Place
        DrawerBucket.ARTICLES -> Icons.AutoMirrored.Outlined.Article
        DrawerBucket.PHOTOS -> Icons.Outlined.PhotoLibrary
        DrawerBucket.VOICE -> Icons.Outlined.GraphicEq
    }

/**
 * Opens a validated public `https://` service link (Spotify, YouTube, Maps, Reddit, etc.) in its
 * native app via `ACTION_VIEW`, falling back safely to Custom Tabs.
 */
internal fun openDrawerExternalAppOrBrowser(context: Context, rawUrl: String): Boolean {
    if (!SmartLinkClassifier.isValidPublicHttpsUrl(rawUrl)) return false
    val uri = Uri.parse(rawUrl)
    val launched = runCatching {
        val intent =
            Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(intent)
    }
        .isSuccess
    if (launched) return true
    return openInExternalBrowser(context, rawUrl)
}

internal fun formatDrawerDate(timestampMs: Long, locale: Locale): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(timestampMs))

@Composable
internal fun formatDrawerCountsSummary(counts: DrawerCountsState?, isGroup: Boolean): String {
    if (counts == null || counts.totalCount == 0) {
        return stringResource(
            if (isGroup) R.string.drawer_summary_group_empty
            else R.string.drawer_summary_subtitle_empty
        )
    }
    val topParts =
        counts.populatedBuckets
            .sortedByDescending { counts.count(it) }
            .take(3)
            .map { bucket ->
                "${counts.count(bucket)} ${stringResource(drawerBucketLabelRes(bucket))}"
            }
    return topParts.joinToString(" · ")
}

/** Calm clickable summary card used inside [LanguageBridgeSheet] and [GroupInfoScreen]. */
@Composable
internal fun DrawerSummaryCardRow(
    title: String,
    counts: DrawerCountsState?,
    isGroup: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val subtitle = formatDrawerCountsSummary(counts, isGroup)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(palette.practiceFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.CollectionsBookmark,
                    contentDescription = null,
                    tint = palette.action,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
internal fun DrawerServiceLinkCard(
    entry: DrawerEntry,
    senderName: String,
    translation: ConversationTranslation?,
    onOpenArticle: (String) -> Unit,
    onJumpToChat: (UUID) -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val palette = vipiPalette()
    val url = entry.url ?: return
    val rawTitle =
        entry.title?.takeIf { it.isNotBlank() } ?: entry.serviceLabel ?: entry.host ?: url
    var immersedTitle by
        remember(rawTitle, entry.hasSnapshotTitle, translation) {
            mutableStateOf<String?>(null)
        }
    LaunchedEffect(rawTitle, entry.hasSnapshotTitle, translation, translation?.modelRevision) {
        if (entry.hasSnapshotTitle && rawTitle.isNotBlank()) {
            immersedTitle = translation?.translateLinkTitleIfReady(rawTitle)
        }
    }
    val displayTitle = immersedTitle ?: rawTitle
    val badgeText = buildString {
        append(entry.serviceLabel ?: stringResource(drawerBucketLabelRes(entry.bucket)))
        val sub = entry.subtype
        if (!sub.isNullOrBlank() && !contains(sub, ignoreCase = true)) {
            append(" · ")
            append(sub)
        }
    }
    val openLink: () -> Unit = {
        if (entry.bucket.opensInImmersionBrowser) {
            onOpenArticle(url)
        } else {
            openDrawerExternalAppOrBrowser(context, url)
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f)),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = openLink)
                .testTag("drawer-card-${entry.messageId}-${entry.itemIndex}"),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.practiceFill,
                ) {
                    Row(
                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = drawerBucketIcon(entry.bucket),
                            contentDescription = null,
                            tint = palette.action,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = palette.practiceInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatDrawerDate(entry.timestampMs, locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                )
            }
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            entry.snippet
                ?.takeIf { it.isNotBlank() && it != displayTitle }
                ?.let { snippet ->
                    Text(
                        text = snippet,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val meta =
                    listOfNotNull(
                            entry.host?.takeIf { it.isNotBlank() },
                            senderName.takeIf { it.isNotBlank() },
                        )
                        .joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = openLink,
                    modifier =
                        Modifier.testTag("drawer-open-${entry.messageId}-${entry.itemIndex}"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.drawer_open_action),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                TextButton(
                    onClick = { onJumpToChat(entry.messageId) },
                    modifier =
                        Modifier.testTag("drawer-jump-${entry.messageId}-${entry.itemIndex}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChatBubbleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.drawer_jump_short),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
internal fun DrawerVideoAttachmentCard(
    entry: DrawerEntry,
    senderName: String,
    onJumpToChat: (UUID) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val palette = vipiPalette()
    val durationLabel = entry.durationMs?.let(SmartLinkClassifier::formatDuration)
    val title =
        entry.title?.takeIf { it.isNotBlank() }
            ?: if (durationLabel != null) {
                "${stringResource(R.string.drawer_video_fallback)} · $durationLabel"
            } else {
                stringResource(R.string.drawer_video_fallback)
            }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f)),
        modifier =
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
                onJumpToChat(entry.messageId)
            },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.practiceFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayCircle,
                    contentDescription = null,
                    tint = palette.action,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        listOfNotNull(
                                durationLabel,
                                senderName.takeIf { it.isNotBlank() },
                                formatDrawerDate(entry.timestampMs, locale),
                            )
                            .joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = { onJumpToChat(entry.messageId) },
                modifier = Modifier.testTag("drawer-jump-${entry.messageId}-${entry.itemIndex}"),
            ) {
                Text(
                    stringResource(R.string.drawer_jump_short),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
internal fun DrawerVoiceNoteCard(
    entry: DrawerEntry,
    senderName: String,
    transcriptSnippet: String?,
    onJumpToChat: (UUID) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val palette = vipiPalette()
    val durationLabel = entry.durationMs?.let(SmartLinkClassifier::formatDuration)
    val previewLine =
        transcriptSnippet?.takeIf { it.isNotBlank() }
            ?: entry.title?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.drawer_voice_note_fallback)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f)),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { onJumpToChat(entry.messageId) }
                .testTag("drawer-voice-${entry.messageId}-${entry.itemIndex}"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(palette.practiceFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.GraphicEq,
                    contentDescription = null,
                    tint = palette.action,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (durationLabel != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = palette.subdued,
                        ) {
                            Text(
                                text = durationLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.ink,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text =
                            listOfNotNull(
                                    senderName.takeIf { it.isNotBlank() },
                                    formatDrawerDate(entry.timestampMs, locale),
                                )
                                .joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = previewLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = { onJumpToChat(entry.messageId) },
                modifier = Modifier.testTag("drawer-jump-${entry.messageId}-${entry.itemIndex}"),
            ) {
                Text(
                    stringResource(R.string.drawer_jump_short),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

internal object DrawerThumbnailCache {
    private val cache =
        object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
        }

    fun get(account: UUID, attachmentId: UUID): Bitmap? =
        cache.get("$account/$attachmentId")?.takeIf { !it.isRecycled }

    fun put(account: UUID, attachmentId: UUID, bitmap: Bitmap) {
        if (!bitmap.isRecycled) cache.put("$account/$attachmentId", bitmap)
    }

    fun clear() = cache.evictAll()
}

/**
 * Decodes ONLY the local encrypted thumbnail from [AttachmentRepository] (zero network fetches!)
 * for the 3-column Photos grid, backed by a bounded in-memory [DrawerThumbnailCache].
 */
@Composable
internal fun DrawerPhotoGridTile(
    entry: DrawerEntry,
    manifest: AttachmentManifest?,
    photoRepository: AttachmentRepository?,
    onClick: (Bitmap?) -> Unit,
) {
    val palette = vipiPalette()
    val cached =
        remember(entry.attachmentId, manifest?.id, photoRepository?.account) {
            if (manifest != null && photoRepository != null) {
                DrawerThumbnailCache.get(photoRepository.account, manifest.id)
            } else null
        }
    var thumbnail by remember(entry.attachmentId, manifest?.id) { mutableStateOf(cached) }
    LaunchedEffect(manifest?.id, photoRepository) {
        if (thumbnail == null && manifest != null && photoRepository != null) {
            val decoded = suspendRunCatching {
                photoRepository.localPhotoThumbnail(manifest)
            }
                .getOrNull()
            if (decoded != null) {
                DrawerThumbnailCache.put(photoRepository.account, manifest.id, decoded)
                thumbnail = decoded
            }
        }
    }
    Box(
        Modifier.fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.subdued)
            .clickable { onClick(thumbnail) }
            .testTag("drawer-photo-tile-${entry.messageId}-${entry.itemIndex}"),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = thumbnail
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = entry.title ?: stringResource(R.string.drawer_photo_fallback),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Photo,
                contentDescription = stringResource(R.string.drawer_photo_fallback),
                tint = palette.secondary,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/** Compact photo row used when displaying Photos mixed into the `"All"` tab. */
@Composable
internal fun DrawerPhotoCompactCard(
    entry: DrawerEntry,
    senderName: String,
    manifest: AttachmentManifest?,
    photoRepository: AttachmentRepository?,
    onOpenPhoto: (Bitmap?) -> Unit,
    onJumpToChat: (UUID) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val palette = vipiPalette()
    val cached =
        remember(entry.attachmentId, manifest?.id, photoRepository?.account) {
            if (manifest != null && photoRepository != null) {
                DrawerThumbnailCache.get(photoRepository.account, manifest.id)
            } else null
        }
    var thumbnail by remember(entry.attachmentId, manifest?.id) { mutableStateOf(cached) }
    LaunchedEffect(manifest?.id, photoRepository) {
        if (thumbnail == null && manifest != null && photoRepository != null) {
            val decoded = suspendRunCatching {
                photoRepository.localPhotoThumbnail(manifest)
            }
                .getOrNull()
            if (decoded != null) {
                DrawerThumbnailCache.put(photoRepository.account, manifest.id, decoded)
                thumbnail = decoded
            }
        }
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f)),
        modifier =
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
                onOpenPhoto(thumbnail)
            },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(palette.subdued),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = thumbnail
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Photo,
                        contentDescription = null,
                        tint = palette.secondary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text =
                        entry.title?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.drawer_photo_fallback),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        listOfNotNull(
                                senderName.takeIf { it.isNotBlank() },
                                formatDrawerDate(entry.timestampMs, locale),
                            )
                            .joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = { onJumpToChat(entry.messageId) },
                modifier = Modifier.testTag("drawer-jump-${entry.messageId}-${entry.itemIndex}"),
            ) {
                Text(
                    stringResource(R.string.drawer_jump_short),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
internal fun DrawerFileAttachmentCard(
    entry: DrawerEntry,
    manifest: AttachmentManifest?,
    senderName: String,
    onJumpToChat: (UUID) -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val palette = vipiPalette()
    val safeName =
        remember(entry.title, manifest?.filename) {
            ShareTargetCore.sanitizeFilename(
                entry.title?.takeIf { it.isNotBlank() } ?: manifest?.filename.orEmpty()
            )
        }
    val badge =
        remember(entry.subtype, manifest?.contentType, safeName) {
            entry.subtype?.takeIf { it.isNotBlank() }
                ?: formatAttachmentTypeBadge(manifest?.contentType.orEmpty(), safeName)
        }
    val sizeLabel =
        remember(context, manifest?.original?.plaintextBytes) {
            manifest?.original?.plaintextBytes?.let { Formatter.formatShortFileSize(context, it) }
        }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f)),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { onJumpToChat(entry.messageId) }
                .testTag("drawer-file-${entry.messageId}-${entry.itemIndex}"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.practiceFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = stringResource(R.string.media_file),
                    tint = palette.action,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = safeName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        listOfNotNull(
                                badge,
                                sizeLabel,
                                senderName.takeIf { it.isNotBlank() },
                                formatDrawerDate(entry.timestampMs, locale),
                            )
                            .joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = { onJumpToChat(entry.messageId) },
                modifier = Modifier.testTag("drawer-jump-${entry.messageId}-${entry.itemIndex}"),
            ) {
                Text(
                    stringResource(R.string.drawer_jump_short),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
