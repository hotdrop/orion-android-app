package jp.hotdrop.orion.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import jp.hotdrop.orion.model.FusionMood

/** 端末移行に含める一件。日付は当時の端末の暦日で固定し、発言や記録の内容は保存しない。 */
@Entity(tableName = "avatar_history")
data class AvatarHistory(
    @PrimaryKey val id: Int = 1,
    val met: Long = LocalDate.of(2026, 12, 31).toEpochDay(),
    val signals: Long = 0,
    val focuses: Long = 0,
    val reports: Long = 0,
    val lastDay: Long? = null,
    val days: Long = 0,
    val streak: Long = 0,
    val longest: Long = 0,
    val resonances: Long = 0,
    val firstResonance: Long? = null,
    val firstRecovery: Long? = null,
    val firstAwakening: Long? = null,
    val firstWords: Long? = null,
    val hundredth: Long? = null,
    val fiveHundredth: Long? = null,
    val thousandth: Long? = null,
) {
    /** 同日復帰や時計の巻き戻りで二重に加算しない。 */
    fun visit(day: Long): AvatarHistory {
        val last = lastDay
        if (last != null && day <= last) return this
        val consecutive = if (last == day - 1) streak + 1 else 1
        return copy(
            lastDay = day,
            days = days + 1,
            streak = consecutive,
            longest = maxOf(longest, consecutive),
        )
    }

    /** SYSTEMで設定した消沈からの共鳴も数えるが、初めて救われた日にはしない。 */
    fun resonate(day: Long, mood: FusionMood, manual: Boolean): AvatarHistory {
        val count = resonances + 1
        return copy(
            resonances = count,
            firstResonance = firstResonance ?: day,
            firstRecovery = firstRecovery ?: day.takeIf { !manual && mood == FusionMood.DEPRESSED },
            hundredth = if (count == 100L) day else hundredth,
            fiveHundredth = if (count == 500L) day else fiveHundredth,
            thousandth = if (count == 1_000L) day else thousandth,
        )
    }
}
