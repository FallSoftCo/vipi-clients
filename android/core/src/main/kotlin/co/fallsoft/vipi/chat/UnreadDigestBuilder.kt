package co.fallsoft.vipi.chat

/** Minimal message projection used by [UnreadDigestBuilder] (pure JVM, zero LLM). */
data class UnreadDigestMessage(
    val messageId: String,
    val text: String,
    val isOutgoing: Boolean,
    val isReplyToYou: Boolean = false,
    val snapshotUrl: String? = null,
    val snapshotTitle: String? = null,
    val photoCount: Int = 0,
    val voiceNoteCount: Int = 0,
)

/** Deterministic highlight categories surfaced in the collapsible "Catch me up" unread card. */
enum class DigestCategory {
    REPLIES_TO_YOU,
    LINKS_AND_PLACES,
    PHOTOS,
    VOICE_NOTES,
}

/**
 * One tappable summary row inside [UnreadDigest] jumping straight to its earliest unread target.
 */
data class UnreadDigestRow(
    val category: DigestCategory,
    val count: Int,
    val firstMessageId: String,
    val previewHint: String? = null,
)

/** Deterministic zero-LLM summary for an unread slice of `>= 15` incoming messages. */
data class UnreadDigest(
    val totalUnread: Int,
    val firstUnreadMessageId: String,
    val rows: List<UnreadDigestRow>,
) {
    val hasHighlights: Boolean
        get() = rows.isNotEmpty()
}

/**
 * Builds a deterministic, zero-LLM "Catch me up" digest for 1:1 and Group unread bursts (`>= 15`
 * unread incoming messages). Extracts exact counts and chronological first-jump targets for Replies
 * to you, Shared links & places (via [SmartLinkClassifier]), Photos, and Voice notes.
 */
object UnreadDigestBuilder {
    const val MIN_UNREAD_FOR_DIGEST = 15

    fun build(
        unreadMessages: List<UnreadDigestMessage>,
        minUnreadCount: Int = MIN_UNREAD_FOR_DIGEST,
    ): UnreadDigest? {
        require(minUnreadCount >= 1) { "minUnreadCount must be >= 1" }
        val incoming = unreadMessages.filter { !it.isOutgoing && it.messageId.isNotBlank() }
        if (incoming.size < minUnreadCount) return null

        var replyCount = 0
        var firstReplyId: String? = null

        var linkCount = 0
        var firstLinkId: String? = null
        var firstLinkHint: String? = null

        var photoCount = 0
        var firstPhotoId: String? = null

        var voiceCount = 0
        var firstVoiceId: String? = null

        for (msg in incoming) {
            if (msg.isReplyToYou) {
                replyCount++
                if (firstReplyId == null) firstReplyId = msg.messageId
            }

            val links =
                SmartLinkClassifier.extractLinks(
                    text = msg.text,
                    snapshotUrl = msg.snapshotUrl,
                    snapshotTitle = msg.snapshotTitle,
                )
            if (links.isNotEmpty()) {
                linkCount += links.size
                if (firstLinkId == null) {
                    firstLinkId = msg.messageId
                    firstLinkHint = links.first().serviceLabel
                }
            }

            if (msg.photoCount > 0) {
                photoCount += msg.photoCount
                if (firstPhotoId == null) firstPhotoId = msg.messageId
            }

            if (msg.voiceNoteCount > 0) {
                voiceCount += msg.voiceNoteCount
                if (firstVoiceId == null) firstVoiceId = msg.messageId
            }
        }

        val rows = buildList {
            if (replyCount > 0 && firstReplyId != null) {
                add(UnreadDigestRow(DigestCategory.REPLIES_TO_YOU, replyCount, firstReplyId))
            }
            if (linkCount > 0 && firstLinkId != null) {
                add(
                    UnreadDigestRow(
                        DigestCategory.LINKS_AND_PLACES,
                        linkCount,
                        firstLinkId,
                        previewHint = firstLinkHint,
                    )
                )
            }
            if (photoCount > 0 && firstPhotoId != null) {
                add(UnreadDigestRow(DigestCategory.PHOTOS, photoCount, firstPhotoId))
            }
            if (voiceCount > 0 && firstVoiceId != null) {
                add(UnreadDigestRow(DigestCategory.VOICE_NOTES, voiceCount, firstVoiceId))
            }
        }

        return UnreadDigest(
            totalUnread = incoming.size,
            firstUnreadMessageId = incoming.first().messageId,
            rows = rows,
        )
    }
}
