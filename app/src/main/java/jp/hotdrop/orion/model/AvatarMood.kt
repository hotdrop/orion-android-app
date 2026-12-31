package jp.hotdrop.orion.model

private const val MINUTE_MS = 60_000L

/** 気分の余韻の初期値。通常時の自発的な変化は前面のときだけ判定する。 */
enum class FusionMood(val minutes: Int) {
    CALM(8),
    NORMAL(0),
    EXCITED(4),
    CURIOUS(5),
    UNEASY(7),
    DEPRESSED(20),
}

/** 端末の時計で経過を復元する。タイマーやイベント履歴は永続化しない。 */
data class AvatarMood(
    val mood: FusionMood,
    val since: Long,
    val manual: Boolean = false,
) {
    /** 時計が巻き戻った場合も、未来の日付で気分が固定されないようにする。 */
    fun at(now: Long): AvatarMood {
        if (since > now || since < 0L) return AvatarMood(FusionMood.NORMAL, now)
        if (mood == FusionMood.NORMAL || now - since < mood.minutes * MINUTE_MS) return this
        return AvatarMood(FusionMood.NORMAL, now)
    }

    /** 触れ合いや自発的な仕草による変化。同じ気分のときは余韻を延長しない。 */
    fun react(event: AvatarEvent, now: Long): AvatarMood {
        val current = at(now)
        val next = when (event) {
            is AvatarEvent.Select -> event.mood
            AvatarEvent.Resume, is AvatarEvent.Spoken -> current.mood
            AvatarEvent.Resonate -> when (current.mood) {
                FusionMood.UNEASY, FusionMood.DEPRESSED -> FusionMood.CALM
                else -> current.mood
            }
            is AvatarEvent.Tap -> when {
                event.count == 8 -> FusionMood.DEPRESSED
                event.count == 5 -> FusionMood.UNEASY
                event.count == 3 && current.mood == FusionMood.NORMAL -> FusionMood.EXCITED
                else -> current.mood
            }
            is AvatarEvent.Idle -> when {
                current.mood != FusionMood.NORMAL || now - current.since < MINUTE_MS -> current.mood
                event.chance < 15 -> FusionMood.CURIOUS
                event.chance < 30 -> FusionMood.CALM
                event.chance < 35 -> FusionMood.EXCITED
                else -> current.mood
            }
        }
        if (next == current.mood) {
            return if (event is AvatarEvent.Select) current.copy(manual = true) else current
        }
        return AvatarMood(mood = next, since = now, manual = event is AvatarEvent.Select)
    }
}

sealed interface AvatarEvent {
    data object Resume : AvatarEvent
    data object Resonate : AvatarEvent
    data class Spoken(
        val topic: AvatarTopic,
        val words: String,
        val source: AvatarSource?,
    ) : AvatarEvent
    data class Select(val mood: FusionMood) : AvatarEvent
    data class Tap(val count: Int) : AvatarEvent
    data class Idle(val chance: Int) : AvatarEvent
}
