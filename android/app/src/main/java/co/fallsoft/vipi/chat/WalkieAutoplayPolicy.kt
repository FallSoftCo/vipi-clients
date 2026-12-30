package co.fallsoft.vipi.chat

import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import java.util.UUID

/**
 * Distinguishes live Walkie messages from regular Voice Messages and governs safe foreground
 * autoplay:
 * - Incoming **Walkies** (`VOICE_WALKIE_PLACEHOLDER` + single `AttachmentKind.VOICE` attachment)
 *   automatically autoplay live when received in the foreground, subject to active voice call,
 *   Alone Time Sanctuary, silent-message, block/request, and deduplication gates.
 * - Regular **Voice Messages** (`"Voice message"`, localized equivalents, blank, or captioned)
 *   always remain **tap-to-play**.
 */
internal object WalkieAutoplayPolicy {
    fun isWalkieVoiceMessage(text: String, attachments: List<AttachmentManifest>): Boolean =
        attachments.singleOrNull()?.kind == AttachmentKind.VOICE &&
            text.trim() == WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER

    fun shouldAutoplayIncomingWalkie(
        text: String,
        attachments: List<AttachmentManifest>,
        isOutgoing: Boolean,
        isForeground: Boolean,
        isVoiceCallActive: Boolean,
        isSanctuaryBlocked: Boolean,
        isMessageRequest: Boolean,
        isBlocked: Boolean,
        isSilent: Boolean,
        messageId: UUID,
        playedIds: Set<UUID>,
    ): Boolean {
        if (!isWalkieVoiceMessage(text, attachments)) return false
        if (isOutgoing || !isForeground) return false
        if (isVoiceCallActive || isSanctuaryBlocked || isSilent) return false
        if (isMessageRequest || isBlocked) return false
        return messageId !in playedIds
    }
}

/** Bounded deduplicator preventing an incoming walkie ID from ever autoplaying twice. */
internal class WalkieAutoplayDeduplicator(private val maxEntries: Int = 512) {
    private val played = LinkedHashSet<UUID>()

    fun hasPlayed(id: UUID): Boolean = synchronized(played) { id in played }

    fun markPlayed(id: UUID): Boolean =
        synchronized(played) {
            if (!played.add(id)) return false
            while (played.size > maxEntries) {
                val oldest = played.iterator()
                if (oldest.hasNext()) {
                    oldest.next()
                    oldest.remove()
                }
            }
            true
        }

    fun snapshot(): Set<UUID> = synchronized(played) { played.toSet() }

    fun clear() = synchronized(played) { played.clear() }
}
