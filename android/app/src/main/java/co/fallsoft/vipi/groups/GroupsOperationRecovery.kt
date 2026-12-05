package co.fallsoft.vipi.groups

import java.util.UUID
import org.json.JSONObject

/**
 * Capture this WITH the original journal before dispatch. Never reconstruct its device from a later
 * login/roster, or its control from newly encrypted bytes. Older pending records without this
 * descriptor remain frozen/retry-only.
 */
internal class PreparedGroupOperation
private constructor(val group: UUID, val request: UUID, val body: String) {
    val expectedEpoch: Int
        get() = JSONObject(body).strictInt("expected_epoch")

    val originalDevice: UUID
        get() = JSONObject(body).uuid("original_device_id")

    fun json() =
        JSONObject()
            .put("version", 1)
            .put("group_id", group.toString())
            .put("request_id", request.toString())
            .put("body", body)

    fun resolution(response: JSONObject): GroupOperationResolution {
        require(response.uuid("group_id") == group && response.uuid("request_id") == request) {
            "Group recovery response belongs to another operation"
        }
        return when (response.getString("status")) {
            "cancelled" -> {
                require(
                    response.strictInt("expected_epoch") == expectedEpoch && !response.has("result")
                )
                GroupOperationResolution.Cancelled(this, response.toString())
            }
            "admitted" ->
                GroupOperationResolution.Admitted(
                    this,
                    response.getJSONObject("result").toString(),
                    response.toString(),
                )
            else ->
                error("Unrecognized group recovery response; preserve the original pending journal")
        }
    }

    companion object {
        private val needs =
            mapOf(
                "rename" to setOf("title"),
                "invite" to setOf("target_id"),
                "accept" to setOf("invite_id"),
                "decline" to setOf("invite_id"),
                "cancel-invite" to setOf("invite_id"),
                "role" to setOf("target_id", "role"),
                "remove" to setOf("target_id"),
                "leave" to emptySet(),
                "control" to emptySet(),
            )

        private fun validFieldSet(action: String, fieldKeys: Set<String>): Boolean =
            when (action) {
                "rename" -> fieldKeys == setOf("title") || fieldKeys == setOf("encrypted_title")
                "invite" ->
                    fieldKeys == setOf("target_id") ||
                        fieldKeys == setOf("target_id", "encrypted_title")
                else -> needs[action] == fieldKeys
            }

        fun capture(
            group: UUID,
            request: UUID,
            action: String,
            expectedEpoch: Int,
            originalDevice: UUID,
            fields: Map<String, String> = emptyMap(),
            originalControl: GroupFanout? = null,
        ): PreparedGroupOperation {
            require(expectedEpoch > 0 && action in needs && validFieldSet(action, fields.keys)) {
                "Incomplete original group operation descriptor"
            }
            fields["title"]?.let {
                require(
                    it.codePointCount(0, it.length) in 1..80 &&
                        it.isNotBlank() &&
                        it.none(Char::isISOControl)
                )
            }
            fields["encrypted_title"]?.let {
                val decoded = java.util.Base64.getDecoder().decode(it)
                val maxBytes = if (action == "rename") 2048 else 65_536
                require(decoded.size in 28..maxBytes) { "Invalid encrypted group title payload" }
            }
            fields["role"]?.let { GroupRole.parse(it) }
            fields.filterKeys { it.endsWith("_id") }.values.forEach(UUID::fromString)
            val body =
                JSONObject(fields)
                    .put("action", action)
                    .put("expected_epoch", expectedEpoch)
                    .put("original_device_id", originalDevice.toString())
            originalControl?.let {
                require(
                    action in setOf("control", "role", "remove", "leave", "rename") &&
                        it.group == group &&
                        it.epoch == expectedEpoch
                )
                if (action == "control") require(it.message == request)
                val wire = JSONObject(it.body)
                require(wire.uuid("id") == it.message && wire.strictInt("epoch") == expectedEpoch)
                require(action == "control" || !wire.has("invited_user_id"))
                body.put("control", wire)
            }
            require(action != "control" || originalControl != null)
            return PreparedGroupOperation(group, request, body.toString())
        }

        fun parse(value: JSONObject): PreparedGroupOperation {
            require(
                value.keys().asSequence().toSet() ==
                    setOf("version", "group_id", "request_id", "body") &&
                    value.strictInt("version") == 1
            )
            val group = value.uuid("group_id")
            val request = value.uuid("request_id")
            val raw = value.getString("body")
            val body = JSONObject(raw)
            val action = body.getString("action")
            require(action in needs)
            val reserved = setOf("action", "expected_epoch", "original_device_id", "control")
            val fields =
                body.keys().asSequence().filter { it !in reserved }.associateWith(body::getString)
            require(validFieldSet(action, fields.keys))
            val control =
                body.optJSONObject("control")?.let {
                    GroupFanout(group, it.uuid("id"), it.strictInt("epoch"), it.toString())
                }
            capture(
                group,
                request,
                action,
                body.strictInt("expected_epoch"),
                body.uuid("original_device_id"),
                fields,
                control,
            )
            return PreparedGroupOperation(
                group,
                request,
                raw,
            ) // Preserve the original body, including ciphertext bytes.
        }
    }
}

/**
 * A cancellation RECEIPT still requires explicit people review and an atomic archive of the
 * original journal/fanout before a new request may be prepared. An admission reconciles its saved
 * original outcome; never current roster. These types deliberately provide no implicit discard or
 * ratchet rollback.
 */
internal sealed interface GroupOperationResolution {
    val original: PreparedGroupOperation
    val receipt: String

    data class Cancelled(
        override val original: PreparedGroupOperation,
        override val receipt: String,
    ) : GroupOperationResolution

    data class Admitted(
        override val original: PreparedGroupOperation,
        val originalResult: String,
        override val receipt: String,
    ) : GroupOperationResolution
}
