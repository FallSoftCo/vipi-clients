package co.fallsoft.vipi.crypto

import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteTableLockedException
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal sealed class VaultStorageException(
    message: String,
    val sqliteCode: Int? = null,
    cause: Throwable? = null,
) : IOException(message, cause)

internal class VaultFullException(cause: Throwable? = null, sqliteCode: Int? = null) :
    VaultStorageException("Device storage is full", sqliteCode, cause)

internal class VaultCorruptException(cause: Throwable? = null, sqliteCode: Int? = null) :
    VaultStorageException("Message storage needs recovery", sqliteCode, cause)

internal class VaultBusyException(cause: Throwable? = null, sqliteCode: Int? = null) :
    VaultStorageException("Message storage is temporarily busy", sqliteCode, cause)

internal class VaultIoException(cause: Throwable? = null, sqliteCode: Int? = null) :
    VaultStorageException("Message storage I/O failed", sqliteCode, cause)

internal enum class StorageFault {
    FULL,
    CORRUPT,
}

/**
 * Sticky session-level latch for fatal vault storage conditions. `FULL` suppresses automatic
 * retries until an explicit user retry clears it; `CORRUPT` is permanent for the session lifetime
 * and can never be downgraded to `FULL`.
 */
internal class StorageFaultLatch {
    @Volatile
    var current: StorageFault? = null
        private set

    fun record(error: Throwable): StorageFault? {
        val fault =
            when (VaultSqliteDurability.classifyStorageFailure(error)) {
                is VaultFullException -> StorageFault.FULL
                is VaultCorruptException -> StorageFault.CORRUPT
                else -> return null
            }
        if (current != StorageFault.CORRUPT) {
            current = fault
        }
        return current
    }

    fun clearIfRecoverable() {
        if (current == StorageFault.FULL) {
            current = null
        }
    }

    fun reset() {
        current = null
    }

    fun canScheduleAutoRetry(): Boolean = current == null

    fun canRunSync(): Boolean = current != StorageFault.CORRUPT

    fun shouldOverwriteNoticeOnReloadFailure(error: Throwable): Boolean =
        record(error) == null && current == null
}

internal enum class WalCheckpointMode(val pragmaArg: String) {
    PASSIVE("PASSIVE"),
    FULL("FULL"),
    RESTART("RESTART"),
    TRUNCATE("TRUNCATE"),
}

internal data class WalCheckpointResult(
    val busy: Boolean,
    val logFrames: Int,
    val checkpointedFrames: Int,
)

internal data class VaultCorruptionEvent(
    val count: Int,
    val reason: String,
    val pathBasename: String?,
)

/**
 * Non-destructive [DatabaseErrorHandler] replacing Android's `DefaultDatabaseErrorHandler` (which
 * silently unlinks corrupt SQLite files). Records typed corruption state and emits a PII-free
 * warning so the encrypted database stays on disk for recovery.
 */
internal class NonDestructiveVaultErrorHandler(
    private val onCorrupt: (VaultCorruptionEvent) -> Unit = {},
    private val logger: (String) -> Unit = VaultSqliteDurability::logWarningSafe,
) : DatabaseErrorHandler {
    private val corruptedFlag = AtomicBoolean(false)
    private val eventCount = AtomicInteger(0)

    @Volatile
    var lastEvent: VaultCorruptionEvent? = null
        private set

    val isCorrupted: Boolean
        get() = corruptedFlag.get()

    val corruptionCount: Int
        get() = eventCount.get()

    override fun onCorruption(dbObj: SQLiteDatabase?) {
        val path = dbObj?.let { runCatching { it.path }.getOrNull() }
        recordCorruption(path = path, reason = "sqlite_on_corruption")
    }

    internal fun recordCorruption(path: String?, reason: String) {
        corruptedFlag.set(true)
        val count = eventCount.incrementAndGet()
        val basename = path?.takeIf { it.isNotBlank() }?.let { File(it).name }
        val event = VaultCorruptionEvent(count = count, reason = reason, pathBasename = basename)
        lastEvent = event
        logger("Non-destructive corruption latched (reason=$reason, count=$count)")
        onCorrupt(event)
    }
}

/**
 * Thin cursor-closing interface so pragma setup and `wal_checkpoint` parsing execute through
 * `rawQuery` on Android SQLite and can be verified deterministically on JVM without mocks.
 */
internal interface VaultPragmaRunner {
    fun querySingleLong(sql: String): Long?

    fun queryWalCheckpoint(sql: String): WalCheckpointResult

    fun enableWriteAheadLogging(): Boolean
}

internal class SqliteDatabasePragmaRunner(private val database: SQLiteDatabase) :
    VaultPragmaRunner {
    override fun querySingleLong(sql: String): Long? =
        database.rawQuery(sql, null).use { cursor ->
            if (cursor.moveToFirst() && cursor.columnCount > 0 && !cursor.isNull(0)) {
                cursor.getLong(0)
            } else {
                null
            }
        }

    override fun queryWalCheckpoint(sql: String): WalCheckpointResult =
        database.rawQuery(sql, null).use { cursor ->
            if (!cursor.moveToFirst() || cursor.columnCount < 3) {
                throw VaultIoException(IOException("Unexpected wal_checkpoint result shape"))
            }
            WalCheckpointResult(
                busy = cursor.getInt(0) != 0,
                logFrames = cursor.getInt(1),
                checkpointedFrames = cursor.getInt(2),
            )
        }

    override fun enableWriteAheadLogging(): Boolean = database.enableWriteAheadLogging()
}

internal object VaultSqliteDurability {
    const val BUSY_TIMEOUT_MS = 5_000
    const val JOURNAL_SIZE_LIMIT_BYTES = 4_194_304L // 4 MiB

    private const val TAG = "MessageVault"
    private const val MAX_CAUSE_DEPTH = 16

    private const val SQLITE_BUSY = 5
    private const val SQLITE_LOCKED = 6
    private const val SQLITE_IOERR = 10
    private const val SQLITE_CORRUPT = 11
    private const val SQLITE_FULL = 13
    private const val SQLITE_NOTADB = 26

    // Anchored integer extraction prevents substring false positives (e.g. "code 26" matching
    // SQLITE_IOERR_READ=266, or "code 11" matching "code 110").
    private val SQLITE_CODE_REGEX = Regex("""\bcode\s+(\d+)\b""", RegexOption.IGNORE_CASE)

    internal fun logWarningSafe(message: String) {
        runCatching { Log.w(TAG, message) }
    }

    /**
     * Applies SQLite durability pragmas strictly via `rawQuery` (closing every cursor).
     * `auto_vacuum=INCREMENTAL` is executed only when [isNewDatabase] is true and before WAL /
     * schema creation; existing user databases are never vacuumed at open.
     */
    internal fun applyDurabilityPragmas(
        runner: VaultPragmaRunner,
        isNewDatabase: Boolean,
        logger: (String) -> Unit = ::logWarningSafe,
    ) {
        val appliedBusyTimeout = runner.querySingleLong("PRAGMA busy_timeout=$BUSY_TIMEOUT_MS")
        if (appliedBusyTimeout != null && appliedBusyTimeout != BUSY_TIMEOUT_MS.toLong()) {
            logger("SQLite busy_timeout mismatch: applied=$appliedBusyTimeout")
        }
        if (isNewDatabase) {
            runner.querySingleLong("PRAGMA auto_vacuum=INCREMENTAL")
        }
        if (!runner.enableWriteAheadLogging()) {
            logger("SQLite enableWriteAheadLogging returned false")
        }
        runner.querySingleLong("PRAGMA synchronous=NORMAL")
        val appliedJournalLimit =
            runner.querySingleLong("PRAGMA journal_size_limit=$JOURNAL_SIZE_LIMIT_BYTES")
        if (appliedJournalLimit != null && appliedJournalLimit != JOURNAL_SIZE_LIMIT_BYTES) {
            logger("SQLite journal_size_limit mismatch: applied=$appliedJournalLimit")
        }
    }

    internal fun runWalCheckpoint(
        runner: VaultPragmaRunner,
        mode: WalCheckpointMode = WalCheckpointMode.PASSIVE,
        logger: (String) -> Unit = ::logWarningSafe,
    ): WalCheckpointResult {
        val result =
            try {
                runner.queryWalCheckpoint("PRAGMA wal_checkpoint(${mode.pragmaArg})")
            } catch (error: Throwable) {
                throw classifyStorageFailure(error)
            }
        if (result.busy) {
            logger(
                "SQLite wal_checkpoint(${mode.pragmaArg}) incomplete (busy=1, " +
                    "log=${result.logFrames}, checkpointed=${result.checkpointedFrames})"
            )
        }
        if (result.logFrames < 0 || result.checkpointedFrames < 0) {
            logger(
                "SQLite wal_checkpoint(${mode.pragmaArg}) returned negative frames " +
                    "(log=${result.logFrames}, checkpointed=${result.checkpointedFrames})"
            )
        }
        return result
    }

    internal fun extractSqliteCodes(message: String?): List<Int> {
        if (message.isNullOrEmpty()) return emptyList()
        return SQLITE_CODE_REGEX.findAll(message)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
            .toList()
    }

    internal fun extractSqliteCode(message: String?): Int? {
        val codes = extractSqliteCodes(message)
        return codes.firstOrNull { it != 0 } ?: codes.firstOrNull()
    }

    internal fun isBusyOrLockedFailure(error: Throwable): Boolean {
        val classified = classifyStorageFailure(error)
        return classified is VaultBusyException
    }

    internal fun hasCause(error: Throwable, predicate: (Throwable) -> Boolean): Boolean {
        val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        var cursor: Throwable? = error
        var depth = 0
        while (cursor != null && depth < MAX_CAUSE_DEPTH && seen.add(cursor)) {
            if (predicate(cursor)) return true
            cursor = cursor.cause
            depth++
        }
        return false
    }

    internal fun findVaultStorageCause(error: Throwable): VaultStorageException? {
        val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        var cursor: Throwable? = error
        var depth = 0
        while (cursor != null && depth < MAX_CAUSE_DEPTH && seen.add(cursor)) {
            if (cursor is VaultStorageException) return cursor
            cursor = cursor.cause
            depth++
        }
        return null
    }

    internal fun classifyStorageFailure(error: Throwable): Throwable {
        findVaultStorageCause(error)?.let {
            return it
        }
        val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        var cursor: Throwable? = error
        var depth = 0
        var fallbackIoCode: Int? = null
        var sawIoError = false
        var fallbackBusyCode: Int? = null
        var sawBusy = false
        while (cursor != null && depth < MAX_CAUSE_DEPTH && seen.add(cursor)) {
            val message = cursor.message.orEmpty()
            val codes = extractSqliteCodes(message)
            val fullCode = codes.firstOrNull { (it and 0xFF) == SQLITE_FULL }
            val corruptCode = codes.firstOrNull {
                val primary = it and 0xFF
                primary == SQLITE_CORRUPT || primary == SQLITE_NOTADB
            }
            val busyCode = codes.firstOrNull {
                val primary = it and 0xFF
                primary == SQLITE_BUSY || primary == SQLITE_LOCKED
            }
            val ioCode = codes.firstOrNull { (it and 0xFF) == SQLITE_IOERR }
            // Always prefer explicit disk-full indicators first (even when wrapped as
            // SQLITE_IOERR).
            if (cursor is SQLiteFullException || isDiskFullMessage(message, fullCode != null)) {
                return VaultFullException(cause = error, sqliteCode = fullCode ?: SQLITE_FULL)
            }
            if (
                cursor is SQLiteDatabaseCorruptException ||
                    isCorruptionMessage(message, corruptCode != null)
            ) {
                return VaultCorruptException(
                    cause = error,
                    sqliteCode = corruptCode ?: SQLITE_CORRUPT,
                )
            }
            if (
                cursor is SQLiteDatabaseLockedException ||
                    cursor is SQLiteTableLockedException ||
                    isBusyMessage(message, busyCode != null)
            ) {
                sawBusy = true
                if (fallbackBusyCode == null) fallbackBusyCode = busyCode ?: SQLITE_BUSY
            } else if (
                cursor is SQLiteDiskIOException || isIoErrorMessage(message, ioCode != null)
            ) {
                sawIoError = true
                if (fallbackIoCode == null) fallbackIoCode = ioCode ?: SQLITE_IOERR
            }
            cursor = cursor.cause
            depth++
        }
        if (sawBusy) return VaultBusyException(cause = error, sqliteCode = fallbackBusyCode)
        if (sawIoError) return VaultIoException(cause = error, sqliteCode = fallbackIoCode)
        return error
    }

    private fun isDiskFullMessage(message: String, hasFullCode: Boolean): Boolean =
        hasFullCode ||
            message.contains("SQLITE_FULL", ignoreCase = true) ||
            message.contains("ENOSPC", ignoreCase = true) ||
            message.contains("No space left on device", ignoreCase = true) ||
            message.contains("disk full", ignoreCase = true) ||
            message.contains("EDQUOT", ignoreCase = true) ||
            message.contains("Disk quota exceeded", ignoreCase = true)

    private fun isCorruptionMessage(message: String, hasCorruptCode: Boolean): Boolean =
        hasCorruptCode ||
            message.contains("SQLITE_CORRUPT", ignoreCase = true) ||
            message.contains("SQLITE_NOTADB", ignoreCase = true) ||
            message.contains("database disk image is malformed", ignoreCase = true) ||
            message.contains("file is not a database", ignoreCase = true)

    private fun isBusyMessage(message: String, hasBusyCode: Boolean): Boolean =
        hasBusyCode ||
            message.contains("SQLITE_BUSY", ignoreCase = true) ||
            message.contains("SQLITE_LOCKED", ignoreCase = true) ||
            message.contains("database is locked", ignoreCase = true) ||
            message.contains("database table is locked", ignoreCase = true)

    private fun isIoErrorMessage(message: String, hasIoCode: Boolean): Boolean =
        hasIoCode ||
            message.contains("SQLITE_IOERR", ignoreCase = true) ||
            message.contains("disk I/O error", ignoreCase = true)
}
