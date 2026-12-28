package co.fallsoft.vipi

import co.fallsoft.vipi.app.SpatialAuxiliaryDestination
import co.fallsoft.vipi.app.SpatialAuxiliaryRouteAction
import co.fallsoft.vipi.app.buildAtlasGrammarLabTarget
import co.fallsoft.vipi.app.resolveSpatialAuxiliaryRouteAction
import co.fallsoft.vipi.broadcasts.BroadcastGraphemes
import co.fallsoft.vipi.broadcasts.BroadcastsInnerCodec
import co.fallsoft.vipi.broadcasts.BroadcastsPolicy
import co.fallsoft.vipi.broadcasts.sanitizeStatusNoteDraftInput
import co.fallsoft.vipi.chat.PushRegistrationCoalescer
import co.fallsoft.vipi.chat.PushRegistrationScheduleGate
import co.fallsoft.vipi.ui.StatusBarAppearanceCoordinator
import com.sun.net.httpserver.HttpServer
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real regression tests for Phase 3 Wave B Android fixes (BUG-18, BUG-19, call bar, push
 * coalescing).
 */
class Phase3WaveBRegressionUnitTest {

    @Test
    fun bug18_composerDraftPreservesTrailingSpacesAndSubmitTrimsCleanly() {
        // Typing a phrase with a trailing space MUST keep the space so users don't lose word
        // breaks.
        assertEquals("Evening coffee ", sanitizeStatusNoteDraftInput("Evening coffee "))
        assertEquals(
            "Quiet coffee over Brooklyn ",
            sanitizeStatusNoteDraftInput("Quiet coffee over Brooklyn "),
        )
        // Line breaks and tabs normalize to spaces on keystroke without stripping trailing spaces.
        assertEquals("Line one Line two ", sanitizeStatusNoteDraftInput("Line one\nLine two\r\n"))
        assertEquals("A B ", sanitizeStatusNoteDraftInput("A\rB "))
        assertEquals("A b ", sanitizeStatusNoteDraftInput("A\tb "))
        // Control & BiDi override characters are stripped during live typing.
        assertEquals("Hi there ", sanitizeStatusNoteDraftInput("Hi\u202E there "))
        assertEquals("Ok ", sanitizeStatusNoteDraftInput("Ok\u0000\u2066 "))
        // Grapheme cap is strictly enforced on keystroke without trimming a space inside the cap.
        val fiftyNinePlusSpace = "a".repeat(59) + " "
        assertEquals(fiftyNinePlusSpace, sanitizeStatusNoteDraftInput(fiftyNinePlusSpace))
        val overCap = "a".repeat(BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES + 15)
        val capped = sanitizeStatusNoteDraftInput(overCap)
        assertEquals(BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES, BroadcastGraphemes.count(capped))
        // Publish/submit path trims leading/trailing whitespace and collapses internal runs.
        assertEquals(
            "Evening coffee",
            BroadcastsInnerCodec.truncateStatusNote("  Evening coffee  "),
        )
        assertEquals(
            "Quiet coffee over Brooklyn",
            BroadcastsInnerCodec.truncateStatusNote("  Quiet   coffee\nover  Brooklyn  "),
        )
    }

    @Test
    fun bug19_atlasGrammarTileOpensGrammarSheetAndBuildsCanonicalTarget() {
        // Both full-account and guest users MUST open the offline Grammar sheet, not Languages.
        assertEquals(
            SpatialAuxiliaryRouteAction.OPEN_SHEET,
            resolveSpatialAuxiliaryRouteAction(
                pending = SpatialAuxiliaryDestination.GRAMMAR,
                hasStreakVault = false,
                isGuest = false,
                userId = "acct-1",
            ),
        )
        assertEquals(
            SpatialAuxiliaryRouteAction.OPEN_SHEET,
            resolveSpatialAuxiliaryRouteAction(
                pending = SpatialAuxiliaryDestination.GRAMMAR,
                hasStreakVault = true,
                isGuest = true,
                userId = "guest:1",
            ),
        )
        val esTarget = buildAtlasGrammarLabTarget("es-MX")
        assertEquals("es", esTarget.language)
        assertTrue(esTarget.messageId.startsWith("atlas-grammar-lab:"))
        assertTrue(esTarget.text.isNotBlank())

        val jaTarget = buildAtlasGrammarLabTarget("ja-JP")
        assertEquals("ja", jaTarget.language)
        assertTrue(jaTarget.text.isNotBlank())

        val frTarget = buildAtlasGrammarLabTarget("fr-CA")
        assertEquals("fr", frTarget.language)
        assertTrue(frTarget.text.isNotBlank())

        // Bundled coffee-lesson.json phrases map nb -> no cleanly.
        val bundled = mapOf("no" to "Kaffe i morgen?", "pl" to "Kawa jutro?")
        val nbTarget = buildAtlasGrammarLabTarget("nb-NO", bundled)
        assertEquals("nb", nbTarget.language)
        assertEquals("Kaffe i morgen?", nbTarget.text)
        val plTarget = buildAtlasGrammarLabTarget("pl", bundled)
        assertEquals("pl", plTarget.language)
        assertEquals("Kawa jutro?", plTarget.text)

        // Unknown language without a native phrase MUST pair the English fallback with "en".
        val fallbackTarget = buildAtlasGrammarLabTarget("tl", emptyMap())
        assertEquals("en", fallbackTarget.language)
        assertEquals("Good morning, how are you today?", fallbackTarget.text)
    }

    @Test
    fun darkCallScreenForcesLightStatusBarIconsAndRestoresPreviousOwnerOnDispose() {
        val coordinator = StatusBarAppearanceCoordinator(defaultLightStatusBars = true)
        val homeOwner = Any()
        val callOwner = Any()

        // Light daytime Home horizon requests dark status-bar icons (lightStatusBars = true).
        assertTrue(coordinator.setOwner(homeOwner, isDarkHeader = false))
        // Mounting a dark CallScreen requests light status-bar icons (lightStatusBars = false).
        assertFalse(coordinator.setOwner(callOwner, isDarkHeader = true))
        assertFalse(coordinator.effectiveLightStatusBars())
        // Disposing CallScreen cleanly restores Home's dark status-bar icons.
        assertTrue(coordinator.releaseOwner(callOwner))
        assertTrue(coordinator.effectiveLightStatusBars())
    }

    @Test
    fun pushRegistrationCoalescerMergesFiveConcurrentStartupCallsIntoSingleHttpPut() = runBlocking {
        val putCount = AtomicInteger(0)
        val firstHitLatch = CountDownLatch(1)
        val releaseServerLatch = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/devices/push") { ex ->
            if (ex.requestMethod == "PUT") {
                val n = putCount.incrementAndGet()
                if (n == 1) {
                    firstHitLatch.countDown()
                    releaseServerLatch.await(3, TimeUnit.SECONDS)
                }
            }
            val body = """{"registered":true}""".toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.executor = java.util.concurrent.Executors.newFixedThreadPool(6)
        server.start()
        try {
            val url = URL("http://127.0.0.1:${server.address.port}/v1/devices/push")
            val coalescer = PushRegistrationCoalescer()
            val registeredKey = "acct-1:dev-1:tok-startup"
            val doneKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

            val jobs =
                (1..5).map { idx ->
                    async(Dispatchers.IO) {
                        coalescer.run(registeredKey) {
                            if (registeredKey in doneKeys) return@run
                            val conn = (url.openConnection() as HttpURLConnection)
                            try {
                                conn.requestMethod = "PUT"
                                conn.doOutput = true
                                conn.setRequestProperty("Content-Type", "application/json")
                                conn.outputStream.use {
                                    it.write("""{"token":"tok-startup","idx":$idx}""".toByteArray())
                                }
                                assertEquals(200, conn.responseCode)
                                doneKeys.add(registeredKey)
                            } finally {
                                conn.disconnect()
                            }
                        }
                    }
                }
            // Wait until the single HTTP PUT is in flight before releasing so all 5 overlap.
            assertTrue(firstHitLatch.await(3, TimeUnit.SECONDS))
            Thread.sleep(45L)
            releaseServerLatch.countDown()
            jobs.awaitAll()

            assertEquals(
                "5 concurrent cold-start push triggers MUST coalesce into 1 HTTP PUT",
                1,
                putCount.get(),
            )

            // A rotated token MUST issue a new PUT request (never suppressed by previous key).
            val rotatedKey = "acct-1:dev-1:tok-rotated"
            coalescer.run(rotatedKey) {
                val conn = (url.openConnection() as HttpURLConnection)
                try {
                    conn.requestMethod = "PUT"
                    conn.doOutput = true
                    conn.outputStream.use { it.write("""{"token":"tok-rotated"}""".toByteArray()) }
                    assertEquals(200, conn.responseCode)
                } finally {
                    conn.disconnect()
                }
            }
            assertEquals(2, putCount.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun pushRegistrationCoalescerCancellingOwnerLetsLiveWaiterRetryAndSucceed() = runBlocking {
        val coalescer = PushRegistrationCoalescer()
        val ownerEntered = CountDownLatch(1)
        val releaseOwner = CountDownLatch(1)
        val attempts = AtomicInteger(0)

        val ownerJob =
            launch(Dispatchers.IO) {
                coalescer.run("acct-1:dev-1:tok-cancel") {
                    if (attempts.incrementAndGet() == 1) {
                        ownerEntered.countDown()
                        try {
                            kotlinx.coroutines.awaitCancellation()
                        } finally {
                            releaseOwner.countDown()
                        }
                    }
                }
            }

        assertTrue(ownerEntered.await(3, TimeUnit.SECONDS))
        val waiterCompleted = AtomicInteger(0)
        val waiterJob =
            async(Dispatchers.IO) {
                coalescer.run("acct-1:dev-1:tok-cancel") {
                    attempts.incrementAndGet()
                    waiterCompleted.incrementAndGet()
                }
            }
        // Let waiter attach to owner's deferred before cancelling owner.
        Thread.sleep(25L)
        ownerJob.cancel(CancellationException("owner cancelled"))
        ownerJob.join()
        assertTrue(releaseOwner.await(3, TimeUnit.SECONDS))

        // Waiter must NOT be cancelled; it must take ownership, retry, and succeed.
        waiterJob.await()
        assertEquals(2, attempts.get())
        assertEquals(1, waiterCompleted.get())
    }

    @Test
    fun pushRegistrationScheduleGateRunsTrailingPassWhenTriggeredInFlight() = runBlocking {
        val gate = PushRegistrationScheduleGate<Pair<String, String>>()
        val key = "acct-1" to "dev-1"
        val launchCount = AtomicInteger(0)
        val passCount = AtomicInteger(0)
        val firstPassStarted = CountDownLatch(1)
        val allowFirstPassFinish = CountDownLatch(1)
        val allDone = CountDownLatch(1)

        gate.launchOrScheduleRerun(key) {
            launchCount.incrementAndGet()
            launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                val self = requireNotNull(coroutineContext[kotlinx.coroutines.Job])
                try {
                    do {
                        val n = passCount.incrementAndGet()
                        if (n == 1) {
                            firstPassStarted.countDown()
                            assertTrue(allowFirstPassFinish.await(3, TimeUnit.SECONDS))
                        }
                    } while (gate.consumeRerun(key, self))
                } finally {
                    gate.finish(key, self)
                    allDone.countDown()
                }
            }
        }

        assertTrue(firstPassStarted.await(3, TimeUnit.SECONDS))
        // Triggering again while in-flight must NOT launch a second job; it must queue a rerun.
        gate.launchOrScheduleRerun(key) {
            launchCount.incrementAndGet()
            launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {}
        }
        assertEquals(1, launchCount.get())
        allowFirstPassFinish.countDown()
        assertTrue(allDone.await(3, TimeUnit.SECONDS))

        assertEquals(2, passCount.get())
        // After finishing, a fresh trigger is allowed to launch immediately.
        val freshStarted = CountDownLatch(1)
        gate.launchOrScheduleRerun(key) {
            launchCount.incrementAndGet()
            launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                freshStarted.countDown()
            }
        }
        assertTrue(freshStarted.await(3, TimeUnit.SECONDS))
        assertEquals(2, launchCount.get())
        gate.cancelAll()
    }
}
