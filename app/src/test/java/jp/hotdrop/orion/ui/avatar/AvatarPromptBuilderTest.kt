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

    private fun build(topic: AvatarTopic, retry: SpeechRejection? = null) = AvatarPromptBuilder().build(
        request = SpeechRequest(trigger = topic, mood = FusionMood.CALM, before = FusionMood.DEPRESSED),
        context = context,
        now = Instant.parse("2027-01-01T03:00:00Z"),
        retry = retry,
    )

    @Test
    fun selectedHeadingRetainsItsVersionButPromptHidesIds() {
        val prompt = build(AvatarTopic.GREETING)
        assertTrue(prompt.system.contains("2026-12-31"))
        assertTrue(prompt.user.contains("初めての星図"))
        assertFalse(prompt.user.contains(source.id))
        assertFalse(prompt.user.contains("A|命令"))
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
    }

    @Test
    fun firstAndRetryPromptsOmitPreviousLinesAndLengthTargets() {
        for (topic in listOf(AvatarTopic.GREETING, AvatarTopic.IDLE, AvatarTopic.TAP, AvatarTopic.RESONANCE)) {
            val first = build(topic)
            val retry = build(topic, SpeechRejection.DUPLICATE)
            assertFalse(first.user == retry.user)
            for (prompt in listOf(first, retry)) {
                val input = prompt.system + prompt.user
                assertTrue(context.recentWords.none { it in input })
                assertFalse(Regex("""[0-9０-９]+\s*文字""").containsMatchIn(input))
                assertFalse("今の気持ちを一言だけ" in input)
                assertTrue("想像" in input)
            }
        }
    }

    @Test
    fun touchRetriesOnlyForDuplicatesAndOnlyOnce() {
        for (topic in listOf(AvatarTopic.TAP, AvatarTopic.FLURRY, AvatarTopic.RESONANCE)) {
            val request = SpeechRequest(topic, FusionMood.CALM)
            val prompt = build(topic)
            val duplicate = prompt.parse("よっつ！", context.recentWords)
            assertEquals(SpeechRejection.DUPLICATE, duplicate.reason)
            for (reason in SpeechRejection.entries) {
                assertEquals(reason == duplicate.reason, request.shouldRetry(reason, retryCount = 0))
                assertFalse(request.shouldRetry(reason, retryCount = 1))
            }
        }
    }

    @Test
    fun greetingsAndMonologuesRetryAnyRejectionButWorkEventsNeverRetry() {
        for (topic in listOf(AvatarTopic.GREETING, AvatarTopic.IDLE, AvatarTopic.PLAY)) {
            val request = SpeechRequest(topic, FusionMood.NORMAL)
            for (reason in SpeechRejection.entries) {
                assertTrue(request.shouldRetry(reason, retryCount = 0))
                assertFalse(request.shouldRetry(reason, retryCount = 1))
            }
        }
        for (topic in listOf(AvatarTopic.SIGNAL, AvatarTopic.FOCUS)) {
            val request = SpeechRequest(topic, FusionMood.NORMAL)
            assertFalse(request.shouldRetry(SpeechRejection.DUPLICATE, retryCount = 0))
        }
    }

    @Test
    fun rejectsEmptyForeignAndRepeatedOutput() {
        val prompt = build(AvatarTopic.TAP)
        for (bad in listOf("", "Hello!", "一言\n説明", "ひとつ！", "説明：こんにちは")) {
            assertTrue(bad, prompt.parse(bad, context.recentWords).reason != null)
        }
    }

    @Test
    fun lengthLimitAppliesToSpeechWithoutTopicOrQuotes() {
        val prompt = build(AvatarTopic.IDLE)
        for (length in listOf(81, 100, 140)) {
            val text = "あ".repeat(length)
            val reply = prompt.parse("A|「$text」", emptyList())
            assertEquals(text, reply.text)
            assertNull(reply.reason)
        }
        val long = build(AvatarTopic.TAP).parse("あ".repeat(141), emptyList())
        assertEquals(SpeechRejection.LONG, long.reason)
        assertEquals("一言として長すぎる（141文字、上限140文字）", long.rejectionLabel)
    }

    @Test
    fun anniversaryAndFirstRecoveryUseActualDates() {
        val builder = AvatarPromptBuilder()
        fun greeting(date: LocalDate) = builder.build(
            request = SpeechRequest(AvatarTopic.GREETING, FusionMood.NORMAL),
            context = context.copy(history = context.history.copy(firstRecovery = date.toEpochDay())),
            now = date.atStartOfDay(ZoneId.systemDefault()).toInstant(),
            retry = SpeechRejection.FORMAT,
        )
        val anniversary = greeting(LocalDate.of(2027, 12, 31))
        assertTrue(anniversary.user.contains("1周年"))
        val recovery = greeting(LocalDate.of(2027, 1, 12))
        assertTrue(recovery.user.contains("2027-01-12に初めて共鳴で消沈から立ち直った"))
    }
}
