package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.CollabJsonValue
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64

/**
 * Canonical inner plaintext sealed inside a pairwise Signal message on `POST /v1/groups/{id}/skdm`.
 *
 * Canonical wire JSON keys (sorted alphabetically on encode):
 * - `"bootstrap_roster_zlib"` (optional standard Base64 string; omitted when null)
 * - `"distribution_id"` (lowercase canonical UUID; MUST equal `"group_id"`)
 * - `"group_id"` (lowercase canonical UUID)
 * - `"key_generation"` (integer `>= 1`)
 * - `"kind"` (`"group-v2-skdm"`)
 * - `"sender_device_id"` (lowercase canonical UUID)
 * - `"sender_id"` (lowercase canonical UUID)
 * - `"skdm_b64"` (non-empty standard Base64 of `SenderKeyDistributionMessage` bytes)
 */
data class GroupV2SKDMPayload(
    val groupId: String,
    val distributionId: String = groupId,
    val senderId: String,
    val senderDeviceId: String,
    val keyGeneration: Int,
    val skdmB64: String,
    val bootstrapRosterZlib: String? = null,
) {
    /** Validates every invariant and returns canonical UTF-8 JSON string. */
    fun encodeJson(): String {
        val canonicalGroupId = canonicalizeStrictUuid(groupId, "group_id")
        val canonicalDistributionId = canonicalizeStrictUuid(distributionId, "distribution_id")
        if (canonicalDistributionId != canonicalGroupId) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.DISTRIBUTION_ID_MISMATCH,
                "distribution_id must equal group_id",
            )
        }
        val canonicalSenderId = canonicalizeStrictUuid(senderId, "sender_id")
        val canonicalSenderDeviceId = canonicalizeStrictUuid(senderDeviceId, "sender_device_id")
        if (keyGeneration < 1) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_KEY_GENERATION,
                "key_generation must be >= 1, got $keyGeneration",
            )
        }
        validateStrictBase64(skdmB64, GroupsV2ValidationError.INVALID_SKDM, "skdm_b64")
        if (bootstrapRosterZlib != null) {
            validateStrictBase64(
                bootstrapRosterZlib,
                GroupsV2ValidationError.INVALID_BOOTSTRAP_ROSTER,
                "bootstrap_roster_zlib",
            )
        }

        val map = LinkedHashMap<String, CollabJsonValue>(8)
        if (bootstrapRosterZlib != null) {
            map["bootstrap_roster_zlib"] = CollabJsonValue.Str(bootstrapRosterZlib)
        }
        map["distribution_id"] = CollabJsonValue.Str(canonicalDistributionId)
        map["group_id"] = CollabJsonValue.Str(canonicalGroupId)
        map["key_generation"] = CollabJsonValue.IntNum(keyGeneration.toLong())
        map["kind"] = CollabJsonValue.Str(WIRE_KIND)
        map["sender_device_id"] = CollabJsonValue.Str(canonicalSenderDeviceId)
        map["sender_id"] = CollabJsonValue.Str(canonicalSenderId)
        map["skdm_b64"] = CollabJsonValue.Str(skdmB64)
        return CollabJsonValue.Obj(map).toCanonicalJson()
    }

    /** Validates every invariant and returns canonical UTF-8 JSON bytes. */
    fun encode(): ByteArray = encodeJson().toByteArray(Charsets.UTF_8)

    /** Decodes and returns the raw `SenderKeyDistributionMessage` bytes. */
    fun skdmBytes(): ByteArray =
        validateStrictBase64(skdmB64, GroupsV2ValidationError.INVALID_SKDM, "skdm_b64")

    /** Decodes and returns the optional raw zlib `BootstrapRosterPacket` bytes, if present. */
    fun bootstrapRosterZlibBytes(): ByteArray? = bootstrapRosterZlib?.let {
        validateStrictBase64(
            it,
            GroupsV2ValidationError.INVALID_BOOTSTRAP_ROSTER,
            "bootstrap_roster_zlib",
        )
    }

    companion object {
        const val WIRE_KIND = "group-v2-skdm"

        fun decode(bytes: ByteArray): GroupV2SKDMPayload =
            decodeJson(decodeStrictUtf8(bytes, "SKDM payload"))

        fun decodeJson(json: String): GroupV2SKDMPayload {
            val obj =
                CollabJsonValue.parse(json) as? CollabJsonValue.Obj
                    ?: throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_JSON,
                        "Expected JSON object for GroupV2SKDMPayload",
                    )

            val kind = requireStringField(obj, "kind")
            if (kind != WIRE_KIND) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_KIND,
                    "Expected kind '$WIRE_KIND', got '$kind'",
                )
            }
            val groupId = canonicalizeStrictUuid(requireStringField(obj, "group_id"), "group_id")
            val distributionId =
                canonicalizeStrictUuid(
                    requireStringField(obj, "distribution_id"),
                    "distribution_id",
                )
            if (distributionId != groupId) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.DISTRIBUTION_ID_MISMATCH,
                    "distribution_id '$distributionId' does not match group_id '$groupId'",
                )
            }
            val senderId = canonicalizeStrictUuid(requireStringField(obj, "sender_id"), "sender_id")
            val senderDeviceId =
                canonicalizeStrictUuid(
                    requireStringField(obj, "sender_device_id"),
                    "sender_device_id",
                )
            val keyGenerationLong = requireIntNumField(obj, "key_generation")
            if (keyGenerationLong < 1L || keyGenerationLong > Int.MAX_VALUE.toLong()) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_KEY_GENERATION,
                    "key_generation out of range: $keyGenerationLong",
                )
            }
            val skdmB64 = requireStringField(obj, "skdm_b64")
            validateStrictBase64(skdmB64, GroupsV2ValidationError.INVALID_SKDM, "skdm_b64")

            val bootstrapRaw = obj.entries["bootstrap_roster_zlib"]
            val bootstrapZlib =
                when (bootstrapRaw) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str -> {
                        validateStrictBase64(
                            bootstrapRaw.value,
                            GroupsV2ValidationError.INVALID_BOOTSTRAP_ROSTER,
                            "bootstrap_roster_zlib",
                        )
                        bootstrapRaw.value
                    }
                    else ->
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_BOOTSTRAP_ROSTER,
                            "bootstrap_roster_zlib must be a base64 string or null",
                        )
                }

            return GroupV2SKDMPayload(
                groupId = groupId,
                distributionId = distributionId,
                senderId = senderId,
                senderDeviceId = senderDeviceId,
                keyGeneration = keyGenerationLong.toInt(),
                skdmB64 = skdmB64,
                bootstrapRosterZlib = bootstrapZlib,
            )
        }
    }
}

/**
 * Canonical inner plaintext encrypted inside `GroupCipher.encrypt` on `POST
 * /v1/groups/{id}/broadcast` for `kind == "message"`.
 *
 * Canonical wire JSON keys (sorted alphabetically on encode; absent optional fields omitted):
 * - `"attachment"` (optional `AttachmentManifest` JSON object or 1..4 object array)
 * - `"call_me"` (optional raw JSON object)
 * - `"chat_features"` (optional raw JSON object matching v1 `MessageJournal`)
 * - `"collab_obj"` (optional raw JSON object)
 * - `"created_at_ms"` (Int64 `>= 0`)
 * - `"epoch"` (Int `>= 0`)
 * - `"etiquette"` (optional raw JSON object matching `EtiquettePayload`)
 * - `"group_id"` (lowercase canonical UUID)
 * - `"kind"` (`"group-v2-message"`)
 * - `"membership_revision"` (Int `>= 1`)
 * - `"message_id"` (lowercase canonical UUID)
 * - `"notification_sound"` (optional raw JSON object matching `CustomSoundManifest`)
 * - `"payment_profile"` (optional raw JSON object)
 * - `"payment_request"` (optional raw JSON object)
 * - `"sender_device_id"` (lowercase canonical UUID)
 * - `"sender_id"` (lowercase canonical UUID)
 * - `"text"` (String; may be empty only if at least one known v1.1 optional payload field is
 *   present)
 *
 * Forward-compatibility wire contract:
 * - Unknown extra JSON keys on `GroupV2SKDMPayload` and `GroupV2BroadcastPayload` are safely
 *   ignored on decode (and omitted on canonical re-encode).
 * - Future v1.2+ broadcast extensions MUST always supply a non-empty human-readable fallback `text`
 *   (or a known v1.1 structured field); an empty `text` with only unknown extension keys
 *   deterministically fails closed with [GroupsV2ValidationError.EMPTY_CONTENT] identically across
 *   Kotlin and Swift so v1.1 clients never render empty ghost bubbles.
 */
data class GroupV2BroadcastPayload(
    val messageId: String,
    val groupId: String,
    val senderId: String,
    val senderDeviceId: String,
    val epoch: Int,
    val membershipRevision: Int,
    val createdAtMs: Long,
    val text: String,
    val attachmentJson: String? = null,
    val chatFeaturesJson: String? = null,
    val collabObjJson: String? = null,
    val paymentProfileJson: String? = null,
    val paymentRequestJson: String? = null,
    val callMeJson: String? = null,
    val etiquetteJson: String? = null,
    val notificationSoundJson: String? = null,
) {
    /** Validates every invariant and returns canonical UTF-8 JSON string. */
    fun encodeJson(): String {
        val canonicalMessageId = canonicalizeStrictUuid(messageId, "message_id")
        val canonicalGroupId = canonicalizeStrictUuid(groupId, "group_id")
        val canonicalSenderId = canonicalizeStrictUuid(senderId, "sender_id")
        val canonicalSenderDeviceId = canonicalizeStrictUuid(senderDeviceId, "sender_device_id")
        if (epoch < 0) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_EPOCH,
                "epoch must be >= 0, got $epoch",
            )
        }
        if (membershipRevision < 1) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_REVISION,
                "membership_revision must be >= 1, got $membershipRevision",
            )
        }
        if (createdAtMs < 0L) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_TIMESTAMP,
                "created_at_ms must be >= 0, got $createdAtMs",
            )
        }

        val attachmentVal = attachmentJson?.let { parseAttachmentJson(it) }
        val chatFeaturesVal = chatFeaturesJson?.let { parseRequiredJsonObject(it, "chat_features") }
        val collabObjVal = collabObjJson?.let { parseRequiredJsonObject(it, "collab_obj") }
        val paymentProfileVal = paymentProfileJson?.let {
            parseRequiredJsonObject(it, "payment_profile")
        }
        val paymentRequestVal = paymentRequestJson?.let {
            parseRequiredJsonObject(it, "payment_request")
        }
        val callMeVal = callMeJson?.let { parseRequiredJsonObject(it, "call_me") }
        val etiquetteVal = etiquetteJson?.let { parseRequiredJsonObject(it, "etiquette") }
        val notificationSoundVal = notificationSoundJson?.let {
            parseRequiredJsonObject(it, "notification_sound")
        }

        if (
            text.isEmpty() &&
                attachmentVal == null &&
                chatFeaturesVal == null &&
                collabObjVal == null &&
                paymentProfileVal == null &&
                paymentRequestVal == null &&
                callMeVal == null
        ) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.EMPTY_CONTENT,
                "Broadcast message must contain non-empty text or at least one structured payload",
            )
        }

        val map = LinkedHashMap<String, CollabJsonValue>(18)
        if (attachmentVal != null) map["attachment"] = attachmentVal
        if (callMeVal != null) map["call_me"] = callMeVal
        if (chatFeaturesVal != null) map["chat_features"] = chatFeaturesVal
        if (collabObjVal != null) map["collab_obj"] = collabObjVal
        map["created_at_ms"] = CollabJsonValue.IntNum(createdAtMs)
        map["epoch"] = CollabJsonValue.IntNum(epoch.toLong())
        if (etiquetteVal != null) map["etiquette"] = etiquetteVal
        map["group_id"] = CollabJsonValue.Str(canonicalGroupId)
        map["kind"] = CollabJsonValue.Str(WIRE_KIND)
        map["membership_revision"] = CollabJsonValue.IntNum(membershipRevision.toLong())
        map["message_id"] = CollabJsonValue.Str(canonicalMessageId)
        if (notificationSoundVal != null) map["notification_sound"] = notificationSoundVal
        if (paymentProfileVal != null) map["payment_profile"] = paymentProfileVal
        if (paymentRequestVal != null) map["payment_request"] = paymentRequestVal
        map["sender_device_id"] = CollabJsonValue.Str(canonicalSenderDeviceId)
        map["sender_id"] = CollabJsonValue.Str(canonicalSenderId)
        map["text"] = CollabJsonValue.Str(text)
        return CollabJsonValue.Obj(map).toCanonicalJson()
    }

    /** Validates every invariant and returns canonical UTF-8 JSON bytes. */
    fun encode(): ByteArray = encodeJson().toByteArray(Charsets.UTF_8)

    companion object {
        const val WIRE_KIND = "group-v2-message"

        fun decode(bytes: ByteArray): GroupV2BroadcastPayload =
            decodeJson(decodeStrictUtf8(bytes, "broadcast payload"))

        fun decodeJson(json: String): GroupV2BroadcastPayload {
            val obj =
                CollabJsonValue.parse(json) as? CollabJsonValue.Obj
                    ?: throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_JSON,
                        "Expected JSON object for GroupV2BroadcastPayload",
                    )

            val kind = requireStringField(obj, "kind")
            if (kind != WIRE_KIND) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_KIND,
                    "Expected kind '$WIRE_KIND', got '$kind'",
                )
            }
            val messageId =
                canonicalizeStrictUuid(requireStringField(obj, "message_id"), "message_id")
            val groupId = canonicalizeStrictUuid(requireStringField(obj, "group_id"), "group_id")
            val senderId = canonicalizeStrictUuid(requireStringField(obj, "sender_id"), "sender_id")
            val senderDeviceId =
                canonicalizeStrictUuid(
                    requireStringField(obj, "sender_device_id"),
                    "sender_device_id",
                )

            val epochLong = requireIntNumField(obj, "epoch")
            if (epochLong < 0L || epochLong > Int.MAX_VALUE.toLong()) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_EPOCH,
                    "epoch out of range: $epochLong",
                )
            }
            val revLong = requireIntNumField(obj, "membership_revision")
            if (revLong < 1L || revLong > Int.MAX_VALUE.toLong()) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_REVISION,
                    "membership_revision out of range: $revLong",
                )
            }
            val createdAtMs = requireIntNumField(obj, "created_at_ms")
            if (createdAtMs < 0L) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_TIMESTAMP,
                    "created_at_ms must be >= 0, got $createdAtMs",
                )
            }
            val text = requireStringField(obj, "text")

            val attachment = extractOptionalAttachment(obj.entries["attachment"])?.toCanonicalJson()
            val chatFeatures =
                extractOptionalObject(obj.entries["chat_features"], "chat_features")
                    ?.toCanonicalJson()
            val collabObj =
                extractOptionalObject(obj.entries["collab_obj"], "collab_obj")?.toCanonicalJson()
            val paymentProfile =
                extractOptionalObject(obj.entries["payment_profile"], "payment_profile")
                    ?.toCanonicalJson()
            val paymentRequest =
                extractOptionalObject(obj.entries["payment_request"], "payment_request")
                    ?.toCanonicalJson()
            val callMe = extractOptionalObject(obj.entries["call_me"], "call_me")?.toCanonicalJson()
            val etiquette =
                extractOptionalObject(obj.entries["etiquette"], "etiquette")?.toCanonicalJson()
            val notificationSound =
                extractOptionalObject(obj.entries["notification_sound"], "notification_sound")
                    ?.toCanonicalJson()

            if (
                text.isEmpty() &&
                    attachment == null &&
                    chatFeatures == null &&
                    collabObj == null &&
                    paymentProfile == null &&
                    paymentRequest == null &&
                    callMe == null
            ) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.EMPTY_CONTENT,
                    "Broadcast message must contain non-empty text or at least one structured payload",
                )
            }

            return GroupV2BroadcastPayload(
                messageId = messageId,
                groupId = groupId,
                senderId = senderId,
                senderDeviceId = senderDeviceId,
                epoch = epochLong.toInt(),
                membershipRevision = revLong.toInt(),
                createdAtMs = createdAtMs,
                text = text,
                attachmentJson = attachment,
                chatFeaturesJson = chatFeatures,
                collabObjJson = collabObj,
                paymentProfileJson = paymentProfile,
                paymentRequestJson = paymentRequest,
                callMeJson = callMe,
                etiquetteJson = etiquette,
                notificationSoundJson = notificationSound,
            )
        }
    }
}

private fun decodeStrictUtf8(bytes: ByteArray, label: String): String {
    if (bytes.isEmpty()) {
        throw GroupsV2ValidationException(GroupsV2ValidationError.INVALID_JSON, "Empty $label")
    }
    return try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (ex: CharacterCodingException) {
        throw GroupsV2ValidationException(
            GroupsV2ValidationError.INVALID_JSON,
            "Invalid UTF-8 in $label: ${ex.message}",
        )
    }
}

private fun requireStringField(obj: CollabJsonValue.Obj, key: String): String {
    val value = obj.entries[key]
    if (value !is CollabJsonValue.Str) {
        throw GroupsV2ValidationException(
            GroupsV2ValidationError.INVALID_JSON,
            "Missing or non-string field '$key'",
        )
    }
    return value.value
}

private fun requireIntNumField(obj: CollabJsonValue.Obj, key: String): Long {
    val value = obj.entries[key]
    if (value !is CollabJsonValue.IntNum) {
        throw GroupsV2ValidationException(
            GroupsV2ValidationError.INVALID_JSON,
            "Missing or non-integer field '$key'",
        )
    }
    return value.value
}

private fun canonicalizeStrictUuid(raw: String, field: String): String {
    if (raw.length != 36) {
        throw GroupsV2ValidationException(
            GroupsV2ValidationError.INVALID_UUID,
            "Invalid UUID length for '$field'",
        )
    }
    val out = CharArray(36)
    for (i in 0 until 36) {
        val ch = raw[i]
        if (i == 8 || i == 13 || i == 18 || i == 23) {
            if (ch != '-') {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_UUID,
                    "Invalid UUID delimiter for '$field'",
                )
            }
            out[i] = '-'
        } else {
            val lower =
                when (ch) {
                    in '0'..'9',
                    in 'a'..'f' -> ch
                    in 'A'..'F' -> (ch.code + 32).toChar()
                    else ->
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_UUID,
                            "Invalid UUID hex character for '$field'",
                        )
                }
            out[i] = lower
        }
    }
    return String(out)
}

private fun validateStrictBase64(
    raw: String,
    error: GroupsV2ValidationError,
    field: String,
): ByteArray {
    if (raw.isEmpty() || raw.length % 4 != 0) {
        throw GroupsV2ValidationException(error, "Invalid base64 '$field'")
    }
    for (ch in raw) {
        val ok =
            ch in 'A'..'Z' ||
                ch in 'a'..'z' ||
                ch in '0'..'9' ||
                ch == '+' ||
                ch == '/' ||
                ch == '='
        if (!ok) {
            throw GroupsV2ValidationException(error, "Invalid base64 character in '$field'")
        }
    }
    val decoded =
        try {
            Base64.getDecoder().decode(raw)
        } catch (_: IllegalArgumentException) {
            throw GroupsV2ValidationException(error, "Malformed base64 '$field'")
        }
    if (decoded.isEmpty()) {
        throw GroupsV2ValidationException(error, "Empty decoded base64 '$field'")
    }
    return decoded
}

private fun parseRequiredJsonObject(rawJson: String, field: String): CollabJsonValue.Obj =
    CollabJsonValue.parse(rawJson) as? CollabJsonValue.Obj
        ?: throw GroupsV2ValidationException(
            GroupsV2ValidationError.INVALID_JSON,
            "Field '$field' must be a valid JSON object",
        )

private fun parseAttachmentJson(rawJson: String): CollabJsonValue {
    val parsed =
        CollabJsonValue.parse(rawJson)
            ?: throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_JSON,
                "Field 'attachment' must be valid JSON",
            )
    return validateAttachmentValue(parsed)
}

private fun extractOptionalObject(value: CollabJsonValue?, field: String): CollabJsonValue.Obj? =
    when (value) {
        null,
        CollabJsonValue.Null -> null
        is CollabJsonValue.Obj -> value
        else ->
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_JSON,
                "Field '$field' must be a JSON object or null",
            )
    }

private fun extractOptionalAttachment(value: CollabJsonValue?): CollabJsonValue? =
    when (value) {
        null,
        CollabJsonValue.Null -> null
        else -> validateAttachmentValue(value)
    }

private fun validateAttachmentValue(value: CollabJsonValue): CollabJsonValue =
    when (value) {
        is CollabJsonValue.Obj -> value
        is CollabJsonValue.Arr -> {
            if (
                value.items.isEmpty() ||
                    value.items.size > GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE ||
                    value.items.any { it !is CollabJsonValue.Obj }
            ) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_JSON,
                    "Field 'attachment' array must contain 1..${GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE} JSON objects",
                )
            }
            value
        }
        else ->
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_JSON,
                "Field 'attachment' must be a JSON object or non-empty array of JSON objects",
            )
    }
