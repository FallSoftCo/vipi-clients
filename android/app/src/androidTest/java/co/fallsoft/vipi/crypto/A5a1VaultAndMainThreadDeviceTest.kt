package co.fallsoft.vipi.crypto

import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.chat.ConversationHistory
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A5a1VaultAndMainThreadDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun messageVaultAppliesWalDurabilityPragmasAndPreservesCorruptFileOnDevice() {
        val account = UUID.randomUUID()
        val root = File(context.cacheDir, "a5a1-vault-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root
            }
        try {
            val dbFile: File
            MessageVault(isolated, account).use { vault ->
                dbFile = vault.file
                assertTrue(dbFile.isFile)
                vault.transaction { vault.put("local", "probe", "ok".toByteArray(Charsets.UTF_8)) }
            }
            // Verify raw on-disk SQLite file header (offsets 18 & 19 == 2 for WAL mode) so
            // Android's openDatabase(OPEN_READWRITE) default TRUNCATE override doesn't mask it.
            val header = dbFile.inputStream().use { input -> ByteArray(20).also { input.read(it) } }
            assertEquals("SQLite file write version must be WAL (2)", 2, header[18].toInt())
            assertEquals("SQLite file read version must be WAL (2)", 2, header[19].toInt())
            // Verify auto_vacuum=INCREMENTAL (2) via a WAL-enabled connection.
            SQLiteDatabase.openDatabase(
                    dbFile.path,
                    null,
                    SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING,
                )
                .use { db ->
                    val journalMode =
                        db.rawQuery("PRAGMA journal_mode", null).use { c ->
                            if (c.moveToFirst()) c.getString(0).lowercase() else ""
                        }
                    assertEquals("wal", journalMode)
                    val autoVacuum =
                        db.rawQuery("PRAGMA auto_vacuum", null).use { c ->
                            if (c.moveToFirst()) c.getLong(0) else -1L
                        }
                    assertEquals(2L, autoVacuum) // INCREMENTAL
                }

            // Overwrite DB header with garbage; non-destructive handler MUST throw
            // VaultCorruptException and MUST NOT delete or truncate the corrupt file.
            val sentinel =
                "CORRUPT_SQLITE_BYTES_MUST_SURVIVE_OPEN_ON_ARM64".toByteArray(Charsets.UTF_8)
            File(dbFile.path + "-wal").delete()
            File(dbFile.path + "-shm").delete()
            dbFile.writeBytes(sentinel)
            assertThrows(VaultCorruptException::class.java) {
                MessageVault(isolated, account).use {}
            }
            assertTrue("Corrupt DB file must remain on disk", dbFile.isFile)
            assertArrayEquals(sentinel, dbFile.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun utf8ByteBoundsMatchesArtRuntimeAndDraftDebouncerPersistsOffMain() = runBlocking {
        // Real ART UTF-8 byte-count parity including lone surrogates.
        val artSamples =
            listOf(
                "",
                "a".repeat(32768),
                "a".repeat(32769),
                "界".repeat(10922),
                "界".repeat(10923),
                "😀".repeat(8192),
                "😀".repeat(8193),
                "\uD800".repeat(10922),
                "\uD800".repeat(10923),
            )
        for (sample in artSamples) {
            assertEquals(
                sample.toByteArray(Charsets.UTF_8).size > 32768,
                Utf8ByteBounds.exceeds(sample, 32768),
            )
        }

        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val root = File(context.cacheDir, "a5a1-draft-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root
            }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            MessageVault(isolated, account).use { vault ->
                val history = ConversationHistory(vault)
                val writeThread = AtomicReference<String>("")
                val debouncer =
                    DraftPersistenceDebouncer(
                        scope = scope,
                        ioDispatcher = Dispatchers.IO,
                        debounceMs = 250L,
                        persist = { p, text ->
                            writeThread.set(Thread.currentThread().name)
                            history.saveComposeDraft(text, p)
                        },
                        clearOnDiscard = { p -> history.clearComposeDraft(p) },
                    )
                debouncer.schedule(peer, "alpha")
                debouncer.schedule(peer, "alpha beta")
                debouncer.flushAndJoin(peer)
                assertFalse(
                    "Draft write must not run on Android main thread: ${writeThread.get()}",
                    writeThread.get() == "main",
                )
                assertEquals("alpha beta", history.composeDraft(peer))
                debouncer.discard(peer)?.join()
                assertEquals("", history.composeDraft(peer))
                debouncer.close()
            }
        } finally {
            scope.cancel()
            root.deleteRecursively()
        }
    }
}
