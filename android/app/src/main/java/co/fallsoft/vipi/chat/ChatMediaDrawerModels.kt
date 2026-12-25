package co.fallsoft.vipi.chat

import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.ShareTargetCore
import co.fallsoft.vipi.media.formatAttachmentTypeBadge
import java.util.UUID
import org.json.JSONObject

/**
 * Compact pointer-only record stored in `kind = "drawer-index"` (`~200–450 B`). Never embeds raw
 * thumbnail JPEGs, audio bytes, media encryption keys, or full 32 KiB message bodies.
 */
internal data class DrawerEntry(
    val key: String,
    val bucket: DrawerBucket,
    val messageId: UUID,
    val itemIndex: Int,
    val timestampMs: Long,
    val outgoing: Boolean,
    val senderId: UUID?,
    val url: String? = null,
    val host: String? = null,
    val serviceLabel: String? = null,
    val subtype: String? = null,
    val title: String? = null,
    val snippet: String? = null,
    val hasSnapshotTitle: Boolean = false,
    val attachmentId: UUID? = null,
    val attachmentKind: String? = null,
    val durationMs: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
) {
    val isAttachment: Boolean
        get() = attachmentId != null

    fun encode(): ByteArray =
        JSONObject()
            .put("v", 1)
            .put("b", bucket.wire)
            .put("m", messageId.toString())
            .put("i", itemIndex)
            .put("t", timestampMs)
            .put("o", outgoing)
            .also { o ->
                senderId?.let { o.put("s", it.toString()) }
                url?.let { o.put("u", it) }
                host?.let { o.put("h", it) }
                serviceLabel?.let { o.put("l", it) }
                subtype?.let { o.put("st", it) }
                title?.let { o.put("ti", it) }
                snippet?.let { o.put("sn", it) }
                if (hasSnapshotTitle) o.put("hs", true)
                attachmentId?.let { o.put("a", it.toString()) }
                attachmentKind?.let { o.put("ak", it) }
                durationMs?.let { o.put("d", it) }
                width?.let { o.put("w", it) }
                height?.let { o.put("ht", it) }
            }
            .toString()
            .toByteArray(Charsets.UTF_8)

    companion object {
        fun parse(key: String, bytes: ByteArray): DrawerEntry? = runCatching {
            val o = JSONObject(bytes.toString(Charsets.UTF_8))
            if (o.optInt("v", 0) != 1) return null
            val bucket = DrawerBucket.fromWire(o.optString("b")) ?: return null
            DrawerEntry(
                key = key,
                bucket = bucket,
                messageId = UUID.fromString(o.getString("m")),
                itemIndex = o.optInt("i", 0),
                timestampMs = o.getLong("t"),
                outgoing = o.optBoolean("o", false),
                senderId = o.optString("s").takeIf { it.isNotEmpty() }?.let(UUID::fromString),
                url = o.optString("u").takeIf { it.isNotEmpty() },
                host = o.optString("h").takeIf { it.isNotEmpty() },
                serviceLabel = o.optString("l").takeIf { it.isNotEmpty() },
                subtype = o.optString("st").takeIf { it.isNotEmpty() },
                title = o.optString("ti").takeIf { it.isNotEmpty() },
                snippet = o.optString("sn").takeIf { it.isNotEmpty() },
                hasSnapshotTitle = o.optBoolean("hs", false),
                attachmentId = o.optString("a").takeIf { it.isNotEmpty() }?.let(UUID::fromString),
                attachmentKind = o.optString("ak").takeIf { it.isNotEmpty() },
                durationMs = if (o.has("d") && !o.isNull("d")) o.getLong("d") else null,
                width = if (o.has("w") && !o.isNull("w")) o.getInt("w") else null,
                height = if (o.has("ht") && !o.isNull("ht")) o.getInt("ht") else null,
            )
        }
            .getOrNull()
    }
}

/** Single encrypted summary row per chat (`kind = "drawer-counts"`) for 1-read chip hydration. */
internal data class DrawerCountsState(
    val counts: Map<DrawerBucket, Int> = emptyMap(),
    val backfillCursor: String? = null,
    val backfillComplete: Boolean = false,
) {
    val totalCount: Int
        get() = counts.values.sum()

    fun count(bucket: DrawerBucket): Int = counts[bucket] ?: 0

    val populatedBuckets: List<DrawerBucket>
        get() = DrawerBucket.displayOrder.filter { count(it) > 0 }

    val linkCount: Int
        get() = DrawerBucket.displayOrder.filter { it.isLinkBucket }.sumOf { count(it) }

    fun encode(): ByteArray {
        val countsObj = JSONObject()
        for (bucket in DrawerBucket.displayOrder) {
            val value = count(bucket)
            if (value > 0) countsObj.put(bucket.wire, value)
        }
        return JSONObject()
            .put("v", 1)
            .put("counts", countsObj)
            .put("backfill_complete", backfillComplete)
            .also { o -> backfillCursor?.let { o.put("backfill_cursor", it) } }
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    companion object {
        val EMPTY = DrawerCountsState()

        fun parse(bytes: ByteArray): DrawerCountsState = runCatching {
            val o = JSONObject(bytes.toString(Charsets.UTF_8))
            if (o.optInt("v", 0) != 1) return EMPTY
            val rawCounts = o.optJSONObject("counts")
            val parsed = LinkedHashMap<DrawerBucket, Int>()
            if (rawCounts != null) {
                for (bucket in DrawerBucket.displayOrder) {
                    val n = rawCounts.optInt(bucket.wire, 0)
                    if (n > 0) parsed[bucket] = n
                }
            }
            DrawerCountsState(
                counts = parsed,
                backfillCursor = o.optString("backfill_cursor").takeIf { it.isNotEmpty() },
                backfillComplete = o.optBoolean("backfill_complete", false),
            )
        }
            .getOrDefault(EMPTY)
    }
}

internal data class DrawerPage(
    val entries: List<DrawerEntry>,
    val nextCursors: Map<DrawerBucket, String?>,
    val hasMore: Boolean,
)

internal data class DrawerBackfillChunkResult(
    val state: DrawerCountsState,
    val scannedMessages: Int,
    val addedEntries: Int,
    val complete: Boolean,
    val abortedByPurge: Boolean = false,
)

internal object DrawerEntryExtractor {
    fun extractDirectCandidates(
        messageId: UUID,
        timestampMs: Long,
        outgoing: Boolean,
        senderId: UUID?,
        text: String,
        preview: LinkSnapshot?,
        attachments: List<AttachmentManifest>,
    ): List<DrawerEntry> {
        val out = mutableListOf<DrawerEntry>()
        var itemIndex = 0

        for (attachment in attachments) {
            out +=
                buildDirectAttachmentCandidate(
                    attachment = attachment,
                    messageId = messageId,
                    itemIndex = itemIndex++,
                    timestampMs = timestampMs,
                    outgoing = outgoing,
                    senderId = senderId,
                    text = text,
                )
        }

        val links = SmartLinkClassifier.extractLinks(text, preview?.url, preview?.title)
        for (link in links) {
            out +=
                DrawerEntry(
                    key = "",
                    bucket = link.bucket,
                    messageId = messageId,
                    itemIndex = itemIndex++,
                    timestampMs = timestampMs,
                    outgoing = outgoing,
                    senderId = senderId,
                    url = link.url,
                    host = link.host,
                    serviceLabel = link.serviceLabel,
                    subtype = link.subtype,
                    title = link.title,
                    snippet = SmartLinkClassifier.surroundingSnippet(text, link.url),
                    hasSnapshotTitle = link.hasSnapshotTitle,
                )
        }
        return out
    }

    private fun buildDirectAttachmentCandidate(
        attachment: AttachmentManifest,
        messageId: UUID,
        itemIndex: Int,
        timestampMs: Long,
        outgoing: Boolean,
        senderId: UUID?,
        text: String,
    ): DrawerEntry =
        when (attachment.kind) {
            AttachmentKind.PHOTO -> {
                val caption =
                    text.trim().takeIf { it.isNotEmpty() && it !in generatedPhotoTitles }?.take(120)
                DrawerEntry(
                    key = "",
                    bucket = DrawerBucket.PHOTOS,
                    messageId = messageId,
                    itemIndex = itemIndex,
                    timestampMs = timestampMs,
                    outgoing = outgoing,
                    senderId = senderId,
                    serviceLabel = "Photo",
                    title = caption,
                    snippet = caption,
                    attachmentId = attachment.id,
                    attachmentKind = "photo",
                    width = attachment.width,
                    height = attachment.height,
                )
            }
            AttachmentKind.VIDEO -> {
                val caption =
                    text.trim().takeIf { it.isNotEmpty() && it !in generatedVideoTitles }?.take(120)
                val duration = attachment.durationMillis?.let(SmartLinkClassifier::formatDuration)
                DrawerEntry(
                    key = "",
                    bucket = DrawerBucket.VIDEO,
                    messageId = messageId,
                    itemIndex = itemIndex,
                    timestampMs = timestampMs,
                    outgoing = outgoing,
                    senderId = senderId,
                    serviceLabel = "Video",
                    subtype = duration,
                    title = caption ?: if (duration != null) "Video · $duration" else "Video",
                    snippet = caption,
                    attachmentId = attachment.id,
                    attachmentKind = "video",
                    durationMs = attachment.durationMillis,
                    width = attachment.width,
                    height = attachment.height,
                )
            }
            AttachmentKind.VOICE -> {
                val caption =
                    text.trim().takeIf { it.isNotEmpty() && it !in generatedVoiceTitles }?.take(120)
                DrawerEntry(
                    key = "",
                    bucket = DrawerBucket.VOICE,
                    messageId = messageId,
                    itemIndex = itemIndex,
                    timestampMs = timestampMs,
                    outgoing = outgoing,
                    senderId = senderId,
                    serviceLabel = "Voice note",
                    subtype = attachment.durationMillis?.let(SmartLinkClassifier::formatDuration),
                    title = caption,
                    snippet = caption,
                    attachmentId = attachment.id,
                    attachmentKind = "voice",
                    durationMs = attachment.durationMillis,
                )
            }
            AttachmentKind.FILE -> {
                val safeName = ShareTargetCore.sanitizeFilename(attachment.filename)
                val caption =
                    text
                        .trim()
                        .takeIf {
                            it.isNotEmpty() &&
                                it != "File" &&
                                it != attachment.filename &&
                                it != safeName
                        }
                        ?.take(120)
                DrawerEntry(
                    key = "",
                    bucket = DrawerBucket.ARTICLES,
                    messageId = messageId,
                    itemIndex = itemIndex,
                    timestampMs = timestampMs,
                    outgoing = outgoing,
                    senderId = senderId,
                    serviceLabel = "File",
                    subtype = formatAttachmentTypeBadge(attachment.contentType, safeName),
                    title = safeName,
                    snippet = caption,
                    attachmentId = attachment.id,
                    attachmentKind = "file",
                )
            }
        }

    fun extractGroupCandidates(account: UUID, message: GroupMessage): List<DrawerEntry> {
        val outgoing = message.sender == account
        val out = mutableListOf<DrawerEntry>()
        var itemIndex = 0
        for (attachment in message.attachments) {
            if (attachment.kind == AttachmentKind.FILE) {
                val safeName = ShareTargetCore.sanitizeFilename(attachment.filename)
                val caption =
                    message.text
                        .trim()
                        .takeIf {
                            it.isNotEmpty() &&
                                it != "File" &&
                                it != attachment.filename &&
                                it != safeName
                        }
                        ?.take(120)
                out +=
                    DrawerEntry(
                        key = "",
                        bucket = DrawerBucket.ARTICLES,
                        messageId = message.id,
                        itemIndex = itemIndex++,
                        timestampMs = message.createdAt,
                        outgoing = outgoing,
                        senderId = message.sender,
                        serviceLabel = "File",
                        subtype = formatAttachmentTypeBadge(attachment.contentType, safeName),
                        title = safeName,
                        snippet = caption,
                        attachmentId = attachment.id,
                        attachmentKind = "file",
                    )
            }
        }
        val links =
            SmartLinkClassifier.extractLinks(
                text = message.text,
                snapshotUrl = message.features.preview?.url,
                snapshotTitle = message.features.preview?.title,
            )
        for (link in links) {
            out +=
                DrawerEntry(
                    key = "",
                    bucket = link.bucket,
                    messageId = message.id,
                    itemIndex = itemIndex++,
                    timestampMs = message.createdAt,
                    outgoing = outgoing,
                    senderId = message.sender,
                    url = link.url,
                    host = link.host,
                    serviceLabel = link.serviceLabel,
                    subtype = link.subtype,
                    title = link.title,
                    snippet = SmartLinkClassifier.surroundingSnippet(message.text, link.url),
                    hasSnapshotTitle = link.hasSnapshotTitle,
                )
        }
        return out
    }
}
