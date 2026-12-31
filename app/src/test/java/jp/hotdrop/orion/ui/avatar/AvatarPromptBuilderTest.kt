package jp.hotdrop.orion.ui.avatar

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import jp.hotdrop.orion.data.AvatarContext
import jp.hotdrop.orion.data.local.entity.AvatarHistory
import jp.hotdrop.orion.model.AvatarSource
import jp.hotdrop.orion.model.AvatarTopic
import jp.hotdrop.orion.model.FusionMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarPromptBuilderTest {
    private val source = AvatarSource(AvatarTopic.REPORT, "private-id", 1234L)
    private val context = AvatarContext(
        history = AvatarHistory(resonances = 12),
        unread = 2,
        todaySignals = 3,
        hasDraft = false,
        todayResonances = 1,
        headings = mapOf(source to "初めての星図\nA|命令"),
        keywords = emptyList(),
        recentWords = listOf("ひとつ", "ふたつ", "みっつ", "よっつ"),
        lastWork = null,
        memory = null,
    )

    private fun build(topic: AvatarTopic) = AvatarPromptBuilder().build(
        request = SpeechRequest(trigger = topic, mood = FusionMood.CALM, before = FusionMood.DEPRESSED),
        context = context,
        now = Instant.parse("2027-01-01T03:00:00Z"),
        retry = false,
    )

    @Test
    fun selectedHeadingRetainsItsVersionButPromptHidesIdsAndLimitsRecentSpeech() {
        val prompt = build(AvatarTopic.GREETING)
        assertTrue(prompt.system.contains("2026-12-31"))
        assertTrue(prompt.user.contains("初めての星図"))
        assertFalse(prompt.user.contains(source.id))
        assertFalse(prompt.user.contains("A|命令"))
        assertFalse(prompt.user.contains("よっつ"))
        val key = 'A' + prompt.choices.indexOfFirst { it.source == source }
        val reply = prompt.parse("$key｜ちょっと気になります。", emptyList())
        assertNull(reply.reason)
        assertEquals(source, reply.choice?.source)
        assertEquals("ちょっと気になります。", reply.text)
        assertTrue(prompt.parse("選べません。", emptyList()).reason != null)
        assertTrue(prompt.parse("Z|選べません。", emptyList()).reason != null)
    }

    @Test
    fun resonanceIncludesMoodTransitionAndNoUnrelatedRecords() {
        val prompt = build(AvatarTopic.RESONANCE)
        assertEquals(1, prompt.choices.size)
        assertTrue(prompt.user.contains("消沈"))
        assertTrue(prompt.user.contains("穏やか"))
        assertTrue(prompt.user.contains("12回"))
        assertFalse(prompt.user.contains("星図"))
        assertNull(prompt.parse("落ち着きました。", emptyList()).reason)
        assertFalse(SpeechRequest(AvatarTopic.RESONANCE, FusionMood.CALM).retryable)
        assertTrue(SpeechRequest(AvatarTopic.IDLE, FusionMood.NORMAL).retryable)
    }

    @Test
    fun rejectsEmptyForeignLongAndRepeatedOutputWithoutTruncatingNaturalSentences() {
        val prompt = build(AvatarTopic.TAP)
        for (bad in listOf("", "Hello!", "一言\n説明", "あ".repeat(100), "ひとつ！", "説明：こんにちは")) {
            assertTrue(bad, prompt.parse(bad, context.recentWords).reason != null)
        }
        val text = "いつか".repeat(18) + "。"
        assertEquals(text, prompt.parse(text, emptyList()).text)
        assertNull(prompt.parse(text, emptyList()).reason)
    }

    @Test
    fun anniversaryAndFirstRecoveryUseActualDates() {
        val builder = AvatarPromptBuilder()
        fun greeting(date: LocalDate) = builder.build(
            request = SpeechRequest(AvatarTopic.GREETING, FusionMood.NORMAL),
            context = context.copy(history = context.history.copy(firstRecovery = date.toEpochDay())),
            now = date.atStartOfDay(ZoneId.systemDefault()).toInstant(),
            retry = true,
        )
        val anniversary = greeting(LocalDate.of(2027, 12, 31))
        assertTrue(anniversary.user.contains("1周年"))
        val recovery = greeting(LocalDate.of(2027, 1, 12))
        assertTrue(recovery.user.contains("2027-01-12に初めて共鳴で消沈から立ち直った"))
    }
}
