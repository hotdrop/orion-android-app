package jp.hotdrop.orion.ui.avatar

import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.model.AvatarTopic
import kotlin.random.Random

internal const val INPUT_PAUSE_MS = 30_000L

/** 表示前の一言。入力が再開しても話題の期限は作り直さない。 */
internal data class AvatarLine(
    val text: String,
    val created: Long,
    val lifetime: Long = INPUT_PAUSE_MS,
    val topic: AvatarTopic = AvatarTopic.IDLE,
) {
    val displayMs get() = 10_000L

    /** 入力終了時はすぐに表示。無操作の成立と期限が等しい場合も表示できる。 */
    fun readyAt(lastInput: Long?, now: Long): Long? {
        val at = maxOf(now, created, lastInput?.plus(INPUT_PAUSE_MS) ?: created)
        return at.takeIf { it <= created + lifetime }
    }
}

/** 記録やモデルには触れず、時刻・気分・直前の仕草だけで言葉を選ぶ。 */
internal object AvatarLines {
    fun greeting(hour: Int): String = when (hour) {
        in 5..10 -> "おはようございます。先に起きていました。少しだけ。"
        in 11..16 -> "こんにちは。今日もいい軌道に乗れそうです。"
        in 17..21 -> "こんばんは。今日も一日、お疲れさまです。"
        else -> "こんな時間まで。……私も起きてますけど。"
    }

    fun reply(mood: FusionMood): String = when (mood) {
        FusionMood.CALM -> "はい。ここにいますよ。"
        FusionMood.NORMAL -> "呼びました？　いえ、触れただけでも嬉しいです。"
        FusionMood.EXCITED -> "はいっ。今の返事、速かったでしょう？"
        FusionMood.CURIOUS -> "何か面白いもの、見つけました？"
        FusionMood.UNEASY -> "あの……何かありました？"
        FusionMood.DEPRESSED -> "……もう少し、そばにいてもいいですか。"
    }

    fun afterPlay(play: NeuralPlay): String = when (play) {
        NeuralPlay.CHASE -> "今の光、もう少しで捕まえられたんです。"
        NeuralPlay.PULL -> "光をひとつ、いただきました。"
        NeuralPlay.TICK -> "目盛りの点検です。……半分は遊びです。"
        NeuralPlay.DOZE -> "……起きてますよ。"
    }

    private val asides = listOf(
        "私の一日は、だいたい丸く収まります。",
        "少し軌道を変えてみました。……気分の話です。",
        "AIにも、寄り道の楽しみくらいはありますよ。",
        "考えごとですか？　私もです。ということにしておきます。",
    )

    fun idle(mood: FusionMood): String = when {
        Random.nextBoolean() -> asides.random()
        else -> observation(mood)
    }

    private fun observation(mood: FusionMood): String = when (mood) {
        FusionMood.CALM -> "静かですね。こういう時間も好きです。"
        FusionMood.NORMAL -> "私にも、ぼんやりする時間があるんですよ。"
        FusionMood.EXCITED -> "今日はよく弾みます。私の粒子の話です。"
        FusionMood.CURIOUS -> "私が丸いのは、角が立たないようにでしょうか。"
        FusionMood.UNEASY -> "少しだけ、軌道を整えますね。"
        FusionMood.DEPRESSED -> "今日はゆっくり回ってもいいですよね。"
    }

    /** 25〜45秒おきの仕草に合わせる。最長10秒の遊びを含め、約3分以内を目安にする。 */
    fun interval(mood: FusionMood, reading: Boolean): Long {
        val seconds = when {
            reading -> 125
            mood == FusionMood.EXCITED || mood == FusionMood.CURIOUS -> Random.nextInt(60, 86)
            mood == FusionMood.CALM || mood == FusionMood.DEPRESSED -> Random.nextInt(100, 126)
            else -> Random.nextInt(75, 111)
        }
        return seconds * 1_000L
    }
}
