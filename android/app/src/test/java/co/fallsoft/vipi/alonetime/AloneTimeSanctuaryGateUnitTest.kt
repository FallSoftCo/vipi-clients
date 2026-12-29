package co.fallsoft.vipi.alonetime

import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AloneTimeSanctuaryGateUnitTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("vipi-sanctuary-gate-test").toFile()
        AloneTimeSanctuaryGate.clearInMemory()
    }

    @After
    fun tearDown() {
        AloneTimeSanctuaryGate.clearInMemory()
        tempDir.deleteRecursively()
    }

    @Test
    fun `inactive sanctuary allows all peers`() {
        val snapshot = AloneTimeSanctuaryGateSnapshot.INACTIVE
        assertEquals(
            SanctuaryGateDecision.ALLOW_SANCTUARY_INACTIVE,
            snapshot.evaluateIncoming("peer-a", nowMs = 1_000L),
        )
        assertTrue(snapshot.shouldAllowIncoming("peer-a", nowMs = 1_000L))
    }

    @Test
    fun `active sanctuary silences non-vip and allows vip breakthrough case-insensitively`() {
        val now = 100_000L
        val store =
            AloneTimeLocalStore(noBackupFilesDir = tempDir, selfPeerId = "self", clockMs = { now })
        store.configureVipPeers(
            listOf(
                AloneTimeVipCandidate(
                    peerId = "VIP-Peer-1",
                    trust = EtiquetteTrustContext(isTrusted = true),
                )
            )
        )
        store.startSessionWithDuration(durationMs = 15L * 60_000L, nowMs = now)

        assertEquals(
            SanctuaryGateDecision.ALLOW_VIP_BREAKTHROUGH,
            AloneTimeSanctuaryGate.evaluateIncoming(peerId = "vip-peer-1", nowMs = now + 1_000L),
        )
        assertTrue(
            AloneTimeSanctuaryGate.shouldAllowIncoming(peerId = "vip-peer-1", nowMs = now + 1_000L)
        )

        assertEquals(
            SanctuaryGateDecision.SUPPRESS_NON_VIP,
            AloneTimeSanctuaryGate.evaluateIncoming(peerId = "stranger-2", nowMs = now + 1_000L),
        )
        assertFalse(
            AloneTimeSanctuaryGate.shouldAllowIncoming(peerId = "stranger-2", nowMs = now + 1_000L)
        )
    }

    @Test
    fun `expired or exited sanctuary stops suppressing non-vip peers`() {
        val now = 500_000L
        val durationMs = 5L * 60_000L
        val store =
            AloneTimeLocalStore(noBackupFilesDir = tempDir, selfPeerId = "self", clockMs = { now })
        store.startSessionWithDuration(durationMs = durationMs, nowMs = now)

        assertEquals(
            SanctuaryGateDecision.SUPPRESS_NON_VIP,
            AloneTimeSanctuaryGate.evaluateIncoming(peerId = "friend-x", nowMs = now + 1_000L),
        )
        // After expiry timestamp
        assertEquals(
            SanctuaryGateDecision.ALLOW_SANCTUARY_INACTIVE,
            AloneTimeSanctuaryGate.evaluateIncoming(
                peerId = "friend-x",
                nowMs = now + durationMs + 1L,
            ),
        )
        // Explicit early exit
        store.earlyExitOneTap(nowMs = now + 2_000L)
        assertEquals(
            SanctuaryGateDecision.ALLOW_SANCTUARY_INACTIVE,
            AloneTimeSanctuaryGate.evaluateIncoming(peerId = "friend-x", nowMs = now + 2_001L),
        )
    }

    @Test
    fun `erasure clears sanctuary gate in memory`() {
        val now = 1_000_000L
        val store =
            AloneTimeLocalStore(noBackupFilesDir = tempDir, selfPeerId = "self", clockMs = { now })
        store.startSessionWithDuration(durationMs = 15L * 60_000L, nowMs = now)
        assertTrue(AloneTimeSanctuaryGate.currentSnapshot(nowMs = now).isActive)

        AloneTimeLocalStore.clearForAccountDeletion(tempDir, null)
        assertFalse(AloneTimeSanctuaryGate.currentSnapshot(nowMs = now).isActive)
        assertTrue(AloneTimeSanctuaryGate.shouldAllowIncoming(peerId = "anyone", nowMs = now))
    }

    @Test
    fun `breathing cycle follows exact 4s inhale 4s hold 6s exhale phases`() {
        assertEquals(SanctuaryBreathPhase.INHALE, SanctuaryBreathEngine.sample(0L).phase)
        assertEquals(SanctuaryBreathPhase.INHALE, SanctuaryBreathEngine.sample(3_999L).phase)
        assertEquals(SanctuaryBreathPhase.HOLD, SanctuaryBreathEngine.sample(4_000L).phase)
        assertEquals(SanctuaryBreathPhase.HOLD, SanctuaryBreathEngine.sample(7_999L).phase)
        assertEquals(SanctuaryBreathPhase.EXHALE, SanctuaryBreathEngine.sample(8_000L).phase)
        assertEquals(SanctuaryBreathPhase.EXHALE, SanctuaryBreathEngine.sample(13_999L).phase)
        assertEquals(SanctuaryBreathPhase.INHALE, SanctuaryBreathEngine.sample(14_000L).phase)

        val startScale = SanctuaryBreathEngine.sample(0L).orbScale
        val holdScale = SanctuaryBreathEngine.sample(5_000L).orbScale
        val endExhaleScale = SanctuaryBreathEngine.sample(13_900L).orbScale
        assertTrue("hold orb scale should exceed start", holdScale > startScale)
        assertTrue("exhale should return toward start", endExhaleScale < holdScale)
    }

    @Test
    fun `ambient synthesizer emits bounded non-silent pcm for all active modes and silence for still`() {
        val synth = SanctuaryNoiseSynthesizer(sampleRateHz = 22_050, seed = 1337L)
        val buffer = ShortArray(2_048)

        for (mode in
            listOf(
                SanctuarySoundscape.RAIN_ON_PAPER,
                SanctuarySoundscape.WARM_HEARTH,
                SanctuarySoundscape.NIGHT_BREEZE,
            )) {
            val nonZero = synth.fillBuffer(mode, buffer)
            assertTrue("expected non-zero samples for $mode", nonZero > 500)
            assertTrue(
                "samples must stay strictly within PCM16 safe bounds",
                buffer.all { it > Short.MIN_VALUE && it < Short.MAX_VALUE },
            )
        }

        val silenceSynth = SanctuaryNoiseSynthesizer(sampleRateHz = 22_050, seed = 99L)
        val silentCount = silenceSynth.fillBuffer(SanctuarySoundscape.STILL_SILENCE, buffer)
        assertEquals(0, silentCount)
    }

    @Test
    fun `short 5m session persists override deadline across reload and transitions on expiry`() {
        var now = 1_000_000L
        val durationMs = 5L * 60_000L
        val first =
            AloneTimeLocalStore(noBackupFilesDir = tempDir, selfPeerId = "self", clockMs = { now })
        first.startSessionWithDuration(durationMs = durationMs, nowMs = now)
        assertTrue(first.sessionState.phase.isSanctuaryActive)
        assertEquals(5, first.remainingSessionMinutes(now))
        first.flushPendingWrites()

        // Reload fresh instance from disk — short_override_ends_ms must survive restart
        val reloaded =
            AloneTimeLocalStore(noBackupFilesDir = tempDir, selfPeerId = "self", clockMs = { now })
        assertTrue(reloaded.sessionState.phase.isSanctuaryActive)
        assertEquals(5, reloaded.remainingSessionMinutes(now))
        assertEquals(now + durationMs, reloaded.gateSnapshot().expiresAtMs)

        // Advance past 5m -> transitions cleanly into RE_ENTRY_REFLECTION
        now += durationMs + 1_000L
        reloaded.advanceClock(nowMs = now, enableEndWindowReflection = true)
        assertEquals(AloneTimePhase.RE_ENTRY_REFLECTION, reloaded.sessionState.phase)

        // Completing reflection publishes inactive gate snapshot
        reloaded.completeReflectionAndSaveUnwindNote(noteText = "felt calm", nowMs = now + 500L)
        assertFalse(reloaded.sessionState.phase.isSanctuaryActive)
        assertFalse(AloneTimeSanctuaryGate.currentSnapshot(nowMs = now + 600L).isActive)
    }

    @Test
    fun `erasure clears in-memory gate even when no live store matches directory`() {
        val now = 2_000_000L
        val otherDir = Files.createTempDirectory("vipi-sanctuary-other").toFile()
        try {
            val store =
                AloneTimeLocalStore(
                    noBackupFilesDir = tempDir,
                    selfPeerId = "self",
                    clockMs = { now },
                )
            store.startSessionWithDuration(durationMs = 15L * 60_000L, nowMs = now)
            assertTrue(AloneTimeSanctuaryGate.currentSnapshot(nowMs = now).isActive)

            AloneTimeLocalStore.clearForAccountDeletion(otherDir, null)
            assertFalse(AloneTimeSanctuaryGate.currentSnapshot(nowMs = now).isActive)
        } finally {
            otherDir.deleteRecursively()
        }
    }

    @Test
    fun `advanceClock skips disk writes and gate publish when state is unchanged`() {
        var now = 3_000_000L
        var persistRuns = 0
        val countingExecutor =
            java.util.concurrent.Executor { task ->
                persistRuns++
                task.run()
            }
        val store =
            AloneTimeLocalStore(
                noBackupFilesDir = tempDir,
                selfPeerId = "self",
                clockMs = { now },
                persistExecutor = countingExecutor,
            )
        store.startSessionWithDuration(durationMs = 15L * 60_000L, nowMs = now)
        val afterStart = persistRuns
        assertTrue(afterStart > 0)

        // Advancing clock mid-session must not rewrite session/cooldown files on every 1Hz tick.
        for (sec in 1..5) {
            now += 1_000L
            store.advanceClock(nowMs = now)
        }
        assertEquals(afterStart, persistRuns)

        // Advancing past expiry DOES persist the state transition.
        now += 20L * 60_000L
        store.advanceClock(nowMs = now)
        assertTrue(persistRuns > afterStart)
    }

    @Test
    fun `erasure blocks queued pre-erasure writes from recreating directory`() {
        val now = 4_000_000L
        val queued = java.util.Collections.synchronizedList(ArrayList<Runnable>())
        val manualExecutor = java.util.concurrent.Executor { task -> queued.add(task) }
        val store =
            AloneTimeLocalStore(
                noBackupFilesDir = tempDir,
                selfPeerId = "self",
                clockMs = { now },
                persistExecutor = manualExecutor,
            )
        store.startSessionWithDuration(durationMs = 15L * 60_000L, nowMs = now)
        assertTrue(queued.isNotEmpty())
        val staleWrites = queued.toList()
        queued.clear()

        // Run erasure directly using a separate store check (skip flush deadlock on manual queue).
        val erasureThread = Thread {
            AloneTimeLocalStore.clearForAccountDeletion(tempDir, null)
        }
            .apply { start() }
        // Drain queued tasks while erasure waits for flush barrier.
        val deadline = System.currentTimeMillis() + 2_000L
        while (erasureThread.isAlive && System.currentTimeMillis() < deadline) {
            val next = synchronized(queued) { queued.removeFirstOrNull() }
            if (next != null) {
                next.run()
            } else {
                Thread.sleep(5L)
            }
        }
        erasureThread.join(2_000L)
        assertFalse(File(tempDir, AloneTimeLocalStore.DIR_NAME).exists())

        // Re-running a captured stale write must NOT recreate the erased directory.
        staleWrites.forEach(Runnable::run)
        assertFalse(File(tempDir, AloneTimeLocalStore.DIR_NAME).exists())
    }
}
