package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.chat.parseCanonicalUuid
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cross-platform Floor `+1` Broadcast E2EE v1 codec (`qa/protocol/broadcast-e2ee-v1.json`).
 *
 * Wire format: `Base64(magic("VB1\0") || iv_12B || AES256GCM(key_32B, iv_12B, plaintext_utf8,
 * aad="vipi-broadcast-v1:" + broadcast_id.lowercase()))`
 *
 * Header JSON (per-recipient, sealed via Signal `SealedSender`):
 * `{"v":1,"broadcast_id":"<uuid-lower>","key_b64":"<std-base64-32B-K>","sender_name":"<optional>"}`
 */
object BroadcastE2eeCodec {
    private val MAGIC = byteArrayOf(0x56, 0x42, 0x31, 0x00) // "VB1\0"
    const val MAGIC_BYTES: Int = 4
    const val KEY_BYTES: Int = 32
    const val IV_BYTES: Int = 12
    const val TAG_BYTES: Int = 16
    const val TAG_BITS: Int = 128
    const val MIN_PACKET_BYTES: Int = MAGIC_BYTES + IV_BYTES + TAG_BYTES
    const val HEADER_VERSION: Int = 1
    private const val MAX_SENDER_NAME_GRAPHEMES: Int = 64
    private const val AAD_PREFIX: String = "vipi-broadcast-v1:"
    private val defaultRng = SecureRandom()

    data class DecodedHeader(
        val version: Int,
        val broadcastId: String,
        val keyBytes: ByteArray,
        val senderName: String?,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is DecodedHeader) return false
            return version == other.version &&
                broadcastId == other.broadcastId &&
                keyBytes.contentEquals(other.keyBytes) &&
                senderName == other.senderName
        }

        override fun hashCode(): Int {
            var res = version
            res = 31 * res + broadcastId.hashCode()
            res = 31 * res + keyBytes.contentHashCode()
            res = 31 * res + (senderName?.hashCode() ?: 0)
            return res
        }
    }

    fun aad(broadcastId: String): ByteArray =
        (AAD_PREFIX + broadcastId.lowercase(Locale.ROOT)).toByteArray(Charsets.UTF_8)

    fun generateKey(rng: SecureRandom = defaultRng): ByteArray =
        ByteArray(KEY_BYTES).also(rng::nextBytes)

    fun generateIv(rng: SecureRandom = defaultRng): ByteArray =
        ByteArray(IV_BYTES).also(rng::nextBytes)

    fun encryptBytes(
        plaintextUtf8: String,
        broadcastId: String,
        keyBytes: ByteArray,
        ivBytes: ByteArray = generateIv(),
    ): ByteArray {
        require(keyBytes.size == KEY_BYTES) { "AES-256 broadcast key must be $KEY_BYTES bytes" }
        require(ivBytes.size == IV_BYTES) { "AES-GCM broadcast IV must be $IV_BYTES bytes" }
        val normalizedId = broadcastId.trim().lowercase(Locale.ROOT)
        require(normalizedId.isNotEmpty()) { "broadcast_id must not be blank" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            GCMParameterSpec(TAG_BITS, ivBytes),
        )
        cipher.updateAAD(aad(normalizedId))
        val sealed = cipher.doFinal(plaintextUtf8.toByteArray(Charsets.UTF_8))
        val packet = ByteArray(MAGIC_BYTES + IV_BYTES + sealed.size)
        System.arraycopy(MAGIC, 0, packet, 0, MAGIC_BYTES)
        System.arraycopy(ivBytes, 0, packet, MAGIC_BYTES, IV_BYTES)
        System.arraycopy(sealed, 0, packet, MAGIC_BYTES + IV_BYTES, sealed.size)
        return packet
    }

    fun encryptToBase64(
        plaintextUtf8: String,
        broadcastId: String,
        keyBytes: ByteArray,
        ivBytes: ByteArray = generateIv(),
    ): String =
        Base64.getEncoder()
            .encodeToString(encryptBytes(plaintextUtf8, broadcastId, keyBytes, ivBytes))

    fun decryptBytes(packet: ByteArray, broadcastId: String, keyBytes: ByteArray): String? {
        if (keyBytes.size != KEY_BYTES) return null
        if (packet.size < MIN_PACKET_BYTES) return null
        for (i in 0 until MAGIC_BYTES) {
            if (packet[i] != MAGIC[i]) return null
        }
        val normalizedId = broadcastId.trim().lowercase(Locale.ROOT)
        if (normalizedId.isEmpty()) return null
        val iv = packet.copyOfRange(MAGIC_BYTES, MAGIC_BYTES + IV_BYTES)
        val ciphertextWithTag = packet.copyOfRange(MAGIC_BYTES + IV_BYTES, packet.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(TAG_BITS, iv),
            )
            cipher.updateAAD(aad(normalizedId))
            val clearBytes = cipher.doFinal(ciphertextWithTag)
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(clearBytes))
                .toString()
        } catch (_: Exception) {
            null
        }
    }

    fun decryptFromBase64(
        ciphertextB64: String,
        broadcastId: String,
        keyBytes: ByteArray,
    ): String? {
        val raw = BroadcastsPolicy.decodeStrictBase64(ciphertextB64) ?: return null
        return decryptBytes(raw, broadcastId, keyBytes)
    }

    fun sanitizeSenderName(raw: String?): String? {
        if (raw == null) return null
        val cleaned =
            BroadcastGraphemes.truncate(
                BroadcastGraphemes.sanitizeSingleLine(raw),
                MAX_SENDER_NAME_GRAPHEMES,
            )
        return cleaned.ifEmpty { null }
    }

    fun encodeHeaderJson(
        broadcastId: String,
        keyBytes: ByteArray,
        senderName: String? = null,
    ): String {
        require(keyBytes.size == KEY_BYTES) { "AES-256 broadcast key must be $KEY_BYTES bytes" }
        val normalizedId =
            requireNotNull(parseCanonicalUuid(broadcastId)?.toString()) {
                "Invalid broadcast_id UUID"
            }
        val keyB64 = Base64.getEncoder().encodeToString(keyBytes)
        val safeName = sanitizeSenderName(senderName)
        val entries = LinkedHashMap<String, BroadcastJson>(4)
        entries["v"] = BroadcastJson.IntVal(HEADER_VERSION.toLong())
        entries["broadcast_id"] = BroadcastJson.StrVal(normalizedId)
        entries["key_b64"] = BroadcastJson.StrVal(keyB64)
        if (safeName != null) {
            entries["sender_name"] = BroadcastJson.StrVal(safeName)
        }
        return BroadcastJson.ObjVal(entries).toCanonicalJson()
    }

    fun decodeHeaderJson(rawJson: String, expectedBroadcastId: String): DecodedHeader? {
        val obj = BroadcastJson.parse(rawJson) as? BroadcastJson.ObjVal ?: return null
        val version = obj.entries["v"]?.strictInt() ?: return null
        if (version != HEADER_VERSION) return null
        val rawBid = obj.entries["broadcast_id"]?.strictString() ?: return null
        val cleanBid = parseCanonicalUuid(rawBid)?.toString() ?: return null
        val expectedClean = parseCanonicalUuid(expectedBroadcastId)?.toString() ?: return null
        if (!cleanBid.equals(expectedClean, ignoreCase = true)) return null
        val keyB64 = obj.entries["key_b64"]?.strictString() ?: return null
        val keyBytes = BroadcastsPolicy.decodeStrictBase64(keyB64) ?: return null
        if (keyBytes.size != KEY_BYTES) return null
        val rawSenderName =
            when (val nameVal = obj.entries["sender_name"]) {
                null,
                BroadcastJson.Null -> null
                else -> nameVal.strictString() ?: return null
            }
        return DecodedHeader(
            version = version,
            broadcastId = cleanBid,
            keyBytes = keyBytes,
            senderName = sanitizeSenderName(rawSenderName),
        )
    }
}
