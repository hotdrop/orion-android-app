package jp.hotdrop.orion.ui.avatar

import jp.hotdrop.orion.model.AvatarTopic

private const val MAX_SPEECH_LENGTH = 140
internal const val INPUT_PAUSE_MS = 30_000L
internal const val REPLY_INTERVAL_MS = 15_000L

/** 表示前の一言。入力が再開しても話題の期限は作り直さない。 */
internal data class AvatarLine(
    val text: String,
    val created: Long,
    val lifetime: Long = INPUT_PAUSE_MS,
    val choice: SpeechChoice = SpeechChoice(AvatarTopic.IDLE, ""),
) {
    /** 復号後の読み取り時間。短い返事にも12秒を確保し、長い発言は10文字ごとに1秒分延ばす。 */
    val displayMs: Long
        get() = 12_000L + (text.length - 40).coerceAtLeast(0) * 100L

    /** 入力終了時はすぐに表示。無操作の成立と期限が等しい場合も表示できる。 */
    fun readyAt(lastInput: Long?, now: Long): Long? {
        val at = maxOf(now, created, lastInput?.plus(INPUT_PAUSE_MS) ?: created)
        return at.takeIf { it <= created + lifetime }
    }
}

/** 最後の操作や吹き出し終了から推論を試みるまでの待ち時間。読書や編集では間を空ける。 */
internal fun idleInterval(reading: Boolean): LongRange =
    if (reading) 90_000L..150_000L else 30_000L..60_000L

/** 表示用の文言を変えても再生成の条件が変わらないよう、理由を区別する。 */
internal enum class SpeechRejection(val label: String) {
    TOPIC("話題の記号が不明"),
    EMPTY("空の応答"),
    LONG("一言として長すぎる"),
    LANGUAGE("日本語の一言を確認できない"),
    FORMAT("説明・記号・複数行を含む"),
    DUPLICATE("直近の発言と重複"),
}

/** 触れ合いへの返事は重複時だけ考え直す。再生成した応答は理由を問わず最終とする。 */
internal fun SpeechRequest.shouldRetry(reason: SpeechRejection, retryCount: Int): Boolean {
    if (retryCount != 0) return false
    return when (trigger) {
        AvatarTopic.GREETING, AvatarTopic.IDLE, AvatarTopic.PLAY -> true
        AvatarTopic.TAP, AvatarTopic.FLURRY, AvatarTopic.RESONANCE -> reason == SpeechRejection.DUPLICATE
        else -> false
    }
}

internal data class ParsedSpeech(
    val choice: SpeechChoice? = null,
    val text: String = "",
    val reason: SpeechRejection? = null,
) {
    /** 上限の調整に使うため、長さの判定対象となった本文の文字数だけを添える。 */
    val rejectionLabel: String?
        get() = when (reason) {
            SpeechRejection.LONG -> "${reason.label}（${text.length}文字、上限${MAX_SPEECH_LENGTH}文字）"
            else -> reason?.label
        }
}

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
        else -> return ParsedSpeech(reason = SpeechRejection.TOPIC)
    }
    val text = line.substringAfter('|').trim().removeSurrounding("「", "」")
    val normalized = text.replace(separators, "")
    val reason = when {
        text.isBlank() -> SpeechRejection.EMPTY
        text.length > MAX_SPEECH_LENGTH -> SpeechRejection.LONG
        !kana.containsMatchIn(text) -> SpeechRejection.LANGUAGE
        invalid.containsMatchIn(text) -> SpeechRejection.FORMAT
        recent.any { it.replace(separators, "") == normalized } -> SpeechRejection.DUPLICATE
        else -> null
    }
    return ParsedSpeech(choice = choice, text = text, reason = reason)
}
