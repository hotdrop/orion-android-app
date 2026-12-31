package jp.hotdrop.orion.ui.avatar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarLinesTest {
    @Test
    fun inputEndAndDeadlineAllowOnlyCurrentReplies() {
        val line = AvatarLine(text = "はい。", created = 1_000L)
        assertEquals(2_000L, line.readyAt(lastInput = null, now = 2_000L))
        assertEquals(31_000L, line.readyAt(lastInput = 1_000L, now = 1_000L))
        assertNull(line.readyAt(lastInput = 1_001L, now = 1_001L))
        assertEquals(31_000L, line.readyAt(lastInput = null, now = 31_000L))
        assertNull(line.readyAt(lastInput = null, now = 31_001L))
    }

    @Test
    fun restartingInputOnlyMovesQuietTime() {
        val line = AvatarLine(text = "静かですね。", created = 0L, lifetime = 300_000L)
        assertEquals(60_000L, line.readyAt(lastInput = 30_000L, now = 40_000L))
        assertEquals(70_000L, line.readyAt(lastInput = 40_000L, now = 40_000L))
        assertNull(line.readyAt(lastInput = 271_000L, now = 271_000L))
    }

    @Test
    fun readingTimeIsTenSecondsRegardlessOfLength() {
        assertEquals(10_000L, AvatarLine("はい。", 0L).displayMs)
        assertEquals(10_000L, AvatarLine("あ".repeat(30), 0L).displayMs)
        assertEquals(10_000L, AvatarLine("あ".repeat(80), 0L).displayMs)
    }

    @Test
    fun readingWaitsLongerWithinTheIdleWindow() {
        repeat(50) {
            assertTrue(idleInterval(reading = false) in 180_000L..300_000L)
            assertTrue(idleInterval(reading = true) in 270_000L..300_000L)
        }
    }
}
