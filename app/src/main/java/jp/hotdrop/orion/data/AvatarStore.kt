package jp.hotdrop.orion.data

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import jp.hotdrop.orion.model.AvatarMood
import jp.hotdrop.orion.model.AvatarPosition
import jp.hotdrop.orion.model.FusionMood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 認証後の前回利用。自然回復した現在の気分とは分ける。 */
data class AvatarVisit(val at: Long, val mood: FusionMood?)

/** 端末固有の位置・気分と前回利用の情報を保持する。バックアップ対象外。 */
class AvatarStore @Inject constructor(@ApplicationContext context: Context) {
    private val preferences by lazy { context.getSharedPreferences("avatar", Context.MODE_PRIVATE) }

    /** 初回のファイル読み込みを描画から外す。値が不正な場合は右下に戻す。 */
    suspend fun read(): AvatarPosition = withContext(Dispatchers.IO) {
        val x = preferences.getFloat("x", 1f)
        val y = preferences.getFloat("y", 1f)
        if (x in 0f..1f && y in 0f..1f) AvatarPosition(x = x, y = y) else AvatarPosition()
    }

    /** 読み込み後にメインスレッドから順に反映し、ディスクへの書き出しはapplyに任せる。 */
    fun save(position: AvatarPosition) {
        preferences.edit {
            putFloat("x", position.x)
            putFloat("y", position.y)
        }
    }

    /** 不明な気分や旧版の未保存状態は通常から始める。 */
    suspend fun readMood(): AvatarMood = withContext(Dispatchers.IO) {
        val name = preferences.getString("mood", null)
        val mood = FusionMood.entries.find { it.name == name } ?: FusionMood.NORMAL
        AvatarMood(
            mood = mood,
            since = preferences.getLong("since", System.currentTimeMillis()),
            manual = preferences.getBoolean("manual", false),
        )
    }

    /** 起動直後の異常終了でも利用日は分かるよう、開始時にも保存する。 */
    suspend fun beginVisit(now: Long): AvatarVisit? = withContext(Dispatchers.IO) {
        val previous = preferences.getLong("visited", 0L)
        val name = preferences.getString("visit_mood", null)
        preferences.edit {
            putLong("visited", now)
            remove("visit_mood")
        }
        if (previous !in 1..now) return@withContext null
        AvatarVisit(previous, FusionMood.entries.find { it.name == name })
    }

    /** SYSTEMで選択した気分を、相棒自身の過去の感情として伝えない。 */
    fun endVisit(now: Long, mood: AvatarMood) {
        preferences.edit {
            putLong("visited", now)
            putString("visit_mood", mood.mood.name.takeUnless { mood.manual })
        }
    }

    fun saveMood(value: AvatarMood) {
        preferences.edit {
            putString("mood", value.mood.name)
            putLong("since", value.since)
            putBoolean("manual", value.manual)
        }
    }
}
