package jp.hotdrop.orion.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AvatarMoodTest {
    private val now = 100_000_000L
    private val minute = 60_000L

    @Test
    fun shortReturnKeepsMoodAndOriginalTime() {
        for (mood in FusionMood.entries) {
            val saved = AvatarMood(mood, now)
            assertEquals(saved, saved.at(now + minute))
        }
    }

    @Test
    fun overnightReturnRecoversAllMoods() {
        for (mood in FusionMood.entries) {
            assertEquals(FusionMood.NORMAL, AvatarMood(mood, now).at(now + 480 * minute).mood)
        }
    }

    @Test
    fun excitementFadesSoonerThanDepression() {
        val excited = AvatarMood(FusionMood.EXCITED, now)
        val depressed = AvatarMood(FusionMood.DEPRESSED, now)
        assertEquals(FusionMood.NORMAL, excited.at(now + 4 * minute).mood)
        assertEquals(depressed, depressed.at(now + 19 * minute))
        assertEquals(FusionMood.NORMAL, depressed.at(now + 20 * minute).mood)
    }

    @Test
    fun resonanceSoothesOnlyUneasyAndDepressedMoods() {
        for (mood in FusionMood.entries) {
            val saved = AvatarMood(mood, now)
            val result = saved.react(AvatarEvent.Resonate, now + minute)
            if (mood == FusionMood.UNEASY || mood == FusionMood.DEPRESSED) {
                assertEquals(AvatarMood(FusionMood.CALM, now + minute), result)
            } else {
                assertEquals(saved, result)
            }
        }
    }

    @Test
    fun repeatedTapsCanChangeMoodAndSingleTapDoesNot() {
        val normal = AvatarMood(FusionMood.NORMAL, now)
        assertEquals(normal, normal.react(AvatarEvent.Tap(1), now + 10))
        val excited = normal.react(AvatarEvent.Tap(3), now + 300)
        assertEquals(FusionMood.EXCITED, excited.mood)
        val uneasy = excited.react(AvatarEvent.Tap(5), now + 700)
        assertEquals(FusionMood.UNEASY, uneasy.mood)
        assertEquals(FusionMood.DEPRESSED, uneasy.react(AvatarEvent.Tap(8), now + 900).mood)
    }

    @Test
    fun idleCanStartCuriosityButDoesNotInterruptRecovery() {
        val normal = AvatarMood(FusionMood.NORMAL, now)
        val event = AvatarEvent.Idle(chance = 0)
        assertEquals(normal, normal.react(event, now + 10))
        assertEquals(FusionMood.CURIOUS, normal.react(event, now + minute).mood)
        val low = AvatarMood(FusionMood.DEPRESSED, now)
        assertEquals(low, low.react(event, now + minute))
        assertEquals(FusionMood.NORMAL, low.react(event, now + 30 * minute).mood)
    }

    @Test
    fun clockRollbackResetsFutureMood() {
        val saved = AvatarMood(FusionMood.UNEASY, now)
        assertEquals(AvatarMood(FusionMood.NORMAL, now - minute), saved.at(now - minute))
    }
}
