package jp.hotdrop.orion.model

import kotlin.random.Random

internal const val HOUR_MS = 3_600_000L
internal const val EPISODE_MS = 72 * HOUR_MS

/** 発言内容とは独立して残す話題。記録由来の場合は出典の版を照合する。 */
enum class AvatarTopic {
    GREETING, TAP, FLURRY, RESONANCE, PLAY, IDLE, MOOD, AWAKENING,
    SIGNAL, FOCUS, REPORT, READING,
}

/** 同じ記録でも編集後の版を以前の発言の根拠にしない。 */
data class AvatarSource(val topic: AvatarTopic, val id: String, val version: Long)

/** 時刻は元の出来事を指す。思い出を語ってもこの期限を延長しない。 */
data class AvatarEpisode(
    val topic: AvatarTopic,
    val occurred: Long,
    val mood: FusionMood? = null,
    val source: AvatarSource? = null,
) {
    fun weight(now: Long): Int {
        val freshness = when (now - occurred) {
            in 0 until HOUR_MS -> 8
            in HOUR_MS until 24 * HOUR_MS -> 4
            in 24 * HOUR_MS until 48 * HOUR_MS -> 2
            in 48 * HOUR_MS until EPISODE_MS -> 1
            else -> return 0
        }
        val impression = when (topic) {
            AvatarTopic.RESONANCE -> when (mood) {
                FusionMood.DEPRESSED -> 5
                FusionMood.UNEASY -> 4
                else -> 3
            }
            AvatarTopic.AWAKENING, AvatarTopic.FOCUS -> 3
            AvatarTopic.SIGNAL, AvatarTopic.REPORT, AvatarTopic.FLURRY -> 2
            else -> 1
        }
        return freshness * impression
    }
}

/** 同じ話題の反復を避け、現在の関心に近い出来事と印象の強い共鳴を優先する。 */
internal fun List<AvatarEpisode>.recall(
    now: Long,
    related: AvatarTopic?,
    recent: Set<AvatarTopic>,
    random: Random = Random.Default,
): AvatarEpisode? {
    val candidates = filter { it.topic !in recent && it.weight(now) > 0 }
        .distinctBy { Triple(it.topic, it.mood, it.source) }
    val weights = candidates.map { it.weight(now) * if (it.topic == related) 2 else 1 }
    val total = weights.sum()
    if (total == 0) return null
    var choice = random.nextInt(total)
    for (index in candidates.indices) {
        choice -= weights[index]
        if (choice < 0) return candidates[index]
    }
    return null
}
