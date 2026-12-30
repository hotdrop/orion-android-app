package jp.hotdrop.orion.data

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import jp.hotdrop.orion.model.AvatarPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 最後のドロップ位置だけをアプリ内に保存する。気分やドラッグの履歴は保存しない。 */
class AvatarPositionStore @Inject constructor(@ApplicationContext context: Context) {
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
}
