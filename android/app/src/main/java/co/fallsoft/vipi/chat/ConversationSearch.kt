package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.immersion.BilingualSearchMatcher
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.PhotoVisionCache
import co.fallsoft.vipi.immersion.PhotoVisionKind
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.VoiceTranscriptCache
import java.util.UUID

/** Offline match category surfaced as a subtle badge on in-chat search hits. */
internal enum class SearchMatchSource {
    TEXT,
    TRANSLATION,
    PHOTO_LABEL,
    PHOTO_OCR,
    LINK_PREVIEW,
    LINK_SERVICE,
    VOICE_TRANSCRIPT,
}

/** Single offline in-chat search hit with jump target and match provenance. */
internal data class ConversationSearchHit(
    val messageId: UUID,
    val timestampMs: Long,
    val senderId: UUID?,
    val excerpt: String,
    val source: SearchMatchSource,
    val matchDetail: String? = null,
)

/**
 * Strictly offline in-chat search matching original message text, bilingual translations, cached
 * [PhotoVisionCache] object labels & OCR text, [VoiceTranscriptCache] captions, [LinkSnapshot]
 * titles/hosts, and [SmartLinkClassifier] service names (`spotify`, `youtube`, `maps`, etc.).
 */
internal object ConversationSearch {
    internal data class MessageSearchSignals(
        val textCandidates: List<String?>,
        val translationCandidates: List<String?>,
        val photoObjectLabels: List<String>,
        val photoOcrTexts: List<String>,
        val linkPreviewCandidates: List<String>,
        val linkServiceCandidates: List<String>,
        val voiceTranscripts: List<String>,
    ) {
        fun allCandidates(): List<String?> = buildList {
            addAll(textCandidates)
            addAll(translationCandidates)
            addAll(photoObjectLabels)
            addAll(photoOcrTexts)
            addAll(linkPreviewCandidates)
            addAll(linkServiceCandidates)
            addAll(voiceTranscripts)
        }
    }

    internal data class AttachmentSignals(
        val objectLabels: List<String> = emptyList(),
        val ocrTexts: List<String> = emptyList(),
        val voiceTranscripts: List<String> = emptyList(),
    )

    fun readAttachmentSignals(
        vault: VaultStore?,
        attachments: List<AttachmentManifest>,
    ): AttachmentSignals {
        if (vault == null || attachments.isEmpty()) return AttachmentSignals()
        return vault.transaction { readAttachmentSignalsInTransaction(vault, attachments) }
    }

    fun readAttachmentSignalsInTransaction(
        vault: VaultStore,
        attachments: List<AttachmentManifest>,
    ): AttachmentSignals {
        if (attachments.isEmpty()) return AttachmentSignals()
        val objectLabels = mutableListOf<String>()
        val ocrTexts = mutableListOf<String>()
        val voiceTranscripts = mutableListOf<String>()
        for (attachment in attachments) {
            when (attachment.kind) {
                AttachmentKind.PHOTO -> {
                    PhotoVisionCache.readInTransaction(vault, attachment.id.toString())
                        ?.tags
                        .orEmpty()
                        .forEach { tag ->
                            when (tag.kind) {
                                PhotoVisionKind.OBJECT -> objectLabels += tag.label
                                PhotoVisionKind.TEXT -> ocrTexts += tag.label
                            }
                        }
                }
                AttachmentKind.VOICE -> {
                    VoiceTranscriptCache.readInTransaction(vault, attachment.id.toString())
                        ?.fullText
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { voiceTranscripts += it }
                }
                else -> Unit
            }
        }
        return AttachmentSignals(objectLabels, ocrTexts, voiceTranscripts)
    }

    fun collectSignals(
        text: String,
        preview: LinkSnapshot?,
        cachedByOriginal: Map<String, List<FullMessageTranslation>>,
        liveTranslation: FullMessageTranslation?,
        attachmentSignals: AttachmentSignals,
    ): MessageSearchSignals {
        val translationCandidates = buildList {
            for (entry in cachedByOriginal[text].orEmpty()) {
                appendTranslation(this, entry)
            }
            if (liveTranslation != null) appendTranslation(this, liveTranslation)
        }
        val linkPreviewCandidates = buildList {
            if (preview != null) {
                if (preview.title.isNotBlank()) add(preview.title)
                if (preview.host.isNotBlank()) add(preview.host)
                if (preview.url.isNotBlank()) add(preview.url)
            }
        }
        val classifiedLinks =
            SmartLinkClassifier.extractLinks(
                text = text,
                snapshotUrl = preview?.url,
                snapshotTitle = preview?.title,
            )
        val linkServiceCandidates = buildList {
            for (link in classifiedLinks) {
                add(link.serviceLabel)
                add(link.host)
                add(link.title)
                add(link.bucket.wire)
                link.subtype?.let { add(it) }
            }
        }
        return MessageSearchSignals(
            textCandidates = listOf(text),
            translationCandidates = translationCandidates,
            photoObjectLabels = attachmentSignals.objectLabels,
            photoOcrTexts = attachmentSignals.ocrTexts,
            linkPreviewCandidates = linkPreviewCandidates,
            linkServiceCandidates = linkServiceCandidates,
            voiceTranscripts = attachmentSignals.voiceTranscripts,
        )
    }

    fun matchSource(
        query: String,
        signals: MessageSearchSignals,
    ): Pair<SearchMatchSource, String?>? {
        if (BilingualSearchMatcher.normalize(query).isEmpty()) return null
        if (!BilingualSearchMatcher.matches(query, signals.allCandidates())) return null
        return when {
            BilingualSearchMatcher.matches(query, signals.textCandidates) ->
                SearchMatchSource.TEXT to null
            BilingualSearchMatcher.matches(query, signals.translationCandidates) ->
                SearchMatchSource.TRANSLATION to null
            BilingualSearchMatcher.matches(query, signals.photoObjectLabels) ->
                SearchMatchSource.PHOTO_LABEL to
                    signals.photoObjectLabels.firstOrNull {
                        BilingualSearchMatcher.matches(query, it)
                    }
            BilingualSearchMatcher.matches(query, signals.photoOcrTexts) ->
                SearchMatchSource.PHOTO_OCR to
                    signals.photoOcrTexts.firstOrNull { BilingualSearchMatcher.matches(query, it) }
            BilingualSearchMatcher.matches(query, signals.linkPreviewCandidates) ->
                SearchMatchSource.LINK_PREVIEW to
                    signals.linkPreviewCandidates.firstOrNull {
                        BilingualSearchMatcher.matches(query, it)
                    }
            BilingualSearchMatcher.matches(query, signals.linkServiceCandidates) ->
                SearchMatchSource.LINK_SERVICE to
                    signals.linkServiceCandidates.firstOrNull {
                        BilingualSearchMatcher.matches(query, it)
                    }
            BilingualSearchMatcher.matches(query, signals.voiceTranscripts) ->
                SearchMatchSource.VOICE_TRANSCRIPT to
                    signals.voiceTranscripts.firstOrNull {
                        BilingualSearchMatcher.matches(query, it)
                    }
            else -> SearchMatchSource.TEXT to null
        }
    }

    fun searchDirectMessages(
        vault: VaultStore?,
        query: String,
        messages: List<ChatItem>,
        selfAccountId: UUID?,
        peer: UUID,
        liveTranslation: ((String, String) -> FullMessageTranslation?)? = null,
    ): List<ConversationSearchHit> {
        if (BilingualSearchMatcher.normalize(query).isEmpty()) return emptyList()
        val (cached, attachmentsByMsg) =
            if (vault != null) {
                vault.transaction {
                    val translations = LocalMessageSearch.readCachedTranslationsInTransaction(vault)
                    val perMessage = LinkedHashMap<UUID, AttachmentSignals>()
                    for (item in messages) {
                        if (item.attachments.isNotEmpty()) {
                            perMessage[item.id] =
                                readAttachmentSignalsInTransaction(vault, item.attachments)
                        }
                    }
                    translations to perMessage
                }
            } else {
                emptyMap<String, List<FullMessageTranslation>>() to
                    emptyMap<UUID, AttachmentSignals>()
            }
        val hits = mutableListOf<ConversationSearchHit>()
        for (item in messages.asReversed()) {
            val signals =
                collectSignals(
                    text = item.text,
                    preview = item.features.preview,
                    cachedByOriginal = cached,
                    liveTranslation = liveTranslation?.invoke(item.id.toString(), item.text),
                    attachmentSignals = attachmentsByMsg[item.id] ?: AttachmentSignals(),
                )
            val (source, detail) = matchSource(query, signals) ?: continue
            hits +=
                ConversationSearchHit(
                    messageId = item.id,
                    timestampMs = item.createdAt,
                    senderId = if (item.outgoing) selfAccountId else peer,
                    excerpt = SavedMessageRecord.truncateExcerpt(item.text, 140),
                    source = source,
                    matchDetail = detail,
                )
        }
        return hits
    }

    fun searchGroupMessages(
        vault: VaultStore?,
        query: String,
        messages: List<GroupMessage>,
        liveTranslation: ((String, String) -> FullMessageTranslation?)? = null,
    ): List<ConversationSearchHit> {
        if (BilingualSearchMatcher.normalize(query).isEmpty()) return emptyList()
        val cached = LocalMessageSearch.readCachedTranslationsByOriginal(vault)
        val hits = mutableListOf<ConversationSearchHit>()
        for (message in messages.asReversed()) {
            if (message.delivery == GroupDelivery.WITHHELD || message.features.reaction != null) {
                continue
            }
            val signals =
                collectSignals(
                    text = message.text,
                    preview = message.features.preview,
                    cachedByOriginal = cached,
                    liveTranslation = liveTranslation?.invoke(message.renderID, message.text),
                    attachmentSignals = AttachmentSignals(),
                )
            val (source, detail) = matchSource(query, signals) ?: continue
            hits +=
                ConversationSearchHit(
                    messageId = message.id,
                    timestampMs = message.createdAt,
                    senderId = message.sender,
                    excerpt = SavedMessageRecord.truncateExcerpt(message.text, 140),
                    source = source,
                    matchDetail = detail,
                )
        }
        return hits
    }

    private fun appendTranslation(out: MutableList<String?>, entry: FullMessageTranslation) {
        out += entry.practiceText
        out += entry.meaningText
        out += entry.practiceReading
        for (word in entry.words.orEmpty()) {
            out += word.source
            out += word.target
            out += word.reading
        }
    }
}
