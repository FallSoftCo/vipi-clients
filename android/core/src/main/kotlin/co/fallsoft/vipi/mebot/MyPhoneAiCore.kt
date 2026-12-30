package co.fallsoft.vipi.mebot

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorIdentityMode
import java.util.Locale

/** Platform variant identifying which bespoke `"My Phone"` companion character is displayed. */
enum class MyPhoneAiPlatform(val wireValue: String) {
    ANDROID("android"),
    IOS("ios");

    companion object {
        fun fromWire(value: String?): MyPhoneAiPlatform? = entries.firstOrNull {
            it.wireValue == value
        }
    }
}

/** Species and wardrobe part spec matching `qa/protocol/my-phone-ai-vectors-v1.json`. */
data class MyPhoneAiCharacterSpec(val speciesId: String, val parts: Map<String, String>) {
    fun toMirrorIdentity(
        revision: Long = 1L,
        mode: MirrorIdentityMode = MirrorIdentityMode.AVATAR,
    ): MirrorIdentityDescriptor =
        MirrorIdentityDescriptor(
            revision = revision,
            mode = mode,
            speciesId = speciesId,
            parts = LinkedHashMap(parts),
        )
}

/**
 * Canonical bespoke phone companion characters — distinct per OS (`tree_frog` on Android,
 * `snow_leopard` on iOS) and resolved directly against `core-pack-v3` with zero fallback slots.
 */
object MyPhoneAiCharacterProfile {
    const val PEER_ID = "my-phone-local-ai"

    val android: MyPhoneAiCharacterSpec =
        MyPhoneAiCharacterSpec(
            speciesId = "tree_frog",
            parts =
                linkedMapOf(
                    "glasses" to "glasses_round",
                    "outfit_base" to "hoodie_cozy",
                    "outfit_outer" to "crossbody_messenger",
                    "bottoms" to "jeans_cuffed",
                    "shoes" to "chunky_sneakers",
                    "prop_hand" to "open_book",
                ),
        )

    val ios: MyPhoneAiCharacterSpec =
        MyPhoneAiCharacterSpec(
            speciesId = "snow_leopard",
            parts =
                linkedMapOf(
                    "glasses" to "glasses_round",
                    "outfit_base" to "cozy_cardigan",
                    "outfit_outer" to "turtleneck_blazer",
                    "bottoms" to "wide_trousers",
                    "shoes" to "sneakers_canvas",
                    "prop_hand" to "open_book",
                ),
        )

    fun forPlatform(platform: MyPhoneAiPlatform): MyPhoneAiCharacterSpec =
        when (platform) {
            MyPhoneAiPlatform.ANDROID -> android
            MyPhoneAiPlatform.IOS -> ios
        }

    fun current(): MyPhoneAiCharacterSpec = android
}

/** Availability state for the device's built-in local AI model backing `"My Phone"`. */
enum class MyPhoneAiAvailability(val wireValue: String) {
    AVAILABLE("available"),
    DOWNLOADABLE("downloadable"),
    DOWNLOADING("downloading"),
    MODEL_NOT_READY("model_not_ready"),
    APPLE_INTELLIGENCE_DISABLED("apple_intelligence_disabled"),
    UNAVAILABLE("unavailable");

    val showsInInbox: Boolean
        get() =
            this == AVAILABLE ||
                this == DOWNLOADABLE ||
                this == DOWNLOADING ||
                this == MODEL_NOT_READY

    val canSendMessage: Boolean
        get() = this == AVAILABLE

    val canStartDownload: Boolean
        get() = this == DOWNLOADABLE

    val inboxSubtitle: String
        get() =
            when (this) {
                AVAILABLE -> "Stays on this phone"
                DOWNLOADABLE -> "Tap to set up on this phone"
                DOWNLOADING -> "Preparing on this phone…"
                MODEL_NOT_READY -> "Getting ready on this phone…"
                APPLE_INTELLIGENCE_DISABLED -> "Turn on Apple Intelligence in Settings"
                UNAVAILABLE -> "Not supported on this phone"
            }

    val setupMessage: String
        get() =
            when (this) {
                AVAILABLE -> "Replies are created right on this phone and never leave it."
                DOWNLOADABLE -> "Download the on-device model to chat completely offline."
                DOWNLOADING ->
                    "Setting up the on-device model. You can stay here or come back soon."
                MODEL_NOT_READY -> "Your phone is still finishing its local model setup."
                APPLE_INTELLIGENCE_DISABLED ->
                    "Turn on Apple Intelligence in Settings to chat with My Phone."
                UNAVAILABLE -> "This phone doesn't have an on-device language model available."
            }

    companion object {
        fun fromWire(value: String?): MyPhoneAiAvailability =
            entries.firstOrNull { it.wireValue == value } ?: UNAVAILABLE
    }
}

/** Author role of a persisted `"My Phone"` message. */
enum class MyPhoneAiRole(val wireValue: String) {
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun fromWire(value: String?): MyPhoneAiRole? = entries.firstOrNull { it.wireValue == value }
    }
}

/** Single local message stored inside the encrypted `"My Phone"` thread. */
data class MyPhoneAiMessage(
    val id: String,
    val role: MyPhoneAiRole,
    val text: String,
    val timestampMs: Long,
)

/** Classified non-UI-leaking failure kinds returned by the local on-device model. */
enum class MyPhoneAiFailureKind {
    CONTEXT_WINDOW_EXCEEDED,
    BUSY_OR_RATE_LIMITED,
    BATTERY_QUOTA,
    BACKGROUND_BLOCKED,
    UNSUPPORTED_LANGUAGE,
    SAFETY_REFUSAL,
    NOT_READY,
    CANCELLED,
    UNAVAILABLE,
    OTHER;

    fun userNotice(): String? =
        when (this) {
            CANCELLED -> null
            CONTEXT_WINDOW_EXCEEDED ->
                "That message was a bit too long for this phone. Try sending a shorter note."
            BUSY_OR_RATE_LIMITED ->
                "Your phone is busy right now. Try sending that again in a moment."
            BATTERY_QUOTA -> "Your phone paused local replies to save battery. Try again in a bit."
            BACKGROUND_BLOCKED -> "Keep Vipi open while your phone finishes replying."
            UNSUPPORTED_LANGUAGE -> "This phone's local model doesn't support that language yet."
            SAFETY_REFUSAL ->
                "This phone couldn't reply to that message. Try phrasing it another way."
            NOT_READY -> "Your phone is still getting its local model ready."
            UNAVAILABLE -> "This phone's local model isn't available right now."
            OTHER -> "Your phone couldn't finish that reply. Try again."
        }
}

/** Pure, deterministic prompt building, context-window trimming, and search matching policies. */
object MyPhoneAiPromptPolicy {
    const val DEFAULT_DISPLAY_NAME = "My Phone"
    const val MAX_CONTEXT_TURNS = 10
    const val MAX_CONTEXT_CHARS = 6_000
    const val MAX_OUTPUT_TOKENS = 512
    const val MAX_PERSISTED_MESSAGES = 200
    const val SCHEMA_VERSION = 1

    fun buildSystemInstructions(
        knownLanguage: String,
        targetLanguage: String,
        immersionEnabled: Boolean,
    ): String {
        val known = normalizeLanguageCode(knownLanguage) ?: "en"
        val target = normalizeLanguageCode(targetLanguage) ?: known
        val practiceActive = immersionEnabled && target != known
        val languageClause =
            if (practiceActive) {
                "The user is practicing $target (their home language is $known). " +
                    "Reply naturally in $target using clear, everyday phrasing. " +
                    "If the user explicitly asks for help in $known, answer briefly in $known."
            } else {
                "Reply naturally in $known using clear, everyday phrasing."
            }
        return "You are My Phone, a private on-device conversation partner running entirely on the " +
            "user's device with no internet access. Be warm, concise, and helpful. " +
            "Never pretend to be a real human contact and never claim to browse the web. " +
            languageClause
    }

    fun selectContextTurns(
        history: List<MyPhoneAiMessage>,
        maxTurns: Int = MAX_CONTEXT_TURNS,
        maxChars: Int = MAX_CONTEXT_CHARS,
    ): List<MyPhoneAiMessage> {
        if (history.isEmpty() || maxTurns <= 0 || maxChars <= 0) return emptyList()
        val nonBlank = history.filter { it.text.isNotBlank() }
        if (nonBlank.isEmpty()) return emptyList()
        val bounded = if (nonBlank.size > maxTurns) nonBlank.takeLast(maxTurns) else nonBlank
        val selected = ArrayDeque<MyPhoneAiMessage>()
        var totalChars = 0
        for (index in bounded.indices.reversed()) {
            val message = bounded[index]
            val cost = message.text.length
            if (selected.isNotEmpty() && totalChars + cost > maxChars) break
            selected.addFirst(message)
            totalChars += cost
        }
        return selected.toList()
    }

    fun trimOldestTurns(
        turns: List<MyPhoneAiMessage>,
        dropCount: Int = 2,
    ): List<MyPhoneAiMessage> {
        if (turns.isEmpty() || dropCount <= 0) return turns
        return if (turns.size <= dropCount) emptyList() else turns.drop(dropCount)
    }

    fun formatConversationTranscript(
        priorTurns: List<MyPhoneAiMessage>,
        latestUserText: String,
    ): String {
        val cleanedLatest = latestUserText.trim()
        if (priorTurns.isEmpty()) return cleanedLatest
        val sb = StringBuilder()
        for (turn in priorTurns) {
            val roleLabel = if (turn.role == MyPhoneAiRole.USER) "User" else "Assistant"
            sb.append(roleLabel).append(": ").append(turn.text.trim()).append('\n')
        }
        sb.append("User: ").append(cleanedLatest).append('\n')
        sb.append("Assistant:")
        return sb.toString()
    }

    fun matchesSearchQuery(query: String, messages: List<MyPhoneAiMessage>): Boolean {
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return true
        val title = DEFAULT_DISPLAY_NAME.lowercase(Locale.ROOT)
        if (title.contains(trimmed)) return true
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isNotEmpty() && tokens.all { title.contains(it) }) return true
        return messages.any { message ->
            val lower = message.text.lowercase(Locale.ROOT)
            tokens.all { lower.contains(it) }
        }
    }

    fun normalizeLanguageCode(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-') ?: return null
        if (cleaned.isEmpty() || cleaned.length > 16) return null
        return cleaned.takeIf { code -> code.all { it in 'a'..'z' || it in '0'..'9' || it == '-' } }
    }
}

/** Decoded persisted record for the encrypted `"My Phone"` conversation file. */
data class MyPhoneAiThreadRecord(
    val version: Int = MyPhoneAiPromptPolicy.SCHEMA_VERSION,
    val messages: List<MyPhoneAiMessage> = emptyList(),
    val practiceLanguageOverride: String? = null,
)

/** Deterministic pure-JVM JSON codec for `"My Phone"` thread persistence. */
object MyPhoneAiCodec {
    fun encode(record: MyPhoneAiThreadRecord): String {
        val trimmedMessages =
            if (record.messages.size > MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES) {
                record.messages.takeLast(MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES)
            } else {
                record.messages
            }
        val root = linkedMapOf<String, CollabJsonValue>()
        root["version"] = CollabJsonValue.IntNum(MyPhoneAiPromptPolicy.SCHEMA_VERSION.toLong())
        val normalizedOverride =
            MyPhoneAiPromptPolicy.normalizeLanguageCode(record.practiceLanguageOverride)
        if (normalizedOverride != null) {
            root["practiceLanguageOverride"] = CollabJsonValue.Str(normalizedOverride)
        }
        root["messages"] =
            CollabJsonValue.Arr(
                trimmedMessages.map { message ->
                    CollabJsonValue.Obj(
                        linkedMapOf(
                            "id" to CollabJsonValue.Str(message.id),
                            "role" to CollabJsonValue.Str(message.role.wireValue),
                            "text" to CollabJsonValue.Str(message.text),
                            "timestampMs" to CollabJsonValue.IntNum(message.timestampMs),
                        )
                    )
                }
            )
        return CollabJsonValue.Obj(root).toCanonicalJson()
    }

    fun decode(rawJson: String): MyPhoneAiThreadRecord? {
        val root = CollabJsonValue.parse(rawJson) as? CollabJsonValue.Obj ?: return null
        val version = root.entries["version"]?.asLongOrNull()?.toInt() ?: return null
        if (version != MyPhoneAiPromptPolicy.SCHEMA_VERSION) return null
        val override =
            MyPhoneAiPromptPolicy.normalizeLanguageCode(
                root.entries["practiceLanguageOverride"]?.asStringOrNull()
            )
        val rawMessages = root.entries["messages"] as? CollabJsonValue.Arr ?: return null
        val parsedMessages = ArrayList<MyPhoneAiMessage>(rawMessages.items.size)
        for (item in rawMessages.items) {
            val obj = item as? CollabJsonValue.Obj ?: return null
            val id = obj.entries["id"]?.asStringOrNull()?.takeIf { it.isNotBlank() } ?: return null
            val role = MyPhoneAiRole.fromWire(obj.entries["role"]?.asStringOrNull()) ?: return null
            val text = obj.entries["text"]?.asStringOrNull() ?: return null
            val ts = obj.entries["timestampMs"]?.asLongOrNull() ?: return null
            parsedMessages.add(
                MyPhoneAiMessage(id = id, role = role, text = text, timestampMs = ts)
            )
        }
        val capped =
            if (parsedMessages.size > MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES) {
                parsedMessages.takeLast(MyPhoneAiPromptPolicy.MAX_PERSISTED_MESSAGES)
            } else {
                parsedMessages
            }
        return MyPhoneAiThreadRecord(
            version = version,
            messages = capped,
            practiceLanguageOverride = override,
        )
    }
}
