package jp.hotdrop.orion.ui.avatar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun readingTimeGrowsAfterFortyCharacters() {
        assertEquals(12_000L, AvatarLine("はい。", 0L).displayMs)
        assertEquals(12_000L, AvatarLine("あ".repeat(40), 0L).displayMs)
        assertEquals(12_100L, AvatarLine("あ".repeat(41), 0L).displayMs)
        assertEquals(16_000L, AvatarLine("あ".repeat(80), 0L).displayMs)
        assertEquals(22_000L, AvatarLine("あ".repeat(140), 0L).displayMs)
    }

    @Test
    fun readingWaitsLongerWithinTheIdleWindow() {
        assertEquals(30_000L..60_000L, idleInterval(reading = false))
        assertEquals(90_000L..150_000L, idleInterval(reading = true))
    }
}
