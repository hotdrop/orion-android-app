package jp.hotdrop.orion.ui.system

import jp.hotdrop.orion.data.llm.AvatarInference
import jp.hotdrop.orion.data.llm.InferenceResult
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarInferenceTest {
    private val pending = AvatarInference(
        trigger = "IDLE",
        mood = "CURIOUS",
        system = "system1\nsystem2",
        prompt = "user1\nuser2",
    )

    @Test
    fun copyIncludesAttemptAndPreservesMultilineInputsAndRawOutput() {
        val raw = " A|first\nsecond  \n"
        val text = pending.copy(
            retry = 1,
            topic = "SELF",
            status = "REJECTED",
            reason = "FORMAT",
            result = InferenceResult(text = raw, firstOutputMs = 234, elapsedMs = 567),
        ).clipboardText()

        assertTrue(text.contains("STATUS  REJECTED\nREASON  FORMAT"))
        assertTrue(text.contains("TRIGGER  IDLE\nMOOD  CURIOUS\nTOPIC  SELF\nRETRY  1"))
        assertTrue(text.contains("FIRST  234 ms\nTOTAL  567 ms"))
        assertTrue(text.contains("[SYSTEM PROMPT]\n${pending.system}\n\n[USER PROMPT]\n${pending.prompt}"))
        assertTrue(text.endsWith("[RAW RESPONSE]\n$raw"))
    }

    @Test
    fun copyDistinguishesPendingFromEmptyResponse() {
        val waiting = pending.clipboardText()
        val empty = pending.copy(
            status = "REJECTED",
            result = InferenceResult(text = "", firstOutputMs = 0, elapsedMs = 12),
        ).clipboardText()

        assertTrue(waiting.contains("FIRST  —\nTOTAL  —"))
        assertTrue(waiting.endsWith("（未取得）"))
        assertTrue(empty.contains("FIRST  0 ms\nTOTAL  12 ms"))
        assertTrue(empty.endsWith("（空の応答）"))
    }
}
