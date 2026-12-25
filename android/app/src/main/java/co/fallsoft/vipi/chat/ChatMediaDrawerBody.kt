package co.fallsoft.vipi.chat

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.LocalImmersionBrowserOpener
import co.fallsoft.vipi.immersion.openInExternalBrowser
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.FullScreenPhotoViewer
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ActiveDrawerPhoto(
    val entry: DrawerEntry,
    val manifest: AttachmentManifest,
    val placeholder: Bitmap?,
)

/**
 * Absorbs leftover horizontal overscroll/fling on horizontal filter-chip rows inside a
 * `HorizontalPager` so scrolling chips never accidentally flips the outer pager.
 */
internal val ConsumeHorizontalOverscroll =
    object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset = Offset(x = available.x, y = 0f)

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
            Velocity(x = available.x, y = 0f)
    }

@Composable
internal fun ChatMediaDrawerBody(
    vault: VaultStore,
    ref: ConversationRef,
    isGroup: Boolean,
    revision: Int,
    blockedSenders: Set<UUID>,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    author: (UUID) -> String,
    openPhoto: (suspend (AttachmentManifest) -> Bitmap)?,
    includePlansChip: Boolean,
    onTotalCountChanged: (Int) -> Unit = {},
    onJumpToMessage: (UUID) -> Unit,
    onSavedChanged: () -> Unit = {},
    onOpenPlan: ((CollabWireObject) -> Unit)? = null,
    onDismissParent: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    val openInImmersionBrowser = LocalImmersionBrowserOpener.current
    val scope = rememberCoroutineScope()

    var counts by remember(vault, ref) { mutableStateOf(DrawerCountsState.EMPTY) }
    var backfilling by remember(vault, ref) { mutableStateOf(false) }
    var backfillRevision by remember(vault, ref) { mutableIntStateOf(0) }
    var selectedBucket by remember(vault, ref) { mutableStateOf<DrawerBucket?>(null) }
    var showSavedOnly by remember(vault, ref) { mutableStateOf(false) }
    var showPlansOnly by remember(vault, ref) { mutableStateOf(false) }
    var savedRevision by remember(vault, ref) { mutableIntStateOf(0) }
    var savedRecords by
        remember(vault, ref) { mutableStateOf<List<SavedMessageRecord>>(emptyList()) }
    var planObjects by remember(vault, ref) { mutableStateOf<List<CollabWireObject>>(emptyList()) }
    var searchQuery by remember(vault, ref) { mutableStateOf("") }

    LaunchedEffect(vault, ref, revision, blockedSenders, savedRevision, backfillRevision) {
        counts =
            withContext(Dispatchers.IO) {
                suspendRunCatching { ChatMediaDrawerStore.readCounts(vault, ref) }
                    .getOrDefault(DrawerCountsState.EMPTY)
            }
        onTotalCountChanged(counts.totalCount)
        savedRecords =
            withContext(Dispatchers.IO) {
                suspendRunCatching { SavedMessageStore.listSaved(vault, ref, blockedSenders) }
                    .getOrDefault(emptyList())
            }
        if (includePlansChip) {
            planObjects =
                withContext(Dispatchers.IO) {
                    suspendRunCatching { collectConversationPlansForDrawer(vault, ref) }
                        .getOrDefault(emptyList())
                }
        }
    }

    var entries by remember(vault, ref) { mutableStateOf<List<DrawerEntry>>(emptyList()) }
    var nextCursors by
        remember(vault, ref) { mutableStateOf<Map<DrawerBucket, String?>>(emptyMap()) }
    var hasMore by remember(vault, ref) { mutableStateOf(false) }
    var loadingMore by remember(vault, ref) { mutableStateOf(false) }
    var manifests by
        remember(vault, ref) { mutableStateOf<Map<UUID, AttachmentManifest>>(emptyMap()) }
    var voiceTranscripts by remember(vault, ref) { mutableStateOf<Map<UUID, String>>(emptyMap()) }
    var activePhoto by remember(vault, ref) { mutableStateOf<ActiveDrawerPhoto?>(null) }

    LaunchedEffect(vault, ref) {
        val initialCounts =
            withContext(Dispatchers.IO) {
                suspendRunCatching { ChatMediaDrawerStore.readCounts(vault, ref) }
                    .getOrDefault(DrawerCountsState.EMPTY)
            }
        counts = initialCounts
        onTotalCountChanged(initialCounts.totalCount)
        if (!initialCounts.backfillComplete) {
            backfilling = true
            var lastUiBumpMs = 0L
            try {
                counts =
                    ChatMediaDrawerStore.backfillAll(vault, ref) { chunkState ->
                        counts = chunkState
                        onTotalCountChanged(chunkState.totalCount)
                        val nowMs = System.currentTimeMillis()
                        if (nowMs - lastUiBumpMs >= 350L) {
                            lastUiBumpMs = nowMs
                            backfillRevision++
                        }
                    }
                onTotalCountChanged(counts.totalCount)
                backfillRevision++
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // Keep whatever was already indexed accessible.
            } finally {
                backfilling = false
            }
        }
    }

    LaunchedEffect(
        vault,
        ref,
        revision,
        selectedBucket,
        searchQuery,
        backfillRevision,
        blockedSenders,
    ) {
        val trimmed = searchQuery.trim()
        try {
            if (trimmed.isEmpty()) {
                val page =
                    withContext(Dispatchers.IO) {
                        ChatMediaDrawerStore.pageEntries(
                            vault,
                            ref,
                            selectedBucket,
                            emptyMap(),
                            ChatMediaDrawerStore.DEFAULT_PAGE_SIZE,
                            blockedSenders,
                        )
                    }
                entries = page.entries
                nextCursors = page.nextCursors
                hasMore = page.hasMore
            } else {
                entries =
                    withContext(Dispatchers.IO) {
                        ChatMediaDrawerStore.searchEntries(
                            vault,
                            ref,
                            trimmed,
                            selectedBucket,
                            blockedSenders,
                            senderName = { entry -> entry.senderId?.let(author) },
                        )
                    }
                nextCursors = emptyMap()
                hasMore = false
            }
            manifests =
                withContext(Dispatchers.IO) {
                    ChatMediaDrawerStore.resolveAttachmentManifests(vault, entries, ref)
                }
            voiceTranscripts =
                withContext(Dispatchers.IO) {
                    ChatMediaDrawerStore.readCachedVoiceTranscripts(vault, entries)
                }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // Keep existing UI state stable if vault closes mid-load.
        }
    }

    fun loadMore() {
        if (loadingMore || !hasMore || searchQuery.isNotBlank()) return
        loadingMore = true
        scope.launch {
            try {
                val page =
                    withContext(Dispatchers.IO) {
                        ChatMediaDrawerStore.pageEntries(
                            vault,
                            ref,
                            selectedBucket,
                            nextCursors,
                            ChatMediaDrawerStore.DEFAULT_PAGE_SIZE,
                            blockedSenders,
                        )
                    }
                val moreManifests =
                    withContext(Dispatchers.IO) {
                        ChatMediaDrawerStore.resolveAttachmentManifests(vault, page.entries, ref)
                    }
                val moreTranscripts =
                    withContext(Dispatchers.IO) {
                        ChatMediaDrawerStore.readCachedVoiceTranscripts(vault, page.entries)
                    }
                val seen = entries.mapTo(HashSet()) { it.key }
                entries = entries + page.entries.filter { seen.add(it.key) }
                nextCursors = page.nextCursors
                hasMore = page.hasMore
                manifests = manifests + moreManifests
                voiceTranscripts = voiceTranscripts + moreTranscripts
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                hasMore = false
            } finally {
                loadingMore = false
            }
        }
    }

    val openArticleInBrowser: (String) -> Unit = { url ->
        onDismissParent()
        if (openInImmersionBrowser != null) openInImmersionBrowser(url)
        else openInExternalBrowser(context, url)
    }

    val openPhotoViewer: (DrawerEntry, Bitmap?) -> Unit = { entry, thumb ->
        val manifest = entry.attachmentId?.let { manifests[it] }
        if (manifest != null && openPhoto != null)
            activePhoto = ActiveDrawerPhoto(entry, manifest, thumb)
        else onJumpToMessage(entry.messageId)
    }

    Column(modifier) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(stringResource(R.string.drawer_search_placeholder)) },
            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = palette.secondary) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            Icons.Outlined.Close,
                            stringResource(R.string.drawer_search_clear),
                            tint = palette.secondary,
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = vipiTextFieldColors(),
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("chat-media-drawer-search"),
        )

        Spacer(Modifier.height(10.dp))

        val populated = counts.populatedBuckets
        if (
            populated.isNotEmpty() ||
                savedRecords.isNotEmpty() ||
                (includePlansChip && planObjects.isNotEmpty())
        ) {
            val chipColors =
                FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.practiceFill,
                    selectedLabelColor = palette.practiceInk,
                    selectedLeadingIconColor = palette.action,
                )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .nestedScroll(ConsumeHorizontalOverscroll)
                        .testTag("chat-media-drawer-chips"),
            ) {
                item(key = "chip-all") {
                    FilterChip(
                        selected = selectedBucket == null && !showSavedOnly && !showPlansOnly,
                        onClick = {
                            selectedBucket = null
                            showSavedOnly = false
                            showPlansOnly = false
                        },
                        label = {
                            Text(
                                "${stringResource(R.string.drawer_chip_all)} · ${counts.totalCount}"
                            )
                        },
                        colors = chipColors,
                        modifier = Modifier.testTag("drawer-chip-all"),
                    )
                }
                if (includePlansChip) {
                    item(key = "chip-plans") {
                        FilterChip(
                            selected = showPlansOnly,
                            onClick = {
                                showPlansOnly = !showPlansOnly
                                if (showPlansOnly) {
                                    showSavedOnly = false
                                    selectedBucket = null
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Outlined.EventNote,
                                    null,
                                    Modifier.size(16.dp),
                                )
                            },
                            label = {
                                val plansLabel = stringResource(R.string.plans_drawer_chip)
                                Text(
                                    if (planObjects.isNotEmpty())
                                        "$plansLabel · ${planObjects.size}"
                                    else plansLabel
                                )
                            },
                            colors = chipColors,
                            modifier = Modifier.testTag("drawer-chip-plans"),
                        )
                    }
                }
                item(key = "chip-saved") {
                    FilterChip(
                        selected = showSavedOnly,
                        onClick = {
                            showSavedOnly = !showSavedOnly
                            if (showSavedOnly) {
                                showPlansOnly = false
                                selectedBucket = null
                            }
                        },
                        leadingIcon = {
                            Icon(Icons.Outlined.BookmarkBorder, null, Modifier.size(16.dp))
                        },
                        label = {
                            val savedLabel = stringResource(R.string.drawer_chip_saved)
                            Text(
                                if (savedRecords.isNotEmpty()) "$savedLabel · ${savedRecords.size}"
                                else savedLabel
                            )
                        },
                        colors = chipColors,
                        modifier = Modifier.testTag("drawer-chip-saved"),
                    )
                }
                items(populated, key = { it.wire }) { bucket ->
                    FilterChip(
                        selected = !showSavedOnly && !showPlansOnly && selectedBucket == bucket,
                        onClick = {
                            showSavedOnly = false
                            showPlansOnly = false
                            selectedBucket = if (selectedBucket == bucket) null else bucket
                        },
                        leadingIcon = {
                            Icon(drawerBucketIcon(bucket), null, Modifier.size(16.dp))
                        },
                        label = {
                            Text(
                                "${stringResource(drawerBucketLabelRes(bucket))} · ${counts.count(bucket)}"
                            )
                        },
                        colors = chipColors,
                        modifier = Modifier.testTag("drawer-chip-${bucket.wire}"),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (backfilling) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(2.dp),
                color = palette.action,
                trackColor = palette.separator.copy(alpha = 0.4f),
            )
            Text(
                stringResource(R.string.drawer_indexing_notice),
                style = MaterialTheme.typography.labelSmall,
                color = palette.secondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                includePlansChip && showPlansOnly ->
                    DrawerPlansList(
                        plans = planObjects,
                        searchQuery = searchQuery,
                        onOpenPlan = { obj ->
                            onDismissParent()
                            onOpenPlan?.invoke(obj)
                        },
                        modifier = Modifier.align(Alignment.Center),
                    )
                showSavedOnly ->
                    DrawerSavedMessagesList(
                        records = savedRecords,
                        searchQuery = searchQuery,
                        author = author,
                        onJumpToMessage = onJumpToMessage,
                        onUnsave = { msgId ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    suspendRunCatching {
                                        SavedMessageStore.unsave(vault, ref, msgId)
                                    }
                                }
                                savedRevision++
                                onSavedChanged()
                            }
                        },
                        modifier = Modifier.align(Alignment.Center),
                    )
                entries.isEmpty() && !backfilling ->
                    DrawerEmptyState(
                        searchQuery.trim(),
                        isGroup,
                        Modifier.align(Alignment.Center),
                    )
                selectedBucket == DrawerBucket.PHOTOS -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize().testTag("drawer-photos-grid"),
                    ) {
                        items(entries, key = { it.key }) { entry ->
                            DrawerPhotoGridTile(
                                entry = entry,
                                manifest = entry.attachmentId?.let { manifests[it] },
                                photoRepository = photoRepository,
                                onClick = { thumb -> openPhotoViewer(entry, thumb) },
                            )
                        }
                        if (hasMore && searchQuery.isBlank()) {
                            item(span = { GridItemSpan(3) }, key = "photos-load-more") {
                                DrawerLoadMoreRow(loadingMore, ::loadMore)
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize().testTag("drawer-items-list"),
                    ) {
                        items(entries, key = { it.key }) { entry ->
                            DrawerListEntryCard(
                                entry = entry,
                                senderName = entry.senderId?.let(author).orEmpty(),
                                manifest = entry.attachmentId?.let { manifests[it] },
                                transcriptSnippet =
                                    entry.attachmentId?.let { voiceTranscripts[it] },
                                photoRepository = photoRepository,
                                translation = translation,
                                onOpenPhoto = { thumb -> openPhotoViewer(entry, thumb) },
                                onOpenArticle = openArticleInBrowser,
                                onJumpToMessage = onJumpToMessage,
                            )
                        }
                        if (hasMore && searchQuery.isBlank()) {
                            item(key = "list-load-more") {
                                DrawerLoadMoreRow(loadingMore, ::loadMore)
                            }
                        }
                    }
                }
            }
        }
    }

    activePhoto?.let { selected ->
        val photoLoader = openPhoto ?: return@let
        FullScreenPhotoViewer(
            placeholder = selected.placeholder,
            senderName = selected.entry.senderId?.let(author),
            timestampLabel = MessageTimelineMetadata.exactTime(selected.entry.timestampMs, locale),
            caption = selected.entry.title,
            open = { photoLoader(selected.manifest) },
            motionEnabled = motionEnabled,
            motionSpecs = vipiMediaMotionSpecs(motionEnabled),
            headerAction = {
                TextButton(
                    onClick = {
                        val targetMsgId = selected.entry.messageId
                        activePhoto = null
                        onJumpToMessage(targetMsgId)
                    },
                    modifier = Modifier.testTag("drawer-photo-viewer-jump"),
                ) {
                    Icon(
                        Icons.Outlined.ChatBubbleOutline,
                        null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.drawer_jump_short),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
            onDismiss = { activePhoto = null },
        )
    }
}

@Composable
private fun DrawerListEntryCard(
    entry: DrawerEntry,
    senderName: String,
    manifest: AttachmentManifest?,
    transcriptSnippet: String?,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    onOpenPhoto: (Bitmap?) -> Unit,
    onOpenArticle: (String) -> Unit,
    onJumpToMessage: (UUID) -> Unit,
) {
    when {
        entry.bucket == DrawerBucket.PHOTOS ->
            DrawerPhotoCompactCard(
                entry = entry,
                senderName = senderName,
                manifest = manifest,
                photoRepository = photoRepository,
                onOpenPhoto = onOpenPhoto,
                onJumpToChat = onJumpToMessage,
            )
        entry.bucket == DrawerBucket.VOICE ->
            DrawerVoiceNoteCard(
                entry = entry,
                senderName = senderName,
                transcriptSnippet = transcriptSnippet,
                onJumpToChat = onJumpToMessage,
            )
        entry.bucket == DrawerBucket.VIDEO && entry.isAttachment ->
            DrawerVideoAttachmentCard(entry, senderName, onJumpToMessage)
        entry.attachmentKind == "file" ->
            DrawerFileAttachmentCard(
                entry = entry,
                manifest = manifest,
                senderName = senderName,
                onJumpToChat = onJumpToMessage,
            )
        else ->
            DrawerServiceLinkCard(
                entry = entry,
                senderName = senderName,
                translation = translation,
                onOpenArticle = onOpenArticle,
                onJumpToChat = onJumpToMessage,
            )
    }
}

@Composable
private fun DrawerLoadMoreRow(loadingMore: Boolean, onLoadMore: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        TextButton(onClick = onLoadMore, enabled = !loadingMore) {
            Text(stringResource(R.string.drawer_load_more))
        }
    }
}

@Composable
private fun DrawerEmptyState(searchQuery: String, isGroup: Boolean, modifier: Modifier = Modifier) {
    val palette = vipiPalette()
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            Icons.Outlined.CollectionsBookmark,
            null,
            tint = palette.secondary,
            modifier = Modifier.size(36.dp),
        )
        Text(
            text =
                if (searchQuery.isNotEmpty())
                    stringResource(R.string.drawer_search_empty, searchQuery)
                else stringResource(R.string.drawer_empty_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = palette.ink,
            textAlign = TextAlign.Center,
        )
        if (searchQuery.isEmpty()) {
            Text(
                text =
                    stringResource(
                        if (isGroup) R.string.drawer_empty_detail_group
                        else R.string.drawer_empty_detail_direct
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}
