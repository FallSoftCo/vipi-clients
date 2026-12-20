package co.fallsoft.vipi.crypto

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import co.fallsoft.vipi.BuildConfig
import java.io.Closeable
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * MessageVault — per-account hardware-backed envelope-encrypted SQLite key-value store.
 *
 * Ownership: Sole persistence layer for Signal protocol state, message journals, group state,
 * and local metadata under noBackupFilesDir/messages/<account>/messages.sqlite.
 * Threading/persistence: Single-transaction SQLite atomicity (WAL + synchronous=NORMAL); callers
 * MUST NEVER suspend or perform network I/O inside transaction().
 * Security/failure invariants: AndroidKeyStore alias "co.fallsoft.vipi.messages.<account>" wraps a
 * random 256-bit AES-GCM per-vault DEK unwrapped once on open and zeroed on close(). Legacy v1
 * Keystore-encrypted rows decrypt seamlessly via KEK and re-encrypt as v2 DEK rows on write.
 * Missing keystore key with an existing DB fails closed for recovery.
 */
internal interface VaultStore {
    val account: UUID

    fun <T> transaction(block: () -> T): T

    fun <T> readTransaction(block: () -> T): T = transaction(block)

    fun get(kind: String, id: String): ByteArray?

    fun put(kind: String, id: String, value: ByteArray)

    fun remove(kind: String, id: String)

    fun ids(kind: String): List<String>

    fun pageIDs(
        kind: String,
        prefix: String,
        before: String? = null,
        limit: Int = 50,
    ): List<String>
}

internal class MessageVault(context: Context, override val account: UUID) : VaultStore, Closeable {
    val file = File(context.noBackupFilesDir, "messages/$account/messages.sqlite")
    private val key: SecretKey
    private val database: SQLiteDatabase
    private val errorHandler = NonDestructiveVaultErrorHandler()
    private val pragmaRunner: VaultPragmaRunner
    private var dekBytes: ByteArray? = null
    @Volatile private var closed = false
    @Volatile private var latchedCorrupted = false
    @Volatile
    internal var lastCheckpointResult: WalCheckpointResult? = null
        private set

    internal val corrupted: Boolean
        get() = latchedCorrupted || errorHandler.isCorrupted

    init {
        synchronized(keyLock) {
            val alias = "co.fallsoft.vipi.messages.$account"
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            key =
                (store.getKey(alias, null) as? SecretKey)
                    ?: run {
                        check(!file.exists()) {
                            "Message storage key is unavailable; recovery is required"
                        }
                        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                            .apply {
                                init(
                                    KeyGenParameterSpec.Builder(
                                            alias,
                                            KeyProperties.PURPOSE_ENCRYPT or
                                                KeyProperties.PURPOSE_DECRYPT,
                                        )
                                        .setKeySize(256)
                                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                                        .setEncryptionPaddings(
                                            KeyProperties.ENCRYPTION_PADDING_NONE
                                        )
                                        .build()
                                )
                            }
                            .generateKey()
                    }
            check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
            val isNewDatabase = !file.exists() || file.length() == 0L
            // Replace DefaultDatabaseErrorHandler (which deletes corrupt DB files) with a
            // non-destructive handler that latches corruption state for truthful recovery UX.
            val openedDb =
                try {
                    SQLiteDatabase.openDatabase(
                        file.path,
                        null,
                        SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY,
                        errorHandler,
                    )
                } catch (error: Throwable) {
                    val classified = classifyAndRecordFailure(error)
                    if (corrupted && classified !is VaultCorruptException) {
                        throw VaultCorruptException(cause = error)
                    }
                    throw classified
                }
            if (corrupted) {
                runCatching { openedDb.close() }
                throw VaultCorruptException()
            }
            database = openedDb
            pragmaRunner = SqliteDatabasePragmaRunner(openedDb)
            try {
                VaultSqliteDurability.applyDurabilityPragmas(pragmaRunner, isNewDatabase)
                if (corrupted) throw VaultCorruptException()
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS records (kind TEXT NOT NULL, id TEXT NOT NULL, value BLOB NOT NULL, PRIMARY KEY(kind,id))"
                )
                transaction {
                    dekBytes = loadOrCreateDekInTransaction()
                    val version = get("metadata", "schema")
                    if (version == null) {
                        put("metadata", "schema", byteArrayOf(1))
                        // A new local account store can preview newly delivered messages.
                        // Existing stores with an absent consent token stay private.
                        put(
                            "local",
                            "notification-previews",
                            UUID.randomUUID().toString().toByteArray(),
                        )
                    } else
                        check(version.contentEquals(byteArrayOf(1))) {
                            "Unsupported message storage version"
                        }
                }
            } catch (error: Throwable) {
                dekBytes?.fill(0)
                dekBytes = null
                closed = true
                runCatching { database.close() }
                val classified = classifyAndRecordFailure(error)
                if (corrupted && classified !is VaultCorruptException) {
                    throw VaultCorruptException(cause = error)
                }
                throw classified
            }
        }
    }

    private fun loadOrCreateDekInTransaction(): ByteArray {
        val wrapped =
            database
                .rawQuery(
                    "SELECT value FROM records WHERE kind=? AND id=?",
                    arrayOf("metadata", DEK_RECORD_ID),
                )
                .use { cursor -> if (cursor.moveToFirst()) cursor.getBlob(0) else null }
        val dekAad = buildAad("metadata", DEK_RECORD_ID, VERSION_KEK)
        if (wrapped != null) {
            require(wrapped.size in 29..2_097_181 && wrapped[0] == VERSION_KEK) {
                "Corrupt vault DEK envelope"
            }
            val unwrapped =
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(
                        Cipher.DECRYPT_MODE,
                        key,
                        GCMParameterSpec(128, wrapped.copyOfRange(1, 13)),
                    )
                    updateAAD(dekAad)
                    doFinal(wrapped.copyOfRange(13, wrapped.size))
                }
            require(unwrapped.size == DEK_BYTES) { "Invalid vault DEK length" }
            return unwrapped
        }
        val fresh = ByteArray(DEK_BYTES).also(secureRandom::nextBytes)
        val cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, key)
                updateAAD(dekAad)
            }
        val sealed = byteArrayOf(VERSION_KEK) + cipher.iv + cipher.doFinal(fresh)
        insertRecord("metadata", DEK_RECORD_ID, sealed)
        return fresh
    }

    private fun activeDek(): ByteArray {
        check(!closed) { "Message vault is closed" }
        return requireNotNull(dekBytes) { "Message vault DEK is unavailable" }
    }

    @Synchronized
    override fun <T> transaction(block: () -> T): T = runInTransaction(exclusive = true, block)

    @Synchronized
    override fun <T> readTransaction(block: () -> T): T = runInTransaction(exclusive = false, block)

    private fun <T> runInTransaction(exclusive: Boolean, block: () -> T): T {
        check(!closed) { "Message vault is closed" }
        if (corrupted) throw VaultCorruptException()
        check(!database.inTransaction()) { "Nested message transaction" }
        try {
            if (exclusive) database.beginTransaction() else database.beginTransactionNonExclusive()
        } catch (error: Throwable) {
            throw classifyAndRecordFailure(error)
        }
        var primaryError: Throwable? = null
        try {
            val result = block()
            database.setTransactionSuccessful()
            return result
        } catch (error: Throwable) {
            val classified = classifyAndRecordFailure(error)
            primaryError = classified
            throw classified
        } finally {
            if (runCatching { database.inTransaction() }.getOrDefault(false)) {
                if (primaryError != null) {
                    runCatching { database.endTransaction() }
                } else {
                    try {
                        database.endTransaction()
                    } catch (endError: Throwable) {
                        throw classifyAndRecordFailure(endError)
                    }
                }
            }
        }
    }

    @Synchronized
    internal fun checkpointWal(
        mode: WalCheckpointMode = WalCheckpointMode.PASSIVE
    ): WalCheckpointResult {
        check(!closed) { "Message vault is closed" }
        if (corrupted) throw VaultCorruptException()
        check(!database.inTransaction()) { "Cannot checkpoint WAL inside a transaction" }
        val result =
            try {
                VaultSqliteDurability.runWalCheckpoint(pragmaRunner, mode)
            } catch (error: Throwable) {
                throw classifyAndRecordFailure(error)
            }
        lastCheckpointResult = result
        return result
    }

    private fun classifyAndRecordFailure(error: Throwable): Throwable {
        val classified = VaultSqliteDurability.classifyStorageFailure(error)
        if (classified is VaultCorruptException) {
            latchedCorrupted = true
        }
        return classified
    }

    private fun buildAad(kind: String, id: String, version: Byte): ByteArray {
        val domain = if (version == VERSION_DEK) "vipi.messages.v2" else "vipi.messages.v1"
        return "$domain\u0000$account\u0000$kind\u0000$id".toByteArray(Charsets.UTF_8)
    }

    private fun validateAddress(kind: String, id: String) {
        check(!closed) { "Message vault is closed" }
        check(database.inTransaction()) { "Message records require an atomic transaction" }
        validateAddressParts(kind, id)
    }

    private fun insertRecord(kind: String, id: String, bytes: ByteArray) {
        val values =
            ContentValues().apply {
                put("kind", kind)
                put("id", id)
                put("value", bytes)
            }
        // replaceOrThrow preserves SQLiteFullException / SQLiteDatabaseCorruptException /
        // SQLiteDatabaseLockedException instead of swallowing them into a -1L return value.
        check(database.replaceOrThrow("records", null, values) != -1L)
    }

    override fun get(kind: String, id: String): ByteArray? {
        validateAddress(kind, id)
        return database
            .rawQuery("SELECT value FROM records WHERE kind=? AND id=?", arrayOf(kind, id))
            .use { cursor ->
                if (!cursor.moveToFirst()) null
                else {
                    val bytes = cursor.getBlob(0)
                    require(bytes.size in 29..2_097_181)
                    val version = bytes[0]
                    val iv = bytes.copyOfRange(1, 13)
                    val body = bytes.copyOfRange(13, bytes.size)
                    when (version) {
                        VERSION_DEK -> {
                            val aad = buildAad(kind, id, VERSION_DEK)
                            Cipher.getInstance("AES/GCM/NoPadding").run {
                                init(
                                    Cipher.DECRYPT_MODE,
                                    SecretKeySpec(activeDek(), "AES"),
                                    GCMParameterSpec(128, iv),
                                )
                                updateAAD(aad)
                                doFinal(body)
                            }
                        }
                        VERSION_KEK -> {
                            val aad = buildAad(kind, id, VERSION_KEK)
                            Cipher.getInstance("AES/GCM/NoPadding").run {
                                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                                updateAAD(aad)
                                doFinal(body)
                            }
                        }
                        else -> throw IllegalArgumentException("Unsupported record format")
                    }
                }
            }
    }

    override fun put(kind: String, id: String, value: ByteArray) {
        validateAddress(kind, id)
        require(value.size <= 2_097_152)
        val iv = ByteArray(12).also(secureRandom::nextBytes)
        val cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(
                    Cipher.ENCRYPT_MODE,
                    SecretKeySpec(activeDek(), "AES"),
                    GCMParameterSpec(128, iv),
                )
                updateAAD(buildAad(kind, id, VERSION_DEK))
            }
        val bytes = byteArrayOf(VERSION_DEK) + iv + cipher.doFinal(value)
        insertRecord(kind, id, bytes)
    }

    internal fun putLegacyKekV1InTransaction(kind: String, id: String, value: ByteArray) {
        check(BuildConfig.DEBUG)
        validateAddress(kind, id)
        require(value.size <= 2_097_152)
        val cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, key)
                updateAAD(buildAad(kind, id, VERSION_KEK))
            }
        val bytes = byteArrayOf(VERSION_KEK) + cipher.iv + cipher.doFinal(value)
        insertRecord(kind, id, bytes)
    }

    override fun remove(kind: String, id: String) {
        validateAddress(kind, id)
        database.delete("records", "kind=? AND id=?", arrayOf(kind, id))
    }

    override fun ids(kind: String): List<String> {
        validateAddress(kind, "enumerate")
        return database
            .rawQuery("SELECT id FROM records WHERE kind=? ORDER BY id", arrayOf(kind))
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val rowId = cursor.getString(0)
                        if (kind == "metadata" && rowId == DEK_RECORD_ID) continue
                        add(rowId)
                    }
                }
            }
    }

    override fun pageIDs(
        kind: String,
        prefix: String,
        before: String?,
        limit: Int,
    ): List<String> {
        validateAddress(kind, prefix.ifEmpty { "enumerate" })
        require(limit in 1..100)
        val upper = prefix + '\uFFFF'
        return database
            .rawQuery(
                "SELECT id FROM records WHERE kind=? AND id>=? AND id<? AND id<? ORDER BY id DESC LIMIT ?",
                arrayOf(kind, prefix, upper, before ?: upper, limit.toString()),
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val rowId = cursor.getString(0)
                        if (kind == "metadata" && rowId == DEK_RECORD_ID) continue
                        add(rowId)
                    }
                }
            }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        try {
            if (!corrupted && !runCatching { database.inTransaction() }.getOrDefault(true)) {
                runCatching {
                    lastCheckpointResult =
                        VaultSqliteDurability.runWalCheckpoint(
                            pragmaRunner,
                            WalCheckpointMode.PASSIVE,
                        )
                }
                    .onFailure { error ->
                        val classified = classifyAndRecordFailure(error)
                        VaultSqliteDurability.logWarningSafe(
                            "SQLite wal_checkpoint on close failed: ${classified::class.java.simpleName}"
                        )
                    }
            }
        } finally {
            closed = true
            dekBytes?.fill(0)
            dekBytes = null
            database.close()
        }
    }

    companion object {
        private const val VERSION_KEK: Byte = 1
        private const val VERSION_DEK: Byte = 2
        private const val DEK_BYTES = 32
        private const val DEK_RECORD_ID = "vault-dek-v1"
        private val KIND_REGEX = Regex("[a-z-]{1,48}")
        private val keyLock = Any()
        private val secureRandom = SecureRandom()

        internal fun classifyStorageFailure(error: Throwable): Throwable =
            VaultSqliteDurability.classifyStorageFailure(error)

        internal fun validateAddressParts(kind: String, id: String) {
            require(KIND_REGEX.matches(kind) && id.length in 1..512 && '\u0000' !in id) {
                "Invalid vault address: kind='$kind'"
            }
            require(!(kind == "metadata" && id == DEK_RECORD_ID)) {
                "Reserved internal metadata record"
            }
        }
    }
}
