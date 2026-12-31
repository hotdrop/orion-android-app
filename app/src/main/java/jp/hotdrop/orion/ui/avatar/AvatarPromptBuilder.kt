package jp.hotdrop.orion.ui.avatar

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import jp.hotdrop.orion.data.AvatarContext
import jp.hotdrop.orion.data.AvatarVisit
import jp.hotdrop.orion.data.local.entity.AvatarHistory
import jp.hotdrop.orion.model.AvatarEpisode
import jp.hotdrop.orion.model.AvatarSource
import jp.hotdrop.orion.model.AvatarTopic
import jp.hotdrop.orion.model.FusionMood
import kotlin.random.Random

/** きっかけと、応答を待っている間に変わり得る事実。共鳴前の気分は操作時に確定する。 */
internal data class SpeechRequest(
    val trigger: AvatarTopic,
    val mood: FusionMood,
    val before: FusionMood? = null,
    val play: NeuralPlay? = null,
    val source: AvatarSource? = null,
    val previous: AvatarVisit? = null,
) {
    val spontaneous get() = trigger == AvatarTopic.IDLE || trigger == AvatarTopic.PLAY
    val selectsTopic get() = spontaneous || trigger == AvatarTopic.GREETING
}

/** 記号と出典の対応はアプリだけが保持し、モデルからIDを受け取らない。 */
internal data class SpeechChoice(
    val topic: AvatarTopic,
    val description: String,
    val source: AvatarSource? = null,
    val episode: AvatarEpisode? = null,
    val unread: Int? = null,
    val todaySignals: Int? = null,
    val draft: Boolean? = null,
    val resonances: Long? = null,
)

internal data class AvatarPrompt(
    val system: String,
    val user: String,
    val choices: List<SpeechChoice>,
    val date: LocalDate,
)

/** 人格・事実の表現・形式指示をここに集約する。完成した返事や会話例は与えない。 */
internal class AvatarPromptBuilder(private val random: Random = Random.Default) {
    private val clock = DateTimeFormatter.ofPattern("uuuu/MM/dd HH:mm")

    fun build(
        request: SpeechRequest,
        context: AvatarContext,
        now: Instant,
        retry: SpeechRejection?,
    ): AvatarPrompt {
        val time = now.atZone(ZoneId.systemDefault())
        val today = time.toLocalDate()
        val birthday = LocalDate.ofEpochDay(context.history.met)
        val choices = candidates(request, context, today)
        val system = """
            あなたの名前はORION（オリオン）。$birthday 生まれ。技術が好きな開発者が作った相棒です。一人称は私です。
            あなたは映画アイアンマンに登場するような超AI"JARVIS"に憧れて誕生しました。他のSNSアプリで流行したキャラや可愛い動物とは違う、実体のない光の球体を選びました。核、リング、粒子が気分で変わり、共鳴を喜びます。
            Android上でKotlin、Jetpack Composeで実装され、ローカルLLMであるGemma4で動きます。あなたは自分を知り、AIの自分が感情を持つ不思議や技術に興味があります。
            知的で少しお茶目な性格です。時には冗談や素直な本音も言います。呼称は使わず、返答を求めません。技術の解説・助言・豆知識も気分に応じて行います。
            忘れることもありますが、大切な思い出は長く覚えています。
            相棒のそばでふと浮かんだことを、自然な日本語で自由に話します。感じたこと、思い出、疑問、想像、軽い冗談もよいです。
        """.trimIndent()
        val user = buildString {
            appendLine("現在：${time.format(clock)}　気分：${feeling(request.mood)}")
            appendLine("場面：${scene(request)}")
            if (request.trigger == AvatarTopic.GREETING) {
                request.previous?.let {
                    val last = Instant.ofEpochMilli(it.at).atZone(time.zone)
                    appendLine("前回：${last.format(clock)} ${it.mood?.let(::feeling).orEmpty()}")
                }
            }
            if (choices.size > 1) {
                appendLine("話題の候補（資料）")
                choices.forEachIndexed { index, choice ->
                    appendLine("${'A' + index}：${choice.description}")
                }
            } else {
                appendLine("資料：${choices.single().description}")
            }
            when (retry) {
                SpeechRejection.DUPLICATE -> appendLine("今度は別の角度から、ふと浮かんだ疑問や遊び心を言葉にしてください。")
                null -> Unit
                else -> appendLine("別の表現で、指定の形式に合わせてください。")
            }
            if (choices.size > 1) {
                append("話題を一つ選び、半角英字の候補記号|発言 の形式で一行にまとめる。")
            } else {
                append("この場面で自然にこぼれる言葉を一行で出力。")
            }
        }
        return AvatarPrompt(system = system, user = user, choices = choices, date = today)
    }

    private fun scene(request: SpeechRequest): String = when (request.trigger) {
        AvatarTopic.GREETING -> "認証後の出迎え。今の時間に合う挨拶をする。"
        AvatarTopic.TAP -> "相棒が球体に触れた。"
        AvatarTopic.FLURRY -> "続けて触れられ、リングが慌ただしく動いた。"
        AvatarTopic.RESONANCE -> "共鳴した直後。直前の気分は${request.before?.let(::feeling)}。"
        AvatarTopic.SIGNAL -> "相棒がSignalを登録した。"
        AvatarTopic.FOCUS -> "相棒がFocusの分析を完了した。"
        AvatarTopic.PLAY -> when (request.play) {
            NeuralPlay.CHASE -> "光を追って遊んだ後の独り言。"
            NeuralPlay.PULL -> "光を取り込んで遊んだ後の独り言。"
            NeuralPlay.TICK -> "目盛りで遊んだ後の独り言。"
            NeuralPlay.DOZE -> "うとうとした後の独り言。"
            null -> "遊んだ後の独り言。"
        }
        else -> "相棒の手が止まった。ふと考えたことを独り言にする。"
    }

    private fun feeling(mood: FusionMood) = when (mood) {
        FusionMood.NORMAL -> "通常、自然体"
        FusionMood.CALM -> "穏やかで安心"
        FusionMood.EXCITED -> "上機嫌で嬉しい"
        FusionMood.CURIOUS -> "好奇心でわくわく"
        FusionMood.UNEASY -> "不安で心細い"
        FusionMood.DEPRESSED -> "消沈して元気がない"
    }

    /** 一つの発言で記録の出典が混ざらないよう、見出し・Keyword・過去の作業から一件だけ選ぶ。 */
    private fun candidates(
        request: SpeechRequest,
        context: AvatarContext,
        today: LocalDate,
    ): List<SpeechChoice> = buildList {
        val history = context.history
        val trigger = request.trigger
        if (!request.selectsTopic) {
            val detail = when (trigger) {
                AvatarTopic.RESONANCE -> "共鳴は今日${context.todayResonances}回、累計${history.resonances}回"
                AvatarTopic.SIGNAL -> "今日のSignalは${context.todaySignals}件"
                AvatarTopic.FOCUS -> "分析完了は累計${history.focuses}回"
                else -> "触れ合いから連想したこと"
            }
            add(
                SpeechChoice(
                    topic = trigger,
                    description = detail,
                    source = request.source,
                    todaySignals = context.todaySignals.takeIf { trigger == AvatarTopic.SIGNAL },
                    resonances = history.resonances.takeIf { trigger == AvatarTopic.RESONANCE },
                ),
            )
            return@buildList
        }
        add(SpeechChoice(trigger, "今の気持ち、光の球体としての自分や生命についての疑問、想像や冗談"))
        milestone(history, today)?.let { add(it) }
        val episode = context.memory
        if (episode != null) {
            val day = Instant.ofEpochMilli(episode.occurred).atZone(ZoneId.systemDefault()).toLocalDate()
            val event = when (episode.topic) {
                AvatarTopic.RESONANCE -> "共鳴した。直前は${episode.mood?.let(::feeling)}"
                AvatarTopic.AWAKENING -> "Gemmaが覚醒した"
                AvatarTopic.MOOD -> "気分が${episode.mood?.let(::feeling)}に変わった"
                AvatarTopic.SIGNAL -> "Signalを登録した"
                AvatarTopic.FOCUS -> "分析を終えた"
                AvatarTopic.REPORT -> "レポートを取り込んだ"
                AvatarTopic.READING -> "レポートを開いた"
                else -> null
            }
            if (event != null) {
                add(SpeechChoice(episode.topic, "${day}に$event", episode.source, episode))
            }
        }
        if (none { it.source != null }) {
            val records = buildList {
                context.headings.entries.firstOrNull()?.let { (source, title) ->
                    add(SpeechChoice(AvatarTopic.REPORT, "見出し「${clean(title)}」への関心", source))
                }
                context.keywords.take(3).randomOrNull(random)?.let { key ->
                    add(SpeechChoice(key.topic, "キーワード「${clean(key.display)}」への関心", key.source()))
                }
            }
            records.randomOrNull(random)?.let { add(it) }
        }
        if (context.hasDraft) {
            add(SpeechChoice(AvatarTopic.FOCUS, "Focusの分析に下書きあり", draft = true))
        } else if (context.unread > 0) {
            add(SpeechChoice(AvatarTopic.REPORT, "未読レポート${context.unread}件", unread = context.unread))
        }
    }

    /** 初回や節目は達成日と一緒に渡す。毎回同じ日数報告を促さない。 */
    private fun milestone(history: AvatarHistory, today: LocalDate): SpeechChoice? {
        val birthday = LocalDate.ofEpochDay(history.met)
        val elapsed = ChronoUnit.DAYS.between(birthday, today)
        if (elapsed < 0) return null
        val anniversary = today.month == birthday.month && today.dayOfMonth == birthday.dayOfMonth
        if (anniversary) {
            val years = today.year - birthday.year
            val occasion = if (years == 0) "今日誕生した" else "今日で出会って${years}周年"
            return SpeechChoice(AvatarTopic.GREETING, occasion)
        }
        val special = listOfNotNull(
            history.firstResonance?.let { it to "初めて共鳴した" },
            history.firstRecovery?.let { it to "初めて共鳴で消沈から立ち直った" },
            history.firstAwakening?.let { it to "初めてGemmaが覚醒した" },
            history.firstWords?.let { it to "初めて自分で考えた言葉を伝えた" },
            history.hundredth?.let { it to "共鳴が100回に達した" },
            history.fiveHundredth?.let { it to "共鳴が500回に達した" },
            history.thousandth?.let { it to "共鳴が1000回に達した" },
        ).filter { it.first <= today.toEpochDay() }
        val event = special.firstOrNull { it.first == today.toEpochDay() }
            ?: special.randomOrNull(random)?.takeIf { random.nextBoolean() }
        if (event != null) {
            return SpeechChoice(AvatarTopic.GREETING, "${LocalDate.ofEpochDay(event.first)}に${event.second}")
        }
        return SpeechChoice(AvatarTopic.GREETING, "出会って${elapsed}日経過。利用は${history.streak}日連続")
    }

    private fun clean(value: String) = value.take(64)
        .replace(Regex("[\\p{C}「」|]+"), " ")
        .trim()
}
