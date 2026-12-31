package jp.hotdrop.orion.ui.avatar

import jp.hotdrop.orion.data.llm.EnginePhase
import jp.hotdrop.orion.data.llm.EngineState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuralStateTest {
    @Test
    fun warningIsIndependentOfRestingPhaseAndMood() {
        for (phase in listOf(EnginePhase.ONLINE, EnginePhase.OFFLINE, EnginePhase.STANDBY)) {
            val state = EngineState(phase = phase, error = "failed")
            val signal = NeuralState(state)
            assertTrue(signal.warning)
            assertEquals(phase, signal.phase)
            assertFalse(signal.playful)
            assertFalse(NeuralState(state.copy(error = null)).warning)
        }
    }

    @Test
    fun onlyOnlinePlaysAndBusyPhasesKeepStill() {
        for (phase in EnginePhase.entries) {
            val state = EngineState(phase)
            assertEquals(phase == EnginePhase.ONLINE, NeuralState(state).playful)
            assertEquals(!state.busy, NeuralState(state).idleAllowed)
        }
    }

    @Test
    fun onlyOnlineOutsideReadingUsesShorterPlayIntervals() {
        val online = NeuralState(EnginePhase.ONLINE)
        val regular = 25_000L..45_999L
        assertEquals(15_000L..25_000L, online.gestureInterval(reading = false))
        assertTrue(online.gestureInterval(reading = false).first > Gesture.PLAY.duration)
        assertEquals(regular, online.gestureInterval(reading = true))
        assertEquals(regular, online.copy(warning = true).gestureInterval(reading = false))
        assertEquals(regular, NeuralState(EnginePhase.STANDBY).gestureInterval(reading = false))
    }

    @Test
    fun onlinePlayRepeatsForTenSecondsWithoutExtendingOtherGestures() {
        assertEquals(10_000L, Gesture.PLAY.duration)
        assertEquals(0.5f, Gesture.PLAY.progress(1_250L))
        assertEquals(0.5f, Gesture.PLAY.progress(8_750L))
        assertEquals(1f, Gesture.PLAY.progress(10_000L))
        assertEquals(900L, Gesture.IDLE.duration)
        assertEquals(1f, Gesture.RELEASE.progress(900L))
    }

    @Test
    fun wakeExpiresEvenWhenOrbWasHidden() {
        val pulse = NeuralPulse(EnginePhase.LOADING, 100L)
        val online = NeuralState(EnginePhase.ONLINE)
        assertEquals(0.5f, pulse.progress(500L, online))
        assertEquals(1f, pulse.progress(900L, online))
        assertEquals(1f, pulse.progress(500L, online.copy(warning = true)))
        assertEquals(1f, pulse.progress(500L, NeuralState(EnginePhase.GENERATING)))
    }
}
