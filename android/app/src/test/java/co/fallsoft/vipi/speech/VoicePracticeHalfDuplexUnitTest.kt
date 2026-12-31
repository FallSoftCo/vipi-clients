package co.fallsoft.vipi.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePracticeHalfDuplexUnitTest {
    @Test
    fun startingPlaybackImmediatelyStopsActiveMicAndPreventsBleed() {
        var nowMs = 1_000L
        val gate = VoicePracticeHalfDuplexCoordinator(clockMs = { nowMs })
        val mic = Any()
        val player = Any()
        var micStops = 0
        var playerStops = 0

        gate.registerMicOwner(mic) { micStops++ }
        gate.registerPlaybackOwner(player) { playerStops++ }

        val micTicket = gate.prepareMicCapture(mic)
        assertEquals(0L, micTicket.tailGuardMs)
        // Defensive guarantee: prepareMicCapture sweeps all registered playback owners.
        assertEquals(1, playerStops)
        assertTrue(gate.isAnyMicActive())
        assertFalse(gate.isAnyPlaybackActive())

        val playEpoch = gate.beginPlayback(player)
        assertEquals(1, micStops)
        assertFalse(gate.isAnyMicActive())
        assertTrue(gate.isAnyPlaybackActive())
        assertFalse(
            "Mic start ticket must be invalidated by playback",
            gate.isEpochCurrent(micTicket.epoch),
        )
        assertTrue(gate.isEpochCurrent(playEpoch))
        assertEquals(1, playerStops)
    }

    @Test
    fun startingMicStopsActivePlaybackAndAppliesDecayingTailGuard() {
        var nowMs = 5_000L
        val gate = VoicePracticeHalfDuplexCoordinator(clockMs = { nowMs })
        val mic = Any()
        val player = Any()
        var playerStops = 0

        gate.registerMicOwner(mic) {}
        gate.registerPlaybackOwner(player) { playerStops++ }

        gate.beginPlayback(player)
        val firstMic = gate.prepareMicCapture(mic)
        assertEquals(1, playerStops)
        assertEquals(VoicePracticeHalfDuplexCoordinator.TAIL_GUARD_MS, firstMic.tailGuardMs)
        assertFalse(gate.isAnyPlaybackActive())
        assertTrue(gate.isAnyMicActive())

        // After playback ends naturally, tail guard decays linearly over 150 ms.
        gate.endMicCapture(mic)
        gate.beginPlayback(player)
        gate.endPlayback(player)

        nowMs += 60L
        val midGuard = gate.prepareMicCapture(mic)
        assertEquals(90L, midGuard.tailGuardMs)

        gate.endMicCapture(mic)
        nowMs += 200L
        val clearedGuard = gate.prepareMicCapture(mic)
        assertEquals(0L, clearedGuard.tailGuardMs)
    }

    @Test
    fun rapidPhraseWaveformPhraseTransitionsCancelStaleMicEpochCleanly() {
        var nowMs = 10_000L
        val gate = VoicePracticeHalfDuplexCoordinator(clockMs = { nowMs })
        val mic = Any()
        val phrasePlayer = Any()
        val events = ArrayList<String>()

        gate.registerMicOwner(mic) { events.add("mic_stop") }
        gate.registerPlaybackOwner(phrasePlayer) { events.add("player_stop") }

        val play1 = gate.beginPlayback(phrasePlayer)
        assertTrue(gate.isEpochCurrent(play1))

        val micTicket = gate.prepareMicCapture(mic)
        assertEquals(VoicePracticeHalfDuplexCoordinator.TAIL_GUARD_MS, micTicket.tailGuardMs)
        assertFalse(gate.isEpochCurrent(play1))
        assertTrue(gate.isEpochCurrent(micTicket.epoch))

        // Before the 150 ms tail guard finishes, user taps the phrase again.
        nowMs += 40L
        val play2 = gate.beginPlayback(phrasePlayer)
        assertFalse(
            "Delayed mic start must abort when superseded",
            gate.isEpochCurrent(micTicket.epoch),
        )
        assertTrue(gate.isEpochCurrent(play2))
        assertEquals(listOf("mic_stop", "player_stop", "mic_stop"), events)

        gate.unregisterMicOwner(mic)
        gate.unregisterPlaybackOwner(phrasePlayer)
        assertFalse(gate.isAnyMicActive())
        assertFalse(gate.isAnyPlaybackActive())
    }
}
