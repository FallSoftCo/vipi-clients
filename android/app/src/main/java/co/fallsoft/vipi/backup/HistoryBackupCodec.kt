package co.fallsoft.vipi.backup

import java.io.*
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.DigestInputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/*
 * HistoryBackupCodec — password-encrypted portable conversation history archive codec (VIPIHST1).
 *
 * Ownership: Streams authenticated AES-GCM encrypted, PBKDF2-HMAC-SHA256 (600k iterations)
 * password-derived backup archives for HistoryBackupStore export, inspection, and merge.
 * Threading/persistence: Pure streaming I/O codec with strict size/record caps (1 GiB / 200k).
 * Security/failure invariants: Exports portable message history only—never authentication tokens,
 * device credentials, Signal ratchets, or pending sends; rejects cross-account imports closed.
 */
internal object HistoryBackupCodec {
    const val MAX_FILE_BYTES = 1_073_741_824L
    private const val MAX_CLEAR = 262_144
    private const val MAX_RECORDS = 200_000
    private const val ITERATIONS = 600_000
    private val magic = "VIPIHST1".toByteArray(Charsets.US_ASCII)

    data class Summary(val peers: Int, val messages: Int)

    data class Inspection(val summary: Summary, val sha256: String)

    class DifferentAccount : IOException("This backup belongs to another Vipi account")

    class BackupIntegrityChangedException(message: String = "Backup changed after confirmation") :
        IllegalArgumentException(message)

    internal class PreparedRead(
        val header: ByteArray,
        val key: ByteArray,
        val sha256: String,
        val fileLength: Long,
        internal val channel: FileChannel? = null,
    ) : Closeable {
        override fun close() {
            key.fill(0)
            runCatching { channel?.close() }
        }
    }

    private fun strictUTF8(value: String): ByteArray = StrictFlatJsonParser.strictUtf8Bytes(value)

    fun validPassword(password: String): Boolean = runCatching {
        val value = Normalizer.normalize(password, Normalizer.Form.NFC)
        require(value.codePointCount(0, value.length) >= 12 && strictUTF8(value).size in 12..1024)
    }
        .isSuccess

    private fun derive(password: String, salt: ByteArray): ByteArray {
        require(validPassword(password))
        val chars = Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun intBytes(value: Int) = ByteBuffer.allocate(4).putInt(value).array()

    private fun crypt(
        mode: Int,
        key: ByteArray,
        header: ByteArray,
        index: Int,
        length: ByteArray,
        value: ByteArray,
    ): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(
                mode,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(128, header.copyOfRange(28, 36) + intBytes(index)),
            )
            updateAAD(header + intBytes(index) + length)
            doFinal(value)
        }

    private fun parse(bytes: ByteArray): JSONObject = StrictFlatJsonParser.parseObject(bytes)

    internal fun isBackupWhitespace(cp: Int): Boolean =
        cp == 0x0085 ||
            cp == 0x00A0 ||
            cp in 0x001C..0x001F ||
            Character.isWhitespace(cp) ||
            Character.isSpaceChar(cp)

    internal fun isBackupBlank(value: String): Boolean =
        value.codePoints().allMatch(::isBackupWhitespace)

    private fun normalizeDisplayName(raw: Any): Any =
        if (raw is String && isBackupBlank(raw)) JSONObject.NULL else raw

    internal class Validation(private val account: UUID) {
        var count = 0
            private set

        var ended = false
            private set

        private val peers = mutableSetOf<UUID>()
        private val messages = mutableSetOf<UUID>()
        val summary
            get() = Summary(peers.size, messages.size)

        private fun schema(row: JSONObject, vararg fields: String) {
            require(row.keys().asSequence().toSet() == fields.toSet())
        }

        private fun uuid(row: JSONObject, field: String): UUID {
            val raw = row.get(field)
            require(raw is String)
            return UUID.fromString(raw).also { require(it.toString() == raw) }
        }

        private fun number(row: JSONObject, field: String, max: Long = 253_402_300_799_999): Long {
            val value = row.get(field)
            require(value is Int || value is Long)
            return (value as Number).toLong().also { require(it in 0..max) }
        }

        fun accept(row: JSONObject): JSONObject {
            require(!ended && count < MAX_RECORDS)
            var output = row
            when (row.getString("type")) {
                "metadata" -> {
                    require(count == 0)
                    schema(row, "type", "version", "account_id", "created_at_ms")
                    require(number(row, "version") == 1L)
                    if (uuid(row, "account_id") != account) throw DifferentAccount()
                    number(row, "created_at_ms")
                }
                "peer" -> {
                    require(count > 0 && messages.isEmpty())
                    schema(row, "type", "id", "username", "display_name")
                    val peer = uuid(row, "id")
                    require(peer != account && peers.add(peer))
                    // Username stays strictly regex-validated; only display_name normalizes
                    // Unicode whitespace-only values to null (without mutating caller input).
                    val username = row.get("username")
                    val rawName = row.get("display_name")
                    val name = normalizeDisplayName(rawName)
                    if (name !== rawName) {
                        output = JSONObject(row.toString()).put("display_name", JSONObject.NULL)
                    }
                    if (username != JSONObject.NULL) {
                        require(
                            username is String && username.matches(Regex("[a-z][a-z0-9_]{2,23}"))
                        )
                    }
                    if (name != JSONObject.NULL) {
                        require(name is String && name.codePointCount(0, name.length) in 1..80)
                        strictUTF8(name)
                        name.codePoints().forEach { cp ->
                            // Permit ZWNJ (U+200C) and ZWJ (U+200D) used by Persian/Indic scripts
                            // and modern ZWJ emoji sequences while banning bidi overrides &
                            // controls.
                            if (cp == 0x200C || cp == 0x200D) return@forEach
                            require(
                                Character.getType(cp) !in
                                    setOf(
                                        Character.CONTROL.toInt(),
                                        Character.FORMAT.toInt(),
                                        Character.SURROGATE.toInt(),
                                        Character.PRIVATE_USE.toInt(),
                                        Character.UNASSIGNED.toInt(),
                                    )
                            )
                        }
                    }
                }
                "message" -> {
                    require(count > 0)
                    schema(row, "type", "id", "peer_id", "direction", "sent_at_ms", "text")
                    require(messages.add(uuid(row, "id")) && uuid(row, "peer_id") in peers)
                    require(row.get("direction") in setOf("incoming", "outgoing"))
                    number(row, "sent_at_ms")
                    val text = row.get("text")
                    require(
                        text is String && !isBackupBlank(text) && strictUTF8(text).size <= 32768
                    )
                }
                "end" -> {
                    require(count > 0)
                    schema(row, "type", "record_count", "peer_count", "message_count")
                    require(
                        number(row, "record_count", MAX_RECORDS.toLong()) == count.toLong() &&
                            number(row, "peer_count", MAX_RECORDS.toLong()) ==
                                peers.size.toLong() &&
                            number(row, "message_count", MAX_RECORDS.toLong()) ==
                                messages.size.toLong()
                    )
                    ended = true
                }
                else -> throw IOException("Unsupported backup record")
            }
            count++
            return output
        }
    }

    private fun hexDigest(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun constantTimeHexEquals(actual: String, expected: String): Boolean =
        MessageDigest.isEqual(
            actual.toByteArray(Charsets.US_ASCII),
            expected.lowercase(java.util.Locale.ROOT).toByteArray(Charsets.US_ASCII),
        )

    private fun validateHeader(header: ByteArray) {
        require(
            header.size == 36 &&
                header.copyOfRange(0, 8).contentEquals(magic) &&
                ByteBuffer.wrap(header, 8, 4).int == ITERATIONS
        )
    }

    /**
     * Opens the regular non-symlink backup file once, streams its SHA-256 pre-digest, verifies
     * [expectedSha256] before spending CPU on 600k-iteration PBKDF2, and retains the pinned
     * [FileChannel] for [inspectWithPrepared] so path swaps cannot hijack the subsequent read.
     */
    internal fun prepareRead(
        file: File,
        password: String,
        expectedSha256: String? = null,
        check: () -> Unit = {},
    ): PreparedRead {
        val path = file.toPath()
        require(
            !Files.isSymbolicLink(path) && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
        ) {
            "Backup must be a regular non-symlink file"
        }
        val channel = FileChannel.open(path, StandardOpenOption.READ)
        var derivedKey: ByteArray? = null
        var returned = false
        try {
            val expectedLength = channel.size()
            require(expectedLength in 56..MAX_FILE_BYTES)
            channel.position(0L)
            val digest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(36)
            var headerFilled = 0
            var totalBytes = 0L
            val buffer = ByteArray(64 * 1024)
            // Do not close the channel here; it is retained by PreparedRead and rewound below.
            val raw =
                BufferedInputStream(DigestInputStream(Channels.newInputStream(channel), digest))
            while (true) {
                check()
                val count = raw.read(buffer)
                if (count < 0) break
                totalBytes += count.toLong()
                if (totalBytes > MAX_FILE_BYTES) {
                    throw IllegalArgumentException("Backup exceeds maximum allowed size")
                }
                if (headerFilled < header.size) {
                    val copyCount = minOf(count, header.size - headerFilled)
                    System.arraycopy(buffer, 0, header, headerFilled, copyCount)
                    headerFilled += copyCount
                }
            }
            if (headerFilled != header.size || totalBytes != expectedLength) {
                throw BackupIntegrityChangedException()
            }
            validateHeader(header)
            val preSha256 = hexDigest(digest.digest())
            if (expectedSha256 != null && !constantTimeHexEquals(preSha256, expectedSha256)) {
                throw BackupIntegrityChangedException()
            }
            val key = derive(password, header.copyOfRange(12, 28))
            derivedKey = key
            check()
            channel.position(0L)
            returned = true
            return PreparedRead(
                header = header,
                key = key,
                sha256 = preSha256,
                fileLength = totalBytes,
                channel = channel,
            )
        } finally {
            if (!returned) {
                derivedKey?.fill(0)
                runCatching { channel.close() }
            }
        }
    }

    internal fun verifyPinnedChannelUnchanged(
        prepared: PreparedRead,
        check: () -> Unit = {},
    ) {
        val channel = prepared.channel ?: return
        val actualLength = channel.size()
        if (actualLength != prepared.fileLength) {
            throw BackupIntegrityChangedException()
        }
        channel.position(0L)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        val stream =
            BufferedInputStream(DigestInputStream(Channels.newInputStream(channel), digest))
        var total = 0L
        while (true) {
            check()
            val count = stream.read(buffer)
            if (count < 0) break
            total += count.toLong()
            if (total > prepared.fileLength) {
                throw BackupIntegrityChangedException()
            }
        }
        if (total != prepared.fileLength) {
            throw BackupIntegrityChangedException()
        }
        if (!constantTimeHexEquals(hexDigest(digest.digest()), prepared.sha256)) {
            throw BackupIntegrityChangedException()
        }
    }

    internal fun inspectWithPrepared(
        file: File,
        prepared: PreparedRead,
        account: UUID,
        check: () -> Unit = {},
        record: (JSONObject) -> Unit = {},
    ): Inspection =
        inspectWithPrepared(
            file = file,
            prepared = prepared,
            account = account,
            closeChannel = true,
            check = check,
            record = record,
        )

    internal fun inspectWithPrepared(
        file: File,
        prepared: PreparedRead,
        account: UUID,
        closeChannel: Boolean,
        check: () -> Unit = {},
        record: (JSONObject) -> Unit = {},
    ): Inspection {
        try {
            val channel = prepared.channel
            val actualLength = channel?.size() ?: file.length()
            if (actualLength != prepared.fileLength) {
                throw BackupIntegrityChangedException()
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val summary =
                readWithDerivedKey(
                    file = file,
                    channel = channel,
                    expectedHeader = prepared.header,
                    key = prepared.key,
                    account = account,
                    check = check,
                    record = record,
                    digest = digest,
                    closeInput = closeChannel || channel == null,
                )
            val actualSha256 = hexDigest(digest.digest())
            if (!constantTimeHexEquals(actualSha256, prepared.sha256)) {
                throw BackupIntegrityChangedException()
            }
            return Inspection(summary, actualSha256)
        } finally {
            prepared.key.fill(0)
            if (closeChannel) prepared.close()
        }
    }

    /** Callback may stage writes only inside a rollback-capable transaction. */
    fun inspect(
        file: File,
        password: String,
        account: UUID,
        check: () -> Unit = {},
        record: (JSONObject) -> Unit = {},
    ): Inspection {
        val digest = MessageDigest.getInstance("SHA-256")
        val summary = read(file, password, account, check, record, digest)
        return Inspection(summary, hexDigest(digest.digest()))
    }

    fun read(
        file: File,
        password: String,
        account: UUID,
        check: () -> Unit = {},
        record: (JSONObject) -> Unit = {},
        digest: MessageDigest? = null,
    ): Summary {
        val path = file.toPath()
        require(
            !Files.isSymbolicLink(path) && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
        ) {
            "Backup must be a regular non-symlink file"
        }
        val channel = FileChannel.open(path, StandardOpenOption.READ)
        var derivedKey: ByteArray? = null
        try {
            require(channel.size() in 56..MAX_FILE_BYTES)
            val header = ByteArray(36)
            val headerBuffer = ByteBuffer.wrap(header)
            while (headerBuffer.hasRemaining()) {
                if (channel.read(headerBuffer) < 0) {
                    throw EOFException("Truncated backup header")
                }
            }
            validateHeader(header)
            val key = derive(password, header.copyOfRange(12, 28))
            derivedKey = key
            channel.position(0L)
            return readWithDerivedKey(
                file = file,
                channel = channel,
                expectedHeader = header,
                key = key,
                account = account,
                check = check,
                record = record,
                digest = digest,
            )
        } finally {
            derivedKey?.fill(0)
            runCatching { channel.close() }
        }
    }

    private fun readWithDerivedKey(
        file: File,
        channel: FileChannel? = null,
        expectedHeader: ByteArray,
        key: ByteArray,
        account: UUID,
        check: () -> Unit = {},
        record: (JSONObject) -> Unit = {},
        digest: MessageDigest? = null,
        closeInput: Boolean = true,
    ): Summary {
        var streamToClose: Closeable? = null
        try {
            val fileSize = channel?.size() ?: file.length()
            require(fileSize in 56..MAX_FILE_BYTES)
            channel?.position(0L)
            val validation = Validation(account)
            val raw =
                if (channel != null) Channels.newInputStream(channel) else FileInputStream(file)
            val input =
                DataInputStream(
                    BufferedInputStream(if (digest == null) raw else DigestInputStream(raw, digest))
                )
            if (closeInput) streamToClose = input
            val header = ByteArray(36).also(input::readFully)
            validateHeader(header)
            if (!header.contentEquals(expectedHeader)) {
                throw BackupIntegrityChangedException()
            }
            var totalBytes = 36L
            while (!validation.ended) {
                check()
                val length = input.readInt()
                require(length in 17..(MAX_CLEAR + 16))
                totalBytes = Math.addExact(totalBytes, 4L + length.toLong())
                require(totalBytes <= MAX_FILE_BYTES) { "Backup exceeds maximum allowed size" }
                val encrypted = ByteArray(length).also(input::readFully)
                val clear =
                    crypt(
                        Cipher.DECRYPT_MODE,
                        key,
                        header,
                        validation.count,
                        intBytes(length),
                        encrypted,
                    )
                val row =
                    try {
                        parse(clear)
                    } finally {
                        clear.fill(0)
                    }
                val normalized = validation.accept(row)
                record(normalized)
            }
            require(input.read() == -1)
            check()
            return validation.summary
        } finally {
            key.fill(0)
            streamToClose?.close()
        }
    }

    fun write(
        file: File,
        password: String,
        account: UUID,
        check: () -> Unit = {},
        records: ((JSONObject) -> Unit) -> Unit,
    ): Summary {
        val target = file.absoluteFile
        require(!Files.isSymbolicLink(target.toPath())) {
            "Backup destination must not be a symlink"
        }
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val prefix = ByteArray(8).also(random::nextBytes)
        val header = magic + intBytes(ITERATIONS) + salt + prefix
        // Run 600k-iteration PBKDF2 before opening the temp file or invoking caller records().
        val key = derive(password, salt)
        val validation = Validation(account)
        var bytes = 36L
        var tempFile: File? = null
        var committed = false
        try {
            val parent = target.parentFile
            if (parent != null) {
                check(parent.isDirectory || parent.mkdirs()) {
                    "Backup destination directory unavailable"
                }
            }
            val partial = File.createTempFile(".vipibackup-", ".partial", parent)
            tempFile = partial
            FileOutputStream(partial).use { raw ->
                val output = DataOutputStream(BufferedOutputStream(raw))
                output.write(header)
                fun emit(row: JSONObject) {
                    check()
                    val index = validation.count
                    val normalized = validation.accept(row)
                    val clear = strictUTF8(normalized.toString())
                    require(clear.size <= MAX_CLEAR)
                    val length = intBytes(clear.size + 16)
                    val encrypted =
                        try {
                            crypt(Cipher.ENCRYPT_MODE, key, header, index, length, clear)
                        } finally {
                            clear.fill(0)
                        }
                    bytes = Math.addExact(bytes, encrypted.size.toLong() + 4)
                    require(bytes <= MAX_FILE_BYTES)
                    output.write(length)
                    output.write(encrypted)
                }
                emit(
                    JSONObject()
                        .put("type", "metadata")
                        .put("version", 1)
                        .put("account_id", account.toString())
                        .put("created_at_ms", System.currentTimeMillis())
                )
                records(::emit)
                emit(
                    JSONObject()
                        .put("type", "end")
                        .put("record_count", validation.count)
                        .put("peer_count", validation.summary.peers)
                        .put("message_count", validation.summary.messages)
                )
                output.flush()
                raw.fd.sync()
            }
            check()
            try {
                Files.move(
                    partial.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(partial.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            // Best-effort parent directory fsync so the atomic rename is durable across power loss.
            parent?.let { dir ->
                runCatching {
                    FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) }
                }
            }
            committed = true
            return validation.summary
        } finally {
            key.fill(0)
            // Only remove our own partial temp file; never delete a pre-existing target file.
            if (!committed) {
                tempFile?.delete()
            }
        }
    }
}
