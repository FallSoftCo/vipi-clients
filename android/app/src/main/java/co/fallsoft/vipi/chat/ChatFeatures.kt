package co.fallsoft.vipi.chat

import android.graphics.BitmapFactory
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.icu.text.BreakIterator
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.groups.optNonNullString
import co.fallsoft.vipi.groups.uuid
import co.fallsoft.vipi.media.CallSignalPayload
import java.util.Base64
import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

internal data class MessageQuote(
    val message: UUID,
    val sender: UUID,
    val kind: String,
    val excerpt: String,
) {
    fun json() =
        JSONObject()
            .put("message_id", message)
            .put("sender_id", sender)
            .put("kind", kind)
            .put("excerpt", excerpt)
}

internal data class LinkSnapshot(
    val url: String,
    val title: String,
    val thumbnail: String? = null,
) {
    val host
        get() = url.toHttpUrlOrNull()?.host.orEmpty()

    fun json() =
        JSONObject().put("url", url).put("title", title).also {
            if (thumbnail != null) it.put("thumbnail_jpeg", thumbnail)
        }
}

internal data class MessageReaction(
    val message: UUID,
    val sender: UUID,
    val sequence: Int,
    val emoji: String?,
) {
    fun json() =
        JSONObject()
            .put("message_id", message)
            .put("target_sender_id", sender)
            .put("sequence", sequence)
            .put("emoji", emoji ?: JSONObject.NULL)
}

internal data class ChatFeatures(
    val reply: MessageQuote? = null,
    val preview: LinkSnapshot? = null,
    val reaction: MessageReaction? = null,
    val collabObj: CollabWireObject? = null,
    val callMe: CallMePayload? = null,
    val paymentRequest: PaymentRequestPayload? = null,
    val callSignal: CallSignalPayload? = null,
    val etiquette: EtiquettePayload? = null,
    val ignoredReactionEvent: Boolean = false,
) {
    val isNonTimelineEvent: Boolean
        get() =
            reaction != null ||
                ignoredReactionEvent ||
                callSignal != null ||
                (collabObj != null && collabObj.op == CollabOp.PATCH && paymentRequest == null) ||
                (callMe != null && callMe.action != CallMeAction.REQUEST)

    fun write(o: JSONObject) {
        if (this == EMPTY) return
        if (reply != null || preview != null || reaction != null) {
            val fields = JSONObject().put("version", 1)
            reply?.let { fields.put("reply", it.json()) }
            preview?.let { fields.put("link_preview", it.json()) }
            reaction?.let { fields.put("reaction", it.json()) }
            o.put("chat_features", fields)
        }
        collabObj?.let { o.put(CollabWireObject.FIELD_NAME, VipiCollabStore.toJson(it)) }
        callMe?.let { o.put(CallMePayload.FIELD_NAME, CallMeStore.toJson(it)) }
        paymentRequest?.let {
            o.put(
                PaymentRequestPayload.FIELD_NAME,
                PeerPaymentProfileStore.paymentRequestToJson(it),
            )
        }
        callSignal?.let { o.put(CallSignalPayload.FIELD_NAME, JSONObject(it.encodeJson())) }
        etiquette?.let { o.put(EtiquettePayload.FIELD_NAME, JSONObject(it.toCanonicalJson())) }
        if (ignoredReactionEvent) o.put("ignored_reaction_event", true)
    }

    /**
     * Allow room for Signal framing/padding. Preserve the composed message even when a card will
     * not fit.
     */
    fun writeWire(o: JSONObject) {
        write(o)
        if (preview != null && o.toString().toByteArray().size > 62_000) {
            copy(preview = preview.copy(thumbnail = null)).write(o)
            if (o.toString().toByteArray().size > 62_000) {
                o.remove("chat_features")
                copy(preview = null).write(o)
            }
        }
        if (collabObj != null && o.toString().toByteArray().size > 62_000) {
            o.remove(CollabWireObject.FIELD_NAME)
        }
    }

    companion object {
        val EMPTY = ChatFeatures()
        const val EVENT_BODY = "Reaction"
        private val kinds = setOf("text", "photo", "voice", "video")
        private val urlPattern = Regex("""https://[^\s<>"']+""", RegexOption.IGNORE_CASE)

        fun links(text: String): Sequence<String> =
            urlPattern
                .findAll(text)
                .map { match ->
                    var link = match.value.trimEnd('.', ',', '!', ';')
                    while (
                        link.endsWith(')') && link.count { it == ')' } > link.count { it == '(' }
                    ) link = link.dropLast(1)
                    while (
                        link.endsWith(']') && link.count { it == ']' } > link.count { it == '[' }
                    ) link = link.dropLast(1)
                    link
                }
                .filter { safeLink(it) != null }

        fun safeLink(url: String) =
            url.toHttpUrlOrNull()?.takeIf {
                url.toByteArray().size <= 2048 &&
                    it.isHttps &&
                    it.encodedUsername.isEmpty() &&
                    it.encodedPassword.isEmpty() &&
                    url.substringAfter("://")
                        .substringBefore('/')
                        .substringBefore('?')
                        .substringBefore('#')
                        .contains('@')
                        .not() &&
                    it.port == 443 &&
                    it.host.contains('.') &&
                    !it.host.endsWith('.') &&
                    listOf(
                            ".local",
                            ".localhost",
                            ".localdomain",
                            ".internal",
                            ".corp",
                            ".lan",
                            ".home",
                            ".home.arpa",
                            ".test",
                            ".onion",
                            ".arpa",
                        )
                        .none(it.host::endsWith) &&
                    !it.host.all { c -> c.isDigit() || c == '.' } &&
                    it.host.substringAfterLast('.').any(Char::isLetter) &&
                    !it.host.contains(':') &&
                    url.none(Char::isISOControl)
            }

        fun snippet(text: String): String = buildString {
            var bytes = 0
            val iter = text.codePoints().iterator()
            while (iter.hasNext()) {
                val s = String(Character.toChars(iter.nextInt()))
                bytes += s.toByteArray().size
                if (bytes > 512) break
                append(s)
            }
        }

        fun validEmoji(s: String): Boolean {
            if (s.isBlank() || s.toByteArray().size > 64 || s.any(Char::isISOControl)) return false
            return runCatching {
                    val iter = BreakIterator.getCharacterInstance().apply { setText(s) }
                    if (iter.next() != s.length) return@runCatching false
                    s.codePoints().anyMatch { cp ->
                        cp == 0x20e3 ||
                            cp > 127 && UCharacter.hasBinaryProperty(cp, UProperty.EMOJI)
                    }
                }
                .getOrDefault(false)
        }

        fun thumbnail(value: String?): String? {
            if (value == null || value.length !in 4..10924) return null
            return runCatching {
                val bytes = Base64.getDecoder().decode(value)
                require(bytes.size <= 8192)
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                require(
                    options.outMimeType == "image/jpeg" &&
                        options.outWidth in 1..512 &&
                        options.outHeight in 1..512
                )
                value
            }
                .getOrNull()
        }

        private fun parseReaction(f: JSONObject, text: String): MessageReaction? = runCatching {
            val r = f.getJSONObject("reaction")
            require(
                f.keys().asSequence().toSet() == setOf("version", "reaction") &&
                    text == EVENT_BODY &&
                    r.has("emoji")
            )
            val seq =
                (r.get("sequence") as? Int)?.takeIf { it > 0 } ?: error("Invalid reaction sequence")
            val emoji =
                if (r.isNull("emoji")) null
                else (r.get("emoji") as String).also { require(validEmoji(it)) }
            MessageReaction(r.uuid("message_id"), r.uuid("target_sender_id"), seq, emoji)
        }
            .getOrNull()

        private fun parseEtiquetteField(
            o: JSONObject,
            transportSilent: Boolean = o.optBoolean("silent", false),
        ): EtiquettePayload? {
            if (!o.has(EtiquettePayload.FIELD_NAME) || o.isNull(EtiquettePayload.FIELD_NAME)) {
                return null
            }
            val rawStr =
                when (val raw = o.opt(EtiquettePayload.FIELD_NAME)) {
                    is JSONObject -> raw.toString()
                    is String -> raw
                    else -> return null
                }
            val createdAtMs =
                o.optLong("createdAt", 0L).takeIf { it > 0L }
                    ?: o.optJSONObject("envelope")?.optLong("createdAt", 0L)?.takeIf { it > 0L }
                    ?: o.optLong("created_at_ms", 0L).takeIf { it > 0L }
                    ?: 0L
            return EtiquettePayload.decodeWire(
                    json = rawStr,
                    createdAtMs = createdAtMs,
                    transportSilent = transportSilent || o.optBoolean("silent", false),
                )
                .payload
        }

        fun parse(
            o: JSONObject,
            text: String,
            transportSilent: Boolean = o.optBoolean("silent", false),
        ): ChatFeatures {
            val collabObj = runCatching {
                if (o.has(CollabWireObject.FIELD_NAME) && !o.isNull(CollabWireObject.FIELD_NAME))
                    VipiCollabStore.parseJson(o.opt(CollabWireObject.FIELD_NAME))
                else null
            }
                .getOrNull()
            val callMe = runCatching {
                if (o.has(CallMePayload.FIELD_NAME) && !o.isNull(CallMePayload.FIELD_NAME))
                    CallMeStore.parseJson(o.opt(CallMePayload.FIELD_NAME))
                else null
            }
                .getOrNull()
            val paymentRequest = runCatching {
                if (
                    o.has(PaymentRequestPayload.FIELD_NAME) &&
                        !o.isNull(PaymentRequestPayload.FIELD_NAME)
                )
                    PeerPaymentProfileStore.parsePaymentRequestJson(
                        o.opt(PaymentRequestPayload.FIELD_NAME)
                    )
                else null
            }
                .getOrNull()
            val callSignal = runCatching {
                if (
                    o.has(CallSignalPayload.FIELD_NAME) && !o.isNull(CallSignalPayload.FIELD_NAME)
                ) {
                    val rawSignal = o.opt(CallSignalPayload.FIELD_NAME)
                    val rawStr =
                        when (rawSignal) {
                            is JSONObject -> rawSignal.toString()
                            is String -> rawSignal
                            else -> null
                        }
                    rawStr?.let(CallSignalPayload::parseJson)
                } else null
            }
                .getOrNull()
            val etiquette = parseEtiquetteField(o, transportSilent)
            val f = o.optJSONObject("chat_features")
            val ignoredReaction = o.optBoolean("ignored_reaction_event", false)
            if (f == null || f.opt("version") != 1) {
                return if (
                    collabObj == null &&
                        callMe == null &&
                        paymentRequest == null &&
                        callSignal == null &&
                        etiquette == null &&
                        !ignoredReaction
                )
                    EMPTY
                else
                    ChatFeatures(
                        collabObj = collabObj,
                        callMe = callMe,
                        paymentRequest = paymentRequest,
                        callSignal = callSignal,
                        etiquette = etiquette,
                        ignoredReactionEvent = ignoredReaction,
                    )
            }
            if (f.has("reaction")) {
                val parsedReaction = parseReaction(f, text)
                return if (parsedReaction != null) {
                    ChatFeatures(reaction = parsedReaction)
                } else if (text == EVENT_BODY) {
                    ChatFeatures(ignoredReactionEvent = true)
                } else {
                    ChatFeatures(
                        collabObj = collabObj,
                        callMe = callMe,
                        paymentRequest = paymentRequest,
                        callSignal = callSignal,
                        etiquette = etiquette,
                    )
                }
            }
            val quote =
                f.optJSONObject("reply")?.let { q ->
                    runCatching {
                        val excerpt = q.get("excerpt") as String
                        val kind = q.getString("kind")
                        require(
                            kind in kinds &&
                                excerpt.isNotBlank() &&
                                excerpt.toByteArray().size <= 512
                        )
                        MessageQuote(q.uuid("message_id"), q.uuid("sender_id"), kind, excerpt)
                    }
                        .getOrNull()
                }
            val link =
                f.optJSONObject("link_preview")?.let { l ->
                    runCatching {
                        val url = l.getString("url")
                        val title = l.get("title") as String
                        require(
                            title.isNotBlank() &&
                                title.none(Char::isISOControl) &&
                                title.toByteArray().size <= 512 &&
                                url in links(text)
                        )
                        LinkSnapshot(
                            url,
                            title,
                            thumbnail(
                                l.optNonNullString("thumbnail_jpeg")?.takeIf(String::isNotEmpty)
                            ),
                        )
                    }
                        .getOrNull()
                }
            return ChatFeatures(
                reply = quote,
                preview = link,
                collabObj = collabObj,
                callMe = callMe,
                paymentRequest = paymentRequest,
                callSignal = callSignal,
                etiquette = etiquette,
            )
        }
    }
}
