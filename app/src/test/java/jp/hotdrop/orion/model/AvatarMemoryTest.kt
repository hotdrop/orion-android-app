package jp.hotdrop.orion.model

import java.time.LocalDate
import jp.hotdrop.orion.data.local.entity.AvatarHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarMemoryTest {
    @Test
    fun countsDistinctDaysAndKeepsLongestStreakAcrossGaps() {
        val start = LocalDate.of(2026, 12, 31).toEpochDay()
        val original = AvatarHistory()
        assertEquals(start, original.met)
        val history = original.visit(start).visit(start).visit(start + 1).visit(start + 3).visit(start + 2)
        assertEquals(3L, history.days)
        assertEquals(2L, history.longest)
        assertEquals(1L, history.streak)
    }

    @Test
    fun manualMoodCountsButOnlyNaturalRecoveryBecomesSpecial() {
        val selected = AvatarMood(FusionMood.NORMAL, 1).react(AvatarEvent.Select(FusionMood.DEPRESSED), 2)
        assertTrue(selected.manual)
        assertFalse(selected.react(AvatarEvent.Resonate, 3).manual)
        assertFalse(selected.at(2_000_000).manual)
        val first = AvatarHistory().resonate(day = 1, mood = selected.mood, manual = selected.manual)
        assertEquals(1L, first.resonances)
        assertNull(first.firstRecovery)
        val natural = AvatarMood(FusionMood.NORMAL, 3).react(AvatarEvent.Tap(8), 4)
        val next = first.resonate(day = 2, mood = natural.mood, manual = natural.manual)
        assertEquals(2L, next.firstRecovery)
        assertEquals(1L, next.firstResonance)
        val milestone = next.copy(resonances = 99).resonate(day = 3, mood = natural.mood, manual = false)
        assertEquals(3L, milestone.hundredth)
        assertEquals(2L, milestone.firstRecovery)
    }

    @Test
    fun recallDecaysAndExcludesFutureExpiredAndJustSpokenTopics() {
        val memory = AvatarEpisode(AvatarTopic.RESONANCE, 1, FusionMood.DEPRESSED)
        assertEquals(0, memory.weight(0))
        assertEquals(40, memory.weight(HOUR_MS))
        assertEquals(20, memory.weight(1 + HOUR_MS))
        assertEquals(10, memory.weight(1 + 24 * HOUR_MS))
        assertEquals(5, memory.weight(1 + 48 * HOUR_MS))
        assertEquals(0, memory.weight(1 + EPISODE_MS))
        assertTrue(memory.weight(2) > memory.copy(mood = FusionMood.NORMAL).weight(2))
        assertNull(listOf(memory).recall(now = 2, related = memory.topic, recent = setOf(memory.topic)))
        assertEquals(memory, listOf(memory).recall(now = 2, related = null, recent = emptySet()))
    }

    @Test
    fun headingNeverUsesFallbackOrCode() {
        val source = "秘密の本文\n~~~\n# コード内\n~~~\n## 小見出し"
        assertNull(explicitHeading(parseReport(source)))
        assertEquals("公開", explicitHeading(parseReport("$source\n# 公開\n# 次")))
    }
}
