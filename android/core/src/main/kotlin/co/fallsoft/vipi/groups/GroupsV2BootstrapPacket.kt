package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.Locale
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Compact raw or zlib-compressed canonical full-roster + `title_key` bootstrap packet for newly
 * joining or reinstalled members, strictly verified against [GroupsV2RosterHash].
 */
data class BootstrapRosterPacket(
    val version: Int = VERSION,
    val groupId: String,
    val epoch: Int,
    val revision: Int,
    val keyGeneration: Int,
    val maxMembers: Int = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
    val rosterHash: String,
    val members: List<GroupsV2Member>,
    val titleKeyB64: String? = null,
) {
    fun toRoster(): GroupsV2Roster =
        GroupsV2Roster(
            groupId = groupId.trim().lowercase(Locale.ROOT),
            epoch = epoch,
            revision = revision,
            members = members.sortedBy { it.canonicalUserId },
            maxMembers = maxMembers,
        )

    fun encodeRaw(): ByteArray {
        val sortedMembers = members.sortedBy { it.canonicalUserId }
        val root =
            CollabJsonValue.Obj(
                mapOf(
                    "epoch" to CollabJsonValue.IntNum(epoch.toLong()),
                    "group_id" to CollabJsonValue.Str(groupId.trim().lowercase(Locale.ROOT)),
                    "key_generation" to CollabJsonValue.IntNum(keyGeneration.toLong()),
                    "max_members" to CollabJsonValue.IntNum(maxMembers.toLong()),
                    "members" to
                        CollabJsonValue.Arr(
                            sortedMembers.map {
                                CollabJsonValue.Obj(
                                    mapOf(
                                        "role" to CollabJsonValue.Str(it.role.wire),
                                        "user_id" to CollabJsonValue.Str(it.canonicalUserId),
                                    )
                                )
                            }
                        ),
                    "revision" to CollabJsonValue.IntNum(revision.toLong()),
                    "roster_hash" to CollabJsonValue.Str(rosterHash),
                    "title_key_b64" to
                        (titleKeyB64?.let { CollabJsonValue.Str(it) } ?: CollabJsonValue.Null),
                    "version" to CollabJsonValue.IntNum(version.toLong()),
                )
            )
        return root.toCanonicalJson().toByteArray(Charsets.UTF_8)
    }

    fun encodeZlib(): ByteArray {
        val raw = encodeRaw()
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        return try {
            deflater.setInput(raw)
            deflater.finish()
            val out = ByteArrayOutputStream(raw.size)
            val buf = ByteArray(4096)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    companion object {
        const val VERSION = 2
        const val MAX_DECOMPRESSED_BYTES = 262_144

        /**
         * Decodes either raw UTF-8 JSON (starts with `'{'`) or RFC-1950 zlib bytes and verifies
         * `roster_hash`.
         */
        fun decodeAndVerify(payload: ByteArray): BootstrapRosterPacket {
            if (payload.isEmpty()) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_JSON,
                    "Empty bootstrap packet",
                )
            }
            val rawBytes =
                if (payload[0] == '{'.code.toByte()) {
                    if (payload.size > MAX_DECOMPRESSED_BYTES) {
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_COMPRESSION,
                            "Raw bootstrap packet exceeds $MAX_DECOMPRESSED_BYTES bytes",
                        )
                    }
                    payload
                } else {
                    inflateZlibBounded(payload)
                }
            val obj =
                CollabJsonValue.parse(rawBytes.toString(Charsets.UTF_8)) as? CollabJsonValue.Obj
                    ?: throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_JSON,
                        "Malformed bootstrap JSON",
                    )

            val version = requireExactInt(obj, "version")
            if (version != VERSION) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.UNSUPPORTED_VERSION,
                    "Unsupported version $version",
                )
            }
            val groupId =
                obj.entries["group_id"]?.asStringOrNull()?.trim()?.lowercase(Locale.ROOT)
                    ?: throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_JSON,
                        "Missing group_id",
                    )
            val epoch = requireExactInt(obj, "epoch")
            val revision = requireExactInt(obj, "revision")
            val keyGen = requireExactInt(obj, "key_generation")
            val maxMembers =
                when (val rawMax = obj.entries["max_members"]) {
                    null,
                    CollabJsonValue.Null -> GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT
                    is CollabJsonValue.IntNum -> {
                        if (rawMax.value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                            throw GroupsV2ValidationException(
                                GroupsV2ValidationError.INVALID_JSON,
                                "max_members out of Int range",
                            )
                        }
                        rawMax.value.toInt()
                    }
                    else ->
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_JSON,
                            "max_members must be an integer",
                        )
                }
            val rosterHash =
                obj.entries["roster_hash"]?.asStringOrNull()
                    ?: throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_JSON,
                        "Missing roster_hash",
                    )
            val titleKey =
                when (val rawTitleKey = obj.entries["title_key_b64"]) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str -> {
                        validateTitleKeyB64(rawTitleKey.value)
                        rawTitleKey.value
                    }
                    else ->
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_JSON,
                            "title_key_b64 must be a string or null",
                        )
                }
            if (!GroupsV2Policy.isValidMemberLimit(maxMembers)) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.GROUP_CAPACITY_EXCEEDED,
                    "Invalid max_members $maxMembers",
                )
            }
            val membersArr =
                obj.entries["members"] as? CollabJsonValue.Arr
                    ?: throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_ROSTER,
                        "Missing members",
                    )
            if (membersArr.items.isEmpty() || membersArr.items.size > maxMembers) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.GROUP_CAPACITY_EXCEEDED,
                    "Member count out of range",
                )
            }

            val seen = HashSet<String>(membersArr.items.size)
            val members = ArrayList<GroupsV2Member>(membersArr.items.size)
            var ownerCount = 0
            for (item in membersArr.items) {
                val m =
                    item as? CollabJsonValue.Obj
                        ?: throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_ROSTER,
                            "Malformed member",
                        )
                val uid =
                    m.entries["user_id"]?.asStringOrNull()?.trim()?.lowercase(Locale.ROOT)
                        ?: throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_ROSTER,
                            "Missing user_id",
                        )
                val role =
                    m.entries["role"]?.asStringOrNull()?.let(GroupsV2Role::fromWire)
                        ?: throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_ROSTER,
                            "Invalid role",
                        )
                if (uid.isEmpty() || !seen.add(uid)) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_ROSTER,
                        "Duplicate member '$uid'",
                    )
                }
                if (role == GroupsV2Role.OWNER) ownerCount++
                members.add(GroupsV2Member(uid, role))
            }
            if (ownerCount != 1) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_ROSTER,
                    "Expected 1 owner",
                )
            }

            val computedHash = GroupsV2RosterHash.compute(groupId, revision, members)
            if (computedHash != rosterHash) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.ROSTER_HASH_MISMATCH,
                    "Bootstrap roster_hash verification failed",
                )
            }

            return BootstrapRosterPacket(
                version = version,
                groupId = groupId,
                epoch = epoch,
                revision = revision,
                keyGeneration = keyGen,
                maxMembers = maxMembers,
                rosterHash = rosterHash,
                members = members.sortedBy { it.canonicalUserId },
                titleKeyB64 = titleKey,
            )
        }

        private fun requireExactInt(obj: CollabJsonValue.Obj, key: String): Int {
            val value = obj.entries[key]
            if (value !is CollabJsonValue.IntNum || value.value !in Int.MIN_VALUE..Int.MAX_VALUE) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_JSON,
                    "Missing or non-integer $key",
                )
            }
            return value.value.toInt()
        }

        private fun inflateZlibBounded(compressed: ByteArray): ByteArray {
            val inflater = Inflater()
            return try {
                inflater.setInput(compressed)
                val out = ByteArrayOutputStream(minOf(compressed.size * 4, 8192))
                val buf = ByteArray(4096)
                var total = 0
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) {
                            throw GroupsV2ValidationException(
                                GroupsV2ValidationError.INVALID_COMPRESSION,
                                "Truncated or malformed zlib stream",
                            )
                        }
                    } else {
                        total += count
                        if (total > MAX_DECOMPRESSED_BYTES) {
                            throw GroupsV2ValidationException(
                                GroupsV2ValidationError.INVALID_COMPRESSION,
                                "Decompressed bootstrap packet exceeds $MAX_DECOMPRESSED_BYTES bytes",
                            )
                        }
                        out.write(buf, 0, count)
                    }
                }
                out.toByteArray()
            } catch (ex: DataFormatException) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_COMPRESSION,
                    "Invalid zlib stream: ${ex.message}",
                )
            } finally {
                inflater.end()
            }
        }
    }
}

internal fun validateTitleKeyB64(b64: String) {
    val decoded =
        try {
            Base64.getDecoder().decode(b64)
        } catch (_: IllegalArgumentException) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_TITLE_KEY,
                "Invalid base64 title_key_b64",
            )
        }
    if (decoded.size != CompactGroupControl.TITLE_KEY_BYTES) {
        throw GroupsV2ValidationException(
            GroupsV2ValidationError.INVALID_TITLE_KEY,
            "title_key_b64 must decode to ${CompactGroupControl.TITLE_KEY_BYTES} bytes, got ${decoded.size}",
        )
    }
}
