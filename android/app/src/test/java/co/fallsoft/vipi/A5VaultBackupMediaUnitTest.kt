package co.fallsoft.vipi

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteTableLockedException
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.backup.StrictFlatJsonParser
import co.fallsoft.vipi.chat.isTransientSqliteBusy
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.NonDestructiveVaultErrorHandler
import co.fallsoft.vipi.crypto.StorageFault
import co.fallsoft.vipi.crypto.StorageFaultLatch
import co.fallsoft.vipi.crypto.VaultBusyException
import co.fallsoft.vipi.crypto.VaultCorruptException
import co.fallsoft.vipi.crypto.VaultCorruptionEvent
import co.fallsoft.vipi.crypto.VaultFullException
import co.fallsoft.vipi.crypto.VaultIoException
import co.fallsoft.vipi.crypto.VaultPragmaRunner
import co.fallsoft.vipi.crypto.VaultSqliteDurability
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.crypto.WalCheckpointMode
import co.fallsoft.vipi.crypto.WalCheckpointResult
import co.fallsoft.vipi.media.MediaContainerBounds
import co.fallsoft.vipi.media.MediaMetadataStripper
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.Deflater
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class A5VaultBackupMediaUnitTest {

    @Test
    fun nonDestructiveErrorHandlerPreservesCorruptDatabaseFileAndLogsWithoutPii() {
        val dir = Files.createTempDirectory("vipi-a5-corrupt-").toFile()
        try {
            val accountDir = File(dir, "11111111-2222-3333-4444-555555555555").apply { mkdirs() }
            val corruptFile = File(accountDir, "messages.sqlite")
            val sentinel = "NOT_A_VALID_SQLITE_HEADER_BUT_MUST_STAY".toByteArray(Charsets.UTF_8)
            corruptFile.writeBytes(sentinel)

            val events = mutableListOf<VaultCorruptionEvent>()
            val logs = mutableListOf<String>()
            val handler =
                NonDestructiveVaultErrorHandler(
                    onCorrupt = { events.add(it) },
                    logger = { logs.add(it) },
                )

            assertFalse(handler.isCorrupted)
            assertEquals(0, handler.corruptionCount)

            handler.recordCorruption(corruptFile.absolutePath, "sqlite_on_corruption")
            handler.onCorruption(null)

            assertTrue("Corrupt DB file must never be deleted", corruptFile.isFile)
            assertArrayEquals(sentinel, corruptFile.readBytes())
            assertTrue(handler.isCorrupted)
            assertEquals(2, handler.corruptionCount)
            assertEquals("messages.sqlite", events.first().pathBasename)
            assertEquals(null, events.last().pathBasename)
            assertTrue(
                "Logs must not leak account UUID or full path",
                logs.none { it.contains("11111111-2222-3333-4444-555555555555") },
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun durabilityPragmasUseRawQueryOrderGateAutoVacuumAndHandleWalCheckpointResults() {
        class RecordingRunner(
            private val busyTimeoutReturn: Long? = VaultSqliteDurability.BUSY_TIMEOUT_MS.toLong(),
            private val journalLimitReturn: Long? = VaultSqliteDurability.JOURNAL_SIZE_LIMIT_BYTES,
            private val checkpointResult: WalCheckpointResult =
                WalCheckpointResult(busy = false, logFrames = 4, checkpointedFrames = 4),
            private val checkpointError: Throwable? = null,
        ) : VaultPragmaRunner {
            val calls = mutableListOf<String>()

            override fun querySingleLong(sql: String): Long? {
                calls.add("query:$sql")
                return when {
                    sql.startsWith("PRAGMA busy_timeout=") -> busyTimeoutReturn
                    sql.startsWith("PRAGMA journal_size_limit=") -> journalLimitReturn
                    else -> null
                }
            }

            override fun queryWalCheckpoint(sql: String): WalCheckpointResult {
                calls.add("checkpoint:$sql")
                checkpointError?.let { throw it }
                return checkpointResult
            }

            override fun enableWriteAheadLogging(): Boolean {
                calls.add("wal:enable")
                return true
            }
        }

        // New DB: busy_timeout first, auto_vacuum=INCREMENTAL before WAL, synchronous,
        // journal_size_limit.
        val newDbRunner = RecordingRunner()
        val newDbLogs = mutableListOf<String>()
        VaultSqliteDurability.applyDurabilityPragmas(
            newDbRunner,
            isNewDatabase = true,
            logger = newDbLogs::add,
        )
        assertEquals(
            listOf(
                "query:PRAGMA busy_timeout=5000",
                "query:PRAGMA auto_vacuum=INCREMENTAL",
                "wal:enable",
                "query:PRAGMA synchronous=NORMAL",
                "query:PRAGMA journal_size_limit=4194304",
            ),
            newDbRunner.calls,
        )
        assertTrue(newDbLogs.isEmpty())

        // Existing DB: MUST NOT execute auto_vacuum or VACUUM at open.
        val existingDbRunner = RecordingRunner(busyTimeoutReturn = 1000L, journalLimitReturn = -1L)
        val existingLogs = mutableListOf<String>()
        VaultSqliteDurability.applyDurabilityPragmas(
            existingDbRunner,
            isNewDatabase = false,
            logger = existingLogs::add,
        )
        assertFalse(existingDbRunner.calls.any { it.contains("auto_vacuum", ignoreCase = true) })
        assertFalse(existingDbRunner.calls.any { it.contains("VACUUM", ignoreCase = true) })
        assertEquals(2, existingLogs.size)

        // wal_checkpoint busy=true and negative frame counts log warnings instead of dropping.
        val busyLogs = mutableListOf<String>()
        val busyRunner =
            RecordingRunner(
                checkpointResult =
                    WalCheckpointResult(busy = true, logFrames = 12, checkpointedFrames = 3)
            )
        val result =
            VaultSqliteDurability.runWalCheckpoint(
                busyRunner,
                WalCheckpointMode.TRUNCATE,
                logger = busyLogs::add,
            )
        assertEquals(
            WalCheckpointResult(busy = true, logFrames = 12, checkpointedFrames = 3),
            result,
        )
        assertEquals(listOf("checkpoint:PRAGMA wal_checkpoint(TRUNCATE)"), busyRunner.calls)
        assertEquals(1, busyLogs.size)
        assertTrue(busyLogs.single().contains("busy=1"))

        val negLogs = mutableListOf<String>()
        val negRunner =
            RecordingRunner(
                checkpointResult =
                    WalCheckpointResult(busy = false, logFrames = -1, checkpointedFrames = -1)
            )
        val negResult =
            VaultSqliteDurability.runWalCheckpoint(
                negRunner,
                WalCheckpointMode.PASSIVE,
                logger = negLogs::add,
            )
        assertEquals(-1, negResult.logFrames)
        assertEquals(1, negLogs.size)
        assertTrue(negLogs.single().contains("negative frames"))

        // wal_checkpoint errors classify cleanly (never silently swallowed).
        val failingRunner =
            RecordingRunner(checkpointError = IOException("SQLITE_FULL (code 13): disk full"))
        assertThrows(VaultFullException::class.java) {
            VaultSqliteDurability.runWalCheckpoint(failingRunner, WalCheckpointMode.PASSIVE)
        }

        // enableWriteAheadLogging returning false emits a warning.
        val walFalseRunner =
            object : VaultPragmaRunner by RecordingRunner() {
                override fun enableWriteAheadLogging(): Boolean = false
            }
        val walLogs = mutableListOf<String>()
        VaultSqliteDurability.applyDurabilityPragmas(
            walFalseRunner,
            isNewDatabase = false,
            logger = walLogs::add,
        )
        assertTrue(walLogs.any { it.contains("enableWriteAheadLogging returned false") })
    }

    @Test
    fun storageFailureClassificationDistinguishesFullCorruptBusyAndIoWithoutFalsePositives() {
        assertTrue(
            MessageVault.classifyStorageFailure(SQLiteFullException("full")) is VaultFullException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(IOException("ENOSPC: No space left on device"))
                is VaultFullException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(IOException("EDQUOT: Disk quota exceeded"))
                is VaultFullException
        )
        // SQLITE_IOERR_WRITE (778) accompanied by ENOSPC classifies as VaultFullException, not
        // corrupt. Note: android.jar unit-test stubs drop SQLite*Exception.message, so test both
        // the real message-bearing IOException and a SQLiteDiskIOException subclass/cause chain.
        assertTrue(
            MessageVault.classifyStorageFailure(IOException("disk I/O error (code 778): ENOSPC"))
                is VaultFullException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(
                SQLiteDiskIOException("disk I/O error").apply {
                    initCause(IOException("ENOSPC: No space left on device"))
                }
            ) is VaultFullException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(SQLiteDiskIOException("disk I/O error"))
                is VaultIoException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(SQLiteDatabaseCorruptException("corrupt"))
                is VaultCorruptException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(RuntimeException("SQLITE_CORRUPT_VTAB (code 267)"))
                is VaultCorruptException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(IOException("file is not a database (code 26)"))
                is VaultCorruptException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(SQLiteDatabaseLockedException("locked"))
                is VaultBusyException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(SQLiteTableLockedException("table locked"))
                is VaultBusyException
        )
        assertTrue(
            MessageVault.classifyStorageFailure(IOException("SQLITE_BUSY_SNAPSHOT (code 517)"))
                is VaultBusyException
        )
        assertTrue(isTransientSqliteBusy(IOException("SQLITE_BUSY_SNAPSHOT (code 517)")))
        assertTrue(isTransientSqliteBusy(VaultBusyException()))
        assertFalse(isTransientSqliteBusy(VaultFullException()))
        assertFalse(isTransientSqliteBusy(VaultCorruptException()))

        // Regression check: code 266 (SQLITE_IOERR_READ) must classify as VaultIoException, NOT
        // SQLITE_NOTADB (code 26) -> VaultCorruptException!
        val readIo = MessageVault.classifyStorageFailure(IOException("disk I/O error (code 266)"))
        assertFalse(readIo is VaultCorruptException)
        assertTrue("code 266 must be VaultIoException, got $readIo", readIo is VaultIoException)
        assertEquals(266, (readIo as VaultIoException).sqliteCode)
        assertTrue(
            MessageVault.classifyStorageFailure(IOException("SQLITE_IOERR_FSYNC (code 1034)"))
                is VaultIoException
        )

        // Multi-code message: "Error code 0: (code 13): disk full" must detect code 13 -> FULL.
        val multiCode =
            MessageVault.classifyStorageFailure(IOException("Error code 0: (code 13): disk full"))
        assertTrue(multiCode is VaultFullException)
        assertEquals(13, (multiCode as VaultFullException).sqliteCode)
        assertTrue(
            MessageVault.classifyStorageFailure(IOException("disk full")) is VaultFullException
        )

        // Numeric boundary & substring non-matching codes must NOT misclassify.
        val unrelated1 = IOException("HTTP error code 110")
        val unrelated2 = IOException("status code 130")
        val unrelated3 = IOException("code 260")
        val unrelatedOverflow = IOException("code 999999999999999999999")
        assertTrue(MessageVault.classifyStorageFailure(unrelated1) === unrelated1)
        assertTrue(MessageVault.classifyStorageFailure(unrelated2) === unrelated2)
        assertTrue(MessageVault.classifyStorageFailure(unrelated3) === unrelated3)
        assertTrue(MessageVault.classifyStorageFailure(unrelatedOverflow) === unrelatedOverflow)

        // Cyclic cause chain terminates cleanly without StackOverflowError or hanging.
        val a = RuntimeException("outer")
        val b = IOException("inner", a)
        a.initCause(b)
        assertTrue(MessageVault.classifyStorageFailure(a) === a)
        assertFalse(VaultSqliteDurability.hasCause(a) { it is javax.crypto.AEADBadTagException })

        // StorageFaultLatch: suppresses auto-retry on FULL/CORRUPT, upgrades FULL -> CORRUPT,
        // never downgrades CORRUPT, never allows reload failure to overwrite storage banner.
        val latch = StorageFaultLatch()
        assertTrue(latch.canScheduleAutoRetry())
        assertTrue(latch.canRunSync())
        assertTrue(latch.shouldOverwriteNoticeOnReloadFailure(IOException("transient")))
        assertEquals(StorageFault.FULL, latch.record(IOException("ENOSPC")))
        assertFalse(latch.canScheduleAutoRetry())
        assertTrue(latch.canRunSync())
        assertFalse(
            latch.shouldOverwriteNoticeOnReloadFailure(IOException("unrelated reload fail"))
        )
        latch.clearIfRecoverable()
        assertEquals(null, latch.current)
        assertTrue(latch.canScheduleAutoRetry())
        assertFalse(latch.shouldOverwriteNoticeOnReloadFailure(IOException("SQLITE_FULL")))
        assertEquals(StorageFault.FULL, latch.current)
        assertEquals(StorageFault.CORRUPT, latch.record(IOException("SQLITE_CORRUPT (code 11)")))
        assertEquals(StorageFault.CORRUPT, latch.record(IOException("ENOSPC")))
        latch.clearIfRecoverable()
        assertEquals(StorageFault.CORRUPT, latch.current)
        assertFalse(latch.canRunSync())
        assertFalse(latch.canScheduleAutoRetry())
        latch.reset()
        assertEquals(null, latch.current)
    }

    @Test
    fun strictFlatJsonParserAcceptsValidUnicodeAndRejectsMalformedPayloads() {
        val parsed =
            StrictFlatJsonParser.parseObject(
                """{"type":"message","text":"Habari 👋 \uD83D\uDE80 \"ok\"","sent_at_ms":1700000000000,"zero":0,"opt":null}"""
                    .toByteArray(Charsets.UTF_8)
            )
        assertEquals("message", parsed.getString("type"))
        assertEquals("Habari 👋 🚀 \"ok\"", parsed.getString("text"))
        assertEquals(1_700_000_000_000L, parsed.getLong("sent_at_ms"))
        assertEquals(0L, parsed.getLong("zero"))
        assertTrue(parsed.isNull("opt"))

        val invalidSamples =
            listOf(
                """{"a":"1","a":"2"}""", // duplicate key
                """{"a":"1","\u0061":"2"}""", // escaped duplicate key
                """{"a":"1"} trailing""", // trailing bytes
                """{"a":"1",}""", // trailing comma
                """{"n":01}""", // leading zero
                """{"n":-0}""", // negative zero
                """{"n":-1}""", // negative number
                """{"n":1.5}""", // float
                """{"n":1e2}""", // scientific notation
                """{"n":9223372036854775808}""", // Long.MAX_VALUE + 1 overflow
                """{"b":true}""", // boolean
                """{"arr":[]}""", // array
                """{"obj":{}}""", // nested object
                "{\"s\":\"line\nbreak\"}", // unescaped control char
                """{"s":"\uD800"}""", // unpaired escaped high surrogate
                """{"s":"\uDC00"}""", // unpaired escaped low surrogate
                "{\"s\":\"\\u\u0660000\"}", // non-ASCII Arabic-Indic digit in \u escape
                "{\"s\":\"\\u\uFF11000\"}", // non-ASCII fullwidth digit in \u escape
                "{" + (1..17).joinToString(",") { "\"k$it\":\"v\"" } + "}", // MAX_FIELDS + 1
            )
        for (sample in invalidSamples) {
            assertThrows("Expected rejection for $sample", IOException::class.java) {
                StrictFlatJsonParser.parseObject(sample.toByteArray(Charsets.UTF_8))
            }
        }
        // Record exceeding maxBytes rejected cleanly.
        assertThrows(IOException::class.java) {
            StrictFlatJsonParser.parseObject(
                """{"s":"${"a".repeat(StrictFlatJsonParser.MAX_RECORD_BYTES)}"}"""
                    .toByteArray(Charsets.UTF_8)
            )
        }
        // Malformed UTF-8 byte sequence.
        assertThrows(Exception::class.java) {
            StrictFlatJsonParser.parseObject(
                byteArrayOf('{'.code.toByte(), 0xC3.toByte(), 0x28.toByte(), '}'.code.toByte())
            )
        }
    }

    @Test
    fun backupPbkdf2RunsOutsideTxEnforcesToctouZeroesKeysAndCleansPartialExports() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val password = "Correct-Horse-Battery-Staple-42"
        val dir = Files.createTempDirectory("vipi-a5-backup-").toFile()
        try {
            val backupFile = File(dir, "valid.vipihistory")
            val replacementFile = File(dir, "replacement.vipihistory")
            val exportTarget = File(dir, "existing.vipihistory")

            // 1. Export via real HistoryBackupStore (uses readTransaction).
            val sourceVault = TestVaultStore(account)
            val readTxCount = AtomicInteger(0)
            val countingSource =
                object : VaultStore by sourceVault {
                    override fun <T> readTransaction(block: () -> T): T {
                        readTxCount.incrementAndGet()
                        return sourceVault.transaction(block)
                    }
                }
            sourceVault.transaction {
                sourceVault.put(
                    "contact",
                    peer.toString(),
                    JSONObject()
                        .put("username", "amina_k")
                        .put("display_name", "Amina")
                        .toString()
                        .toByteArray(Charsets.UTF_8),
                )
                sourceVault.put(
                    "imported",
                    msgId.toString(),
                    JSONObject()
                        .put("type", "message")
                        .put("id", msgId.toString())
                        .put("peer_id", peer.toString())
                        .put("direction", "incoming")
                        .put("sent_at_ms", 1_765_000_000_000L)
                        .put("text", "Habari rafiki! café 日本語")
                        .toString()
                        .toByteArray(Charsets.UTF_8),
                )
            }
            val summary = HistoryBackupStore(countingSource).export(backupFile, password)
            assertEquals(HistoryBackupCodec.Summary(1, 1), summary)
            assertEquals(1, readTxCount.get())

            // Create a SECOND valid backup with identical account, peer, message ID, and summary,
            // but different text (same Summary, different SHA-256).
            HistoryBackupCodec.write(replacementFile, password, account) { emit ->
                emit(
                    JSONObject()
                        .put("type", "peer")
                        .put("id", peer.toString())
                        .put("username", "amina_k")
                        .put("display_name", "Amina")
                )
                emit(
                    JSONObject()
                        .put("type", "message")
                        .put("id", msgId.toString())
                        .put("peer_id", peer.toString())
                        .put("direction", "incoming")
                        .put("sent_at_ms", 1_765_000_000_000L)
                        .put("text", "SWAPPED_BACKUP_CONTENT")
                )
            }

            // 2. Real validate + inspect/merge target vault with sentinel transport records.
            val targetVault = TestVaultStore(account)
            targetVault.transaction { targetVault.put("signal", "sentinel", byteArrayOf(9, 8, 7)) }
            val store = HistoryBackupStore(targetVault)
            val confirmed = store.validate(backupFile, password)
            assertEquals(summary, confirmed.summary)

            // 3. Pre-check SHA-256 mismatch fails closed BEFORE opening any vault transaction.
            val txCount = AtomicInteger(0)
            val txObserverVault =
                object : VaultStore by targetVault {
                    override fun <T> transaction(block: () -> T): T {
                        txCount.incrementAndGet()
                        return targetVault.transaction(block)
                    }
                }
            assertThrows(HistoryBackupCodec.BackupIntegrityChangedException::class.java) {
                HistoryBackupStore(txObserverVault).merge(replacementFile, password, confirmed)
            }
            assertEquals("Mismatch must fail before opening vault tx", 0, txCount.get())
            targetVault.transaction { assertTrue(targetVault.ids("imported").isEmpty()) }

            // 4. Prove PBKDF2 runs strictly OUTSIDE vault.transaction by running a concurrent
            // transaction on targetVault immediately after merge() starts.
            val executor = Executors.newSingleThreadExecutor()
            try {
                val mergeStarted = CountDownLatch(1)
                val concurrentTxFinishedNanos = AtomicLong(0L)
                val mergeTxEnteredNanos = AtomicLong(0L)
                val lockAwareVault =
                    object : VaultStore by targetVault {
                        override fun <T> transaction(block: () -> T): T {
                            mergeTxEnteredNanos.set(System.nanoTime())
                            return targetVault.transaction(block)
                        }
                    }
                val future =
                    executor.submit<HistoryBackupStore.Imported> {
                        HistoryBackupStore(lockAwareVault).merge(backupFile, password, confirmed) {
                            mergeStarted.countDown()
                        }
                    }
                assertTrue(mergeStarted.await(5, TimeUnit.SECONDS))
                targetVault.transaction {
                    targetVault.put("local", "concurrent-marker", byteArrayOf(1))
                }
                concurrentTxFinishedNanos.set(System.nanoTime())
                val imported = future.get(30, TimeUnit.SECONDS)
                assertEquals(HistoryBackupStore.Imported(1, 0), imported)
                assertTrue(
                    "Concurrent tx must complete without blocking on merge's PBKDF2",
                    concurrentTxFinishedNanos.get() < mergeTxEnteredNanos.get(),
                )
            } finally {
                executor.shutdownNow()
            }

            // 5a. Simulate path-swap TOCTOU (unlink + recreate new inode): pinned FileChannel in
            // PreparedRead guarantees only the confirmed original inode is imported — NEVER the
            // swapped replacement content.
            val pathSwapVault = TestVaultStore(account)
            pathSwapVault.transaction {
                pathSwapVault.put("signal", "sentinel", byteArrayOf(4, 5, 6))
            }
            val pathSwapFile = File(dir, "path-swap.vipihistory")
            backupFile.copyTo(pathSwapFile, overwrite = true)
            val pathSwapConfirmed =
                HistoryBackupStore(pathSwapVault).validate(pathSwapFile, password)
            val swapped = AtomicInteger(0)
            val pathSwapWrapper =
                object : VaultStore by pathSwapVault {
                    override fun <T> transaction(block: () -> T): T {
                        if (swapped.compareAndSet(0, 1)) {
                            replacementFile.copyTo(pathSwapFile, overwrite = true)
                        }
                        return pathSwapVault.transaction(block)
                    }
                }
            val swapResult =
                HistoryBackupStore(pathSwapWrapper).merge(pathSwapFile, password, pathSwapConfirmed)
            assertEquals(HistoryBackupStore.Imported(1, 0), swapResult)
            pathSwapVault.transaction {
                val importedJson =
                    JSONObject(
                        requireNotNull(pathSwapVault.get("imported", msgId.toString()))
                            .toString(Charsets.UTF_8)
                    )
                assertEquals("Habari rafiki! café 日本語", importedJson.getString("text"))
                assertArrayEquals(byteArrayOf(4, 5, 6), pathSwapVault.get("signal", "sentinel"))
            }

            // 5b. Simulate in-place inode mutation right before tx read: streaming SHA-256 inside
            // inspectWithPrepared catches the mutated bytes and rolls back completely.
            val toctouVault = TestVaultStore(account)
            toctouVault.transaction { toctouVault.put("signal", "sentinel", byteArrayOf(4, 5, 6)) }
            val raceFile = File(dir, "race.vipihistory")
            backupFile.copyTo(raceFile, overwrite = true)
            val raceConfirmed = HistoryBackupStore(toctouVault).validate(raceFile, password)
            val mutated = AtomicInteger(0)
            val raceWrapper =
                object : VaultStore by toctouVault {
                    override fun <T> transaction(block: () -> T): T {
                        if (mutated.compareAndSet(0, 1)) {
                            // Overwrite the SAME inode in-place without unlinking.
                            java.io.FileOutputStream(raceFile, false).use { out ->
                                out.write(replacementFile.readBytes())
                                out.fd.sync()
                            }
                        }
                        return toctouVault.transaction(block)
                    }
                }
            assertThrows(HistoryBackupCodec.BackupIntegrityChangedException::class.java) {
                HistoryBackupStore(raceWrapper).merge(raceFile, password, raceConfirmed)
            }
            toctouVault.transaction {
                assertTrue(
                    "TOCTOU rollback must leave zero imported rows",
                    toctouVault.ids("imported").isEmpty(),
                )
                assertTrue(
                    "TOCTOU rollback must leave zero imported peers",
                    toctouVault.ids("imported-peer").isEmpty(),
                )
                assertArrayEquals(byteArrayOf(4, 5, 6), toctouVault.get("signal", "sentinel"))
            }

            // 5c. Symlink backup file fails closed on read/prepareRead/write.
            val symlinkTarget = File(dir, "link.vipihistory")
            Files.createSymbolicLink(symlinkTarget.toPath(), backupFile.toPath())
            assertThrows(IllegalArgumentException::class.java) {
                HistoryBackupCodec.prepareRead(symlinkTarget, password)
            }
            assertThrows(IllegalArgumentException::class.java) {
                HistoryBackupCodec.read(symlinkTarget, password, account)
            }
            assertThrows(IllegalArgumentException::class.java) {
                HistoryBackupCodec.write(symlinkTarget, password, account) {}
            }

            // 6. Key buffer zeroing on both success and mid-stream failure.
            val preparedOk = HistoryBackupCodec.prepareRead(backupFile, password, confirmed.sha256)
            assertTrue(
                "Derived key must be non-zero before use",
                preparedOk.key.any { it != 0.toByte() },
            )
            val inspected = HistoryBackupCodec.inspectWithPrepared(backupFile, preparedOk, account)
            assertEquals(confirmed, inspected)
            assertTrue(
                "Derived key must be zeroed after success",
                preparedOk.key.all { it == 0.toByte() },
            )

            val preparedFail =
                HistoryBackupCodec.prepareRead(backupFile, password, confirmed.sha256)
            assertTrue(preparedFail.key.any { it != 0.toByte() })
            assertThrows(IllegalStateException::class.java) {
                HistoryBackupCodec.inspectWithPrepared(
                    backupFile,
                    preparedFail,
                    account,
                    check = { throw IllegalStateException("cancelled") },
                )
            }
            assertTrue(
                "Derived key must be zeroed after failure",
                preparedFail.key.all { it == 0.toByte() },
            )

            // 7. Partial temp file cleanup & existing backup preservation when write() fails.
            val existingSentinel = "KEEP_EXISTING_BACKUP".toByteArray(Charsets.UTF_8)
            exportTarget.writeBytes(existingSentinel)
            assertThrows(IllegalStateException::class.java) {
                var emitted = 0
                HistoryBackupCodec.write(
                    exportTarget,
                    password,
                    account,
                    check = { if (emitted >= 1) throw IllegalStateException("disk glitch") },
                ) { emit ->
                    emit(
                        JSONObject()
                            .put("type", "peer")
                            .put("id", peer.toString())
                            .put("username", JSONObject.NULL)
                            .put("display_name", JSONObject.NULL)
                    )
                    emitted++
                    emit(
                        JSONObject()
                            .put("type", "message")
                            .put("id", msgId.toString())
                            .put("peer_id", peer.toString())
                            .put("direction", "incoming")
                            .put("sent_at_ms", 1_000L)
                            .put("text", "boom")
                    )
                }
            }
            assertArrayEquals(existingSentinel, exportTarget.readBytes())
            val leftoverPartials = dir.listFiles().orEmpty().filter { it.name.endsWith(".partial") }
            assertTrue(
                "No .partial temp files may remain: $leftoverPartials",
                leftoverPartials.isEmpty(),
            )

            // 8. Pre-existing 0-byte export target must NOT be deleted on failure.
            val zeroTarget =
                File(dir, "preexisting-empty.vipihistory").apply { writeBytes(ByteArray(0)) }
            assertTrue(zeroTarget.isFile && zeroTarget.length() == 0L)
            assertThrows(IllegalStateException::class.java) {
                HistoryBackupCodec.write(
                    zeroTarget,
                    password,
                    account,
                    check = { throw IllegalStateException("fail before emit") },
                ) {}
            }
            assertTrue("Pre-existing 0-byte target must stay intact", zeroTarget.isFile)
            assertEquals(0L, zeroTarget.length())
            assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".partial") })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mediaContainerBoundsAndInLoopRemuxCapsRejectHostileInputs() {
        val dir = Files.createTempDirectory("vipi-a5-media-").toFile()
        try {
            // Valid minimal MP4 (ftyp + moov/meta(QuickTime + ISO)/stbl/stsz + mdat).
            val ftyp =
                bmffBox("ftyp", "isom\u0000\u0000\u0200\u0000isom".toByteArray(Charsets.ISO_8859_1))
            val stszValid = bmffFullBox("stsz", intBe(0) + intBe(2) + intBe(10) + intBe(12))
            val qtMeta = bmffBox("meta", bmffBox("hdlr", ByteArray(16)))
            val isoMeta = bmffFullBox("meta", bmffBox("hdlr", ByteArray(16)))
            val validMp4 =
                File(dir, "valid.mp4").apply {
                    writeBytes(
                        ftyp +
                            bmffBox(
                                "moov",
                                qtMeta +
                                    isoMeta +
                                    bmffBox(
                                        "trak",
                                        bmffBox(
                                            "mdia",
                                            bmffBox("minf", bmffBox("stbl", stszValid)),
                                        ),
                                    ),
                            ) +
                            bmffBox("mdat", ByteArray(22))
                    )
                }
            MediaContainerBounds.validateIsoBmffBounds(validMp4)

            // Nested zero-size box inside moov must fail closed.
            val nestedZero =
                File(dir, "nested-zero.mp4").apply {
                    writeBytes(
                        ftyp + bmffBox("moov", intBe(0) + "free".toByteArray(Charsets.ISO_8859_1))
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(nestedZero)
            }

            // Box size < 8 must fail closed.
            val tinyBox =
                File(dir, "tiny.mp4").apply {
                    writeBytes(intBe(4) + "free".toByteArray(Charsets.ISO_8859_1))
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(tinyBox)
            }

            // Box extending past EOF must fail closed.
            val truncatedBox =
                File(dir, "trunc.mp4").apply {
                    writeBytes(intBe(1024) + "ftyp".toByteArray(Charsets.ISO_8859_1) + ByteArray(8))
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(truncatedBox)
            }

            // Deep nesting (> 16) must fail closed.
            var deep = bmffBox("free", ByteArray(4))
            repeat(MediaContainerBounds.MAX_BMFF_DEPTH + 2) { deep = bmffBox("moov", deep) }
            val deepFile = File(dir, "deep.mp4").apply { writeBytes(ftyp + deep) }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(deepFile)
            }

            // Box count bomb (> MAX_BMFF_BOXES) must fail closed quickly.
            val boxBomb =
                File(dir, "bomb.mp4").apply {
                    val out = ByteArrayOutputStream()
                    out.write(ftyp)
                    val freeBox = bmffBox("free", ByteArray(0))
                    repeat(MediaContainerBounds.MAX_BMFF_BOXES + 5) { out.write(freeBox) }
                    writeBytes(out.toByteArray())
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(boxBomb)
            }

            // stsz declaring 500k samples in a tiny file must fail closed.
            val sampleBomb =
                File(dir, "stsz-bomb.mp4").apply {
                    val badStsz = bmffFullBox("stsz", intBe(4) + intBe(500_000))
                    writeBytes(ftyp + bmffBox("moov", bmffBox("stbl", badStsz)))
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(sampleBomb)
            }

            // trun declaring huge sample count and truncated stts/trun/stz2 tables must fail
            // closed.
            val trunBomb =
                File(dir, "trun-bomb.mp4").apply {
                    val badTrun = bmffFullBox("trun", intBe(0x7FFF_FFFF))
                    writeBytes(ftyp + bmffBox("moof", bmffBox("traf", badTrun)))
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(trunBomb)
            }

            val sttsTrunc =
                File(dir, "stts-trunc.mp4").apply {
                    val badStts = bmffFullBox("stts", intBe(10) + ByteArray(8))
                    writeBytes(ftyp + bmffBox("moov", bmffBox("stbl", badStts)))
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(sttsTrunc)
            }

            val trunTrunc =
                File(dir, "trun-trunc.mp4").apply {
                    // flags=0x000200 (sample_size: 4 bytes/sample), sample_count=10, only 4 bytes
                    // payload.
                    val badTrun = bmffBox("trun", intBe(0x000200) + intBe(10) + intBe(16))
                    writeBytes(ftyp + bmffBox("moof", bmffBox("traf", badTrun)))
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(trunTrunc)
            }

            val stz2Bomb =
                File(dir, "stz2-bomb.mp4").apply {
                    // field_size=8, sample_count=300_000 (> MAX_BMFF_TABLE_ENTRIES)
                    val badStz2 =
                        bmffBox("stz2", byteArrayOf(0, 0, 0, 0, 0, 0, 0, 8) + intBe(300_000))
                    writeBytes(ftyp + bmffBox("moov", bmffBox("stbl", badStz2)))
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateIsoBmffBounds(stz2Bomb)
            }

            // Proprietary non-hdlr meta box skipped safely without mis-shifting +4.
            val customMetaMp4 =
                File(dir, "custom-meta.mp4").apply {
                    val customMeta =
                        bmffBox("meta", "ABCD1234EFGH5678".toByteArray(Charsets.ISO_8859_1))
                    writeBytes(ftyp + bmffBox("moov", customMeta))
                }
            MediaContainerBounds.validateIsoBmffBounds(customMetaMp4)

            // Valid minimal JPEG vs dimension bomb, segment bomb, and trailing 0xFF.
            val validJpeg =
                File(dir, "valid.jpg").apply {
                    writeBytes(
                        byteArrayOf(
                            0xFF.toByte(),
                            0xD8.toByte(),
                            0xFF.toByte(),
                            0xC0.toByte(),
                            0x00,
                            0x08,
                            0x08,
                            0x00,
                            0x40,
                            0x00,
                            0x40,
                            0x01,
                            0xFF.toByte(),
                            0xDA.toByte(),
                            0x00,
                            0x02,
                        )
                    )
                }
            MediaContainerBounds.validateImageContainerBounds(validJpeg)

            val hugeJpeg =
                File(dir, "huge.jpg").apply {
                    // 20000 x 20000 in SOF0 (0x4E20 x 0x4E20)
                    writeBytes(
                        byteArrayOf(
                            0xFF.toByte(),
                            0xD8.toByte(),
                            0xFF.toByte(),
                            0xC0.toByte(),
                            0x00,
                            0x08,
                            0x08,
                            0x4E,
                            0x20,
                            0x4E,
                            0x20,
                            0x01,
                            0xFF.toByte(),
                            0xD9.toByte(),
                        )
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(hugeJpeg)
            }

            val segBombJpeg =
                File(dir, "segbomb.jpg").apply {
                    val out = ByteArrayOutputStream()
                    out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
                    repeat(MediaContainerBounds.MAX_IMAGE_SEGMENTS + 10) {
                        out.write(byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0x00, 0x02))
                    }
                    out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
                    writeBytes(out.toByteArray())
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(segBombJpeg)
            }

            val trailingFfJpeg =
                File(dir, "trailing-ff.jpg").apply {
                    writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(trailingFfJpeg)
            }

            // Valid minimal PNG vs 100 MP decompression-bomb IHDR, zlib zTXt/iCCP bombs, non-zero
            // IEND, and truncated PNG.
            val pngSig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            val validPng =
                File(dir, "valid.png").apply {
                    writeBytes(
                        pngSig +
                            pngChunk("IHDR", intBe(64) + intBe(64) + ByteArray(5)) +
                            pngChunk("IEND", ByteArray(0))
                    )
                }
            MediaContainerBounds.validateImageContainerBounds(validPng)

            val bombPng =
                File(dir, "bomb.png").apply {
                    writeBytes(
                        pngSig +
                            pngChunk("IHDR", intBe(10_000) + intBe(10_000) + ByteArray(5)) +
                            pngChunk("IEND", ByteArray(0))
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(bombPng)
            }

            val truncPng =
                File(dir, "trunc.png").apply {
                    writeBytes(pngSig + pngChunk("IHDR", intBe(64) + intBe(64) + ByteArray(5)))
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(truncPng)
            }

            // Small valid zTXt chunk passes while a 1.2 MiB zero-inflating zlib zTXt/iCCP bomb
            // (~1.5 KB compressed!) fails closed before ImageDecoder.
            val smallCompressed = deflateBytes("ok".repeat(32).toByteArray(Charsets.UTF_8))
            val validZtxtPng =
                File(dir, "valid-ztxt.png").apply {
                    val payload =
                        "Comment".toByteArray(Charsets.ISO_8859_1) +
                            byteArrayOf(0, 0) +
                            smallCompressed
                    writeBytes(
                        pngSig +
                            pngChunk("IHDR", intBe(64) + intBe(64) + ByteArray(5)) +
                            pngChunk("zTXt", payload) +
                            pngChunk("IEND", ByteArray(0))
                    )
                }
            MediaContainerBounds.validateImageContainerBounds(validZtxtPng)

            val bombCompressed = deflateBytes(ByteArray(1_250_000))
            assertTrue("Expected >100x compression bomb", bombCompressed.size < 16_000)
            for (chunkType in listOf("zTXt", "iCCP")) {
                val zlibBombPng =
                    File(dir, "zlib-bomb-$chunkType.png").apply {
                        val payload =
                            "key".toByteArray(Charsets.ISO_8859_1) +
                                byteArrayOf(0, 0) +
                                bombCompressed
                        writeBytes(
                            pngSig +
                                pngChunk("IHDR", intBe(64) + intBe(64) + ByteArray(5)) +
                                pngChunk(chunkType, payload) +
                                pngChunk("IEND", ByteArray(0))
                        )
                    }
                assertThrows(
                    "PNG $chunkType zlib bomb must be rejected",
                    IllegalArgumentException::class.java,
                ) {
                    MediaContainerBounds.validateImageContainerBounds(zlibBombPng)
                }
            }

            val nonZeroIendPng =
                File(dir, "nonzero-iend.png").apply {
                    writeBytes(
                        pngSig +
                            pngChunk("IHDR", intBe(64) + intBe(64) + ByteArray(5)) +
                            pngChunk("IEND", byteArrayOf(1))
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(nonZeroIendPng)
            }

            // Adversarial HEIC ispe extent > photo cap.
            val heicFtyp =
                bmffBox("ftyp", "heic\u0000\u0000\u0000\u0000heic".toByteArray(Charsets.ISO_8859_1))
            val badIspe = bmffFullBox("ispe", intBe(20_000) + intBe(20_000))
            val badHeic =
                File(dir, "bomb.heic").apply {
                    writeBytes(
                        heicFtyp +
                            bmffFullBox(
                                "meta",
                                bmffBox("hdlr", ByteArray(12)) +
                                    bmffBox("iprp", bmffBox("ipco", badIspe)),
                            )
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(badHeic)
            }

            // Adversarial WebP VP8X huge canvas (20000x20000 -> encoded as 19999 = 0x004E1F LE).
            val vp8x =
                "VP8X".toByteArray(Charsets.ISO_8859_1) +
                    intLe(10) +
                    byteArrayOf(0, 0, 0, 0, 0x1F, 0x4E, 0x00, 0x1F, 0x4E, 0x00)
            val badWebp =
                File(dir, "bomb.webp").apply {
                    writeBytes(
                        "RIFF".toByteArray(Charsets.ISO_8859_1) +
                            intLe(4 + vp8x.size) +
                            "WEBP".toByteArray(Charsets.ISO_8859_1) +
                            vp8x
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(badWebp)
            }

            // Empty 12-byte WebP, truncated VP8X, oversized lossy VP8 , and oversized lossless
            // VP8L.
            val emptyWebp =
                File(dir, "empty.webp").apply {
                    writeBytes(
                        "RIFF".toByteArray(Charsets.ISO_8859_1) +
                            intLe(4) +
                            "WEBP".toByteArray(Charsets.ISO_8859_1)
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(emptyWebp)
            }

            val truncVp8x =
                "VP8X".toByteArray(Charsets.ISO_8859_1) + intLe(4) + byteArrayOf(0, 0, 0, 0)
            val truncVp8xFile =
                File(dir, "trunc-vp8x.webp").apply {
                    writeBytes(
                        "RIFF".toByteArray(Charsets.ISO_8859_1) +
                            intLe(4 + truncVp8x.size) +
                            "WEBP".toByteArray(Charsets.ISO_8859_1) +
                            truncVp8x
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(truncVp8xFile)
            }

            // VP8 keyframe with 16383 x 16383 (0x3FFF x 0x3FFF -> 268 MP > 64 MP cap).
            val vp8Huge =
                "VP8 ".toByteArray(Charsets.ISO_8859_1) +
                    intLe(10) +
                    byteArrayOf(
                        0x00,
                        0x00,
                        0x00,
                        0x9D.toByte(),
                        0x01,
                        0x2A,
                        0xFF.toByte(),
                        0x3F,
                        0xFF.toByte(),
                        0x3F,
                    )
            val vp8HugeFile =
                File(dir, "vp8-huge.webp").apply {
                    writeBytes(
                        "RIFF".toByteArray(Charsets.ISO_8859_1) +
                            intLe(4 + vp8Huge.size) +
                            "WEBP".toByteArray(Charsets.ISO_8859_1) +
                            vp8Huge
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(vp8HugeFile)
            }

            // VP8L lossless with width=16384, height=16384 -> bits = 0x0FFF_FFFF.
            val vp8lHuge =
                "VP8L".toByteArray(Charsets.ISO_8859_1) +
                    intLe(5) +
                    byteArrayOf(0x2F, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x0F)
            val vp8lHugeFile =
                File(dir, "vp8l-huge.webp").apply {
                    writeBytes(
                        "RIFF".toByteArray(Charsets.ISO_8859_1) +
                            intLe(4 + vp8lHuge.size) +
                            "WEBP".toByteArray(Charsets.ISO_8859_1) +
                            vp8lHuge
                    )
                }
            assertThrows(IllegalArgumentException::class.java) {
                MediaContainerBounds.validateImageContainerBounds(vp8lHugeFile)
            }

            // In-loop copySamplesBounded: valid stream, infinite skipped track, sample cap, byte
            // cap, single-sample cap.
            val written = mutableListOf<Int>()
            var idx = 0
            val sizes = intArrayOf(100, 200, 300)
            val ok =
                MediaMetadataStripper.copySamplesBounded(
                    maxSamples = 10,
                    maxBytes = 1000L,
                    maxIterations = 20,
                    maxSingleSampleBytes = 500,
                    currentTrack = { if (idx < sizes.size) 0 else -1 },
                    isSelectedTrack = { it == 0 },
                    sampleSize = { sizes[idx] },
                    writeSample = { _, size -> written.add(size) },
                    advance = { idx++ },
                )
            assertEquals(MediaMetadataStripper.CopySamplesResult(3, 600L, 3), ok)
            assertEquals(listOf(100, 200, 300), written)

            assertThrows(IllegalArgumentException::class.java) {
                MediaMetadataStripper.copySamplesBounded(
                    maxIterations = 50,
                    currentTrack = { 99 }, // infinite unknown track loop
                    isSelectedTrack = { false },
                    sampleSize = { 1 },
                    writeSample = { _, _ -> },
                    advance = {},
                )
            }
            assertThrows(IllegalArgumentException::class.java) {
                MediaMetadataStripper.copySamplesBounded(
                    maxSamples = 3,
                    maxIterations = 50,
                    currentTrack = { 0 },
                    isSelectedTrack = { true },
                    sampleSize = { 10 },
                    writeSample = { _, _ -> },
                    advance = {},
                )
            }
            assertThrows(IllegalArgumentException::class.java) {
                MediaMetadataStripper.copySamplesBounded(
                    maxSamples = 10,
                    maxBytes = 250L,
                    maxIterations = 50,
                    currentTrack = { 0 },
                    isSelectedTrack = { true },
                    sampleSize = { 100 },
                    writeSample = { _, _ -> },
                    advance = {},
                )
            }
            assertThrows(IllegalArgumentException::class.java) {
                MediaMetadataStripper.copySamplesBounded(
                    maxSingleSampleBytes = 64,
                    currentTrack = { 0 },
                    isSelectedTrack = { true },
                    sampleSize = { 65 },
                    writeSample = { _, _ -> },
                    advance = {},
                )
            }

            // Spinning zero-byte InputStream fails closed cleanly.
            val spinning =
                object : InputStream() {
                    override fun read(): Int = 0

                    override fun read(b: ByteArray, off: Int, len: Int): Int = 0
                }
            val tmpOut = File(dir, "spin.out")
            assertThrows(IllegalArgumentException::class.java) {
                MediaMetadataStripper.copyBoundedToTempFile(spinning, tmpOut, maxBytes = 1024L)
            }
            assertFalse("Failed copyBoundedToTempFile must delete output file", tmpOut.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun deflateBytes(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        try {
            deflater.setInput(input)
            deflater.finish()
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun intBe(value: Int): ByteArray =
        ByteArrayOutputStream(4).also { DataOutputStream(it).writeInt(value) }.toByteArray()

    private fun intLe(value: Int): ByteArray =
        byteArrayOf(
            (value and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte(),
            ((value ushr 16) and 0xFF).toByte(),
            ((value ushr 24) and 0xFF).toByte(),
        )

    private fun bmffBox(type: String, payload: ByteArray): ByteArray =
        intBe(8 + payload.size) + type.toByteArray(Charsets.ISO_8859_1) + payload

    private fun bmffFullBox(type: String, payload: ByteArray): ByteArray =
        bmffBox(type, ByteArray(4) + payload)

    private fun pngChunk(type: String, payload: ByteArray): ByteArray =
        intBe(payload.size) + type.toByteArray(Charsets.ISO_8859_1) + payload + ByteArray(4)
}
