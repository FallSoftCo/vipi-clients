package co.fallsoft.vipi.chat

import android.content.ContextWrapper
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ConversationTimelinePaginationUnitTest {
    private fun sampleItem(
        peer: UUID,
        createdAt: Long,
        cursor: String,
        id: UUID = UUID.randomUUID(),
    ): ChatItem =
        ChatItem(
            id = id,
            peer = peer,
            text = "msg-$cursor",
            createdAt = createdAt,
            outgoing = false,
            state = "received",
            cursor = cursor,
        )

    @Test
    fun fetchAndMergeEarlierTimelinePageRunsOnIoDispatcherAndPreservesAnchorIndex() = runBlocking {
        val peer = UUID.randomUUID()
        val ioExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "vipi-test-io-thread") }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        val callerThread = Thread.currentThread().name
        val observedFetchThread = AtomicReference<String>()
        val observedBeforeCursor = AtomicReference<String?>()
        try {
            val anchorId = UUID.randomUUID()
            val newer =
                listOf(
                    sampleItem(
                        peer,
                        createdAt = 1_700_000_030_000L,
                        cursor = "0030",
                        id = anchorId,
                    ),
                    sampleItem(peer, createdAt = 1_700_000_040_000L, cursor = "0040"),
                )
            val olderPage =
                listOf(
                    sampleItem(peer, createdAt = 1_700_000_010_000L, cursor = "0010"),
                    sampleItem(peer, createdAt = 1_700_000_020_000L, cursor = "0020"),
                    // Duplicate of anchorId should be deduplicated cleanly.
                    sampleItem(
                        peer,
                        createdAt = 1_700_000_030_000L,
                        cursor = "0030",
                        id = anchorId,
                    ),
                )

            val result =
                fetchAndMergeEarlierTimelinePage(
                    ioDispatcher = ioDispatcher,
                    currentMessages = newer,
                    anchorKey = anchorId,
                    unreadDigest = null,
                    fetchPage = { before ->
                        observedFetchThread.set(Thread.currentThread().name)
                        observedBeforeCursor.set(before)
                        olderPage
                    },
                )

            assertTrue(
                "Expected IO dispatcher thread, got ${observedFetchThread.get()}",
                observedFetchThread.get().startsWith("vipi-test-io-thread"),
            )
            assertNotEquals(callerThread, observedFetchThread.get())
            assertEquals("0030", observedBeforeCursor.get())
            assertFalse(result.earlierAvailable)
            assertEquals(4, result.merged.size)
            assertEquals(listOf("0010", "0020", "0030", "0040"), result.merged.map { it.cursor })
            // Leading history-header (1) + DayDivider (1) + 2 older items (2) -> anchor at index 4.
            assertEquals(4, result.targetIndex)
            assertEquals(listOf("0010", "0020"), result.newOlderItems.map { it.cursor })

            // Concurrent deletion during IO must NOT be resurrected when re-merging newOlderItems.
            val latestAfterDeletion = listOf(newer[0]) // newer[1] ("0040") deleted concurrently
            val (remerged, remergedIndex) =
                mergeNewOlderTimelineItems(
                    newOlderItems = result.newOlderItems,
                    latestMessages = latestAfterDeletion,
                    anchorKey = anchorId,
                    unreadDigest = null,
                )
            assertEquals(listOf("0010", "0020", "0030"), remerged.map { it.cursor })
            assertEquals(4, remergedIndex)
        } finally {
            ioDispatcher.close()
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun broadcastVoicePostcardFailsClosedWhenRemotePeersRequireUploadAndTransportMissing() =
        runBlocking {
            val tempDir = Files.createTempDirectory("vipi-voice-postcard-fail-closed").toFile()
            val fakeAudio = File(tempDir, "clip.m4a").apply { writeBytes(ByteArray(128) { 7 }) }
            val fakeContext =
                object : ContextWrapper(null) {
                    override fun getCacheDir(): File = tempDir

                    override fun getSystemService(name: String): Any? = null
                }
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val controller = BroadcastVoicePostcardController(fakeContext, scope)
                try {
                    controller.encryptUploadAndBuildContent(
                        chat = null,
                        file = fakeAudio,
                        durMs = 2_000L,
                        samples = listOf(20, 40, 60),
                        api = null,
                        device = null,
                        transport = null,
                        requireRemoteUpload = true,
                    )
                    fail("Expected fail-closed IllegalStateException when remote upload missing")
                } catch (expected: IllegalStateException) {
                    assertTrue(expected.message.orEmpty().contains("Connect"))
                }
                val cachedVoiceFiles = File(tempDir, "broadcast-voice").listFiles().orEmpty()
                assertTrue(
                    "Fail-closed upload must not leave cached un-uploaded postcard files",
                    cachedVoiceFiles.isEmpty(),
                )
            } finally {
                scope.cancel()
                tempDir.deleteRecursively()
            }
        }
}
