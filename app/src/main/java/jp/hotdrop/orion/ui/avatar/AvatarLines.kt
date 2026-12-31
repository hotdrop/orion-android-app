package jp.hotdrop.orion.ui.avatar

import jp.hotdrop.orion.model.AvatarTopic
import kotlin.random.Random

internal const val INPUT_PAUSE_MS = 30_000L
internal const val REPLY_INTERVAL_MS = 15_000L

/** 表示前の一言。入力が再開しても話題の期限は作り直さない。 */
internal data class AvatarLine(
    val text: String,
    val created: Long,
    val lifetime: Long = INPUT_PAUSE_MS,
    val choice: SpeechChoice = SpeechChoice(AvatarTopic.IDLE, ""),
) {
    val displayMs get() = 10_000L

    /** 入力終了時はすぐに表示。無操作の成立と期限が等しい場合も表示できる。 */
    fun readyAt(lastInput: Long?, now: Long): Long? {
        val at = maxOf(now, created, lastInput?.plus(INPUT_PAUSE_MS) ?: created)
        return at.takeIf { it <= created + lifetime }
    }
}

/** 読書中は長めに待つ。吹き出しを閉じるたびに次の機会を決める。 */
internal fun idleInterval(reading: Boolean): Long =
    Random.nextLong(if (reading) 270_000L else 180_000L, 300_001L)

internal data class ParsedSpeech(
    val choice: SpeechChoice? = null,
    val text: String = "",
    val reason: String? = null,
)

private val kana = Regex("[ぁ-んァ-ン]")
private val invalid = Regex("""[|｜{}<>\r\n]|^(候補|話題|出力|回答|セリフ|資料|場面|現在|説明|指示|一言)\s*[:：]|https?://|\p{So}""")
private val separators = Regex("[\\s、。！？!?…「」]+")

/** 記号が壊れた場合は、出典を持たない雑談だけに限定する。長文を途中で切らない。 */
internal fun AvatarPrompt.parse(raw: String, recent: List<String>): ParsedSpeech {
    val line = raw.trim().replace('｜', '|')
    val key = line.substringBefore('|', "").trim().uppercase()
    val selected = key.singleOrNull()?.let { choices.getOrNull(it - 'A') }
    val choice = when {
        choices.size == 1 && '|' !in line -> choices.single()
        choices.size > 1 && selected != null -> selected
        '|' !in line && choices.none { it.source != null || it.draft != null || it.episode != null } &&
            line.none { it.isDigit() } -> choices.first()
        else -> return ParsedSpeech(reason = "話題の記号が不明")
    }
    val text = line.substringAfter('|').trim().removeSurrounding("「", "」")
    val normalized = text.replace(separators, "")
    val reason = when {
        text.isBlank() -> "空の応答"
        text.length > 80 -> "一言として長すぎる"
        !kana.containsMatchIn(text) -> "日本語の一言を確認できない"
        invalid.containsMatchIn(text) -> "説明・記号・複数行を含む"
        recent.any { it.replace(separators, "") == normalized } -> "直近の発言と重複"
        else -> null
    }
    return ParsedSpeech(choice = choice, text = text, reason = reason)
}
